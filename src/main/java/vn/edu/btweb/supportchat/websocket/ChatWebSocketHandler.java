package vn.edu.btweb.supportchat.websocket;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;
import vn.edu.btweb.supportchat.model.ChatMessage;
import vn.edu.btweb.supportchat.model.ChatRoom;
import vn.edu.btweb.supportchat.model.MessageType;
import vn.edu.btweb.supportchat.model.RoomStatus;
import vn.edu.btweb.supportchat.model.SenderRole;
import vn.edu.btweb.supportchat.service.ChatRoomManager;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Handler xử lý toàn bộ giao tiếp WebSocket thuần (không dùng STOMP / SockJS).
 *
 * Kết nối: ws://localhost:8080/ws/chat?role=customer  hoặc  ?role=agent
 * Định dạng dữ liệu: JSON có trường "action" để phân loại yêu cầu.
 */
@Component
public class ChatWebSocketHandler extends TextWebSocketHandler {

    private static final Logger log = LoggerFactory.getLogger(ChatWebSocketHandler.class);

    private final ChatRoomManager roomManager;
    private final ObjectMapper objectMapper;

    // Danh sách kết nối của nhân viên CSKH
    private final Set<WebSocketSession> agentSessions = ConcurrentHashMap.newKeySet();

    // Map sessionCode -> các WebSocketSession đang mở phòng chat đó (gồm cả khách hàng & nhân viên đang xem)
    private final Map<String, Set<WebSocketSession>> roomSessions = new ConcurrentHashMap<>();

    // Lưu trạng thái của từng kết nối WebSocket
    private final Map<String, String> sessionRoles = new ConcurrentHashMap<>();
    private final Map<String, String> sessionActiveRoom = new ConcurrentHashMap<>();

    public ChatWebSocketHandler(ChatRoomManager roomManager, ObjectMapper objectMapper) {
        this.roomManager = roomManager;
        this.objectMapper = objectMapper;
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        Object attrRole = session.getAttributes().get("role");
        String role = (attrRole != null) ? attrRole.toString() : "customer";

        sessionRoles.put(session.getId(), role);
        log.info("[WebSocket] Đã kết nối | sessionId={} | role={}", session.getId(), role);

        if ("agent".equals(role)) {
            agentSessions.add(session);
            sendRoomListAndStats(session);
            sendJson(session, Map.of(
                    "type", "QUICK_REPLIES",
                    "items", roomManager.getQuickReplies()
            ));
        }
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) throws Exception {
        JsonNode json = objectMapper.readTree(message.getPayload());
        String action = text(json, "action").toUpperCase();

        switch (action) {
            case "CREATE_ROOM" -> handleCreateRoom(session, json);
            case "JOIN_ROOM" -> handleJoinRoom(session, json);
            case "CHAT" -> handleChat(session, json);
            case "TYPING" -> handleTyping(session, json);
            case "CLAIM_ROOM" -> handleClaimRoom(session, json);
            case "CLOSE_ROOM" -> handleCloseRoom(session, json);
            case "MARK_READ" -> handleMarkRead(json);
            default -> sendError(session, "Hành động không hợp lệ: " + action);
        }
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        agentSessions.remove(session);
        sessionRoles.remove(session.getId());
        leaveCurrentRoom(session);
        log.info("[WebSocket] Đã ngắt kết nối | sessionId={} | status={}", session.getId(), status);
    }

    private static final int MAX_ATTACHMENT_BASE64_LENGTH = 15 * 1024 * 1024; // ~10 MB file gốc sau khi encode Base64

    private void handleCreateRoom(WebSocketSession session, JsonNode json) {
        String name = text(json, "customerName");
        String email = text(json, "customerEmail");
        String topic = text(json, "topic");
        String initialMessage = text(json, "initialMessage");
        String attachmentName = text(json, "attachmentName");
        String attachmentType = text(json, "attachmentType");
        String attachmentData = text(json, "attachmentData");

        if (name.isBlank() || topic.isBlank()) {
            sendError(session, "Vui lòng nhập đầy đủ họ tên và chủ đề cần hỗ trợ.");
            return;
        }
        String validationError = validateAttachment(attachmentType, attachmentData);
        if (validationError != null) {
            sendError(session, validationError);
            return;
        }

        ChatRoom room = roomManager.createRoom(
                name, email, topic, initialMessage,
                attachmentData.isBlank() ? null : attachmentName,
                attachmentData.isBlank() ? null : attachmentType,
                attachmentData.isBlank() ? null : attachmentData
        );
        joinRoomChannel(session, room.getSessionCode());

        sendRoomHistory(session, room);
        broadcastRoomListToAgents();
    }

    private void handleJoinRoom(WebSocketSession session, JsonNode json) {
        String code = text(json, "sessionCode").toUpperCase();
        ChatRoom room = roomManager.getRoom(code);
        if (room == null) {
            sendError(session, "Không tìm thấy phiên hỗ trợ với mã " + code + ".");
            return;
        }

        joinRoomChannel(session, room.getSessionCode());
        sendRoomHistory(session, room);

        String role = sessionRoles.getOrDefault(session.getId(), "customer");
        if ("agent".equals(role)) {
            room.setUnreadForAgent(0);
            broadcastRoomListToAgents();
        } else {
            room.setUnreadForCustomer(0);
        }
    }

    private void handleChat(WebSocketSession session, JsonNode json) {
        String code = text(json, "sessionCode").toUpperCase();
        String content = text(json, "content").trim();
        String attachmentName = text(json, "attachmentName");
        String attachmentType = text(json, "attachmentType");
        String attachmentData = text(json, "attachmentData");
        String sessionRole = sessionRoles.getOrDefault(session.getId(), "customer");

        ChatRoom room = roomManager.getRoom(code);
        if (room == null) {
            sendError(session, "Không tìm thấy phiên hỗ trợ.");
            return;
        }
        if (room.getStatus() == RoomStatus.CLOSED) {
            sendError(session, "Phiên hỗ trợ đã kết thúc.");
            return;
        }
        String validationError = validateAttachment(attachmentType, attachmentData);
        if (validationError != null) {
            sendError(session, validationError);
            return;
        }
        boolean hasMedia = !attachmentData.isBlank();
        if (content.isEmpty() && !hasMedia) {
            return;
        }

        SenderRole role = "agent".equals(sessionRole) ? SenderRole.AGENT : SenderRole.CUSTOMER;
        String senderName;
        if (role == SenderRole.AGENT) {
            Object authName = session.getAttributes().get("agentName");
            senderName = (authName != null) ? authName.toString() : "Nhân viên CSKH";
        } else {
            senderName = text(json, "senderName").trim();
            if (senderName.isEmpty()) {
                senderName = room.getCustomerName();
            }
        }

        ChatMessage saved = roomManager.addMessageWithAttachment(
                room, senderName, role, MessageType.CHAT, content,
                hasMedia ? attachmentName : null,
                hasMedia ? attachmentType : null,
                hasMedia ? attachmentData : null
        );
        if (role == SenderRole.CUSTOMER) {
            room.setUnreadForAgent(room.getUnreadForAgent() + 1);
        } else {
            if (room.getStatus() == RoomStatus.WAITING) {
                room.setStatus(RoomStatus.ACTIVE);
                room.setAssignedAgent(senderName);
            }
            room.setUnreadForCustomer(room.getUnreadForCustomer() + 1);
            room.setUnreadForAgent(0);
        }

        broadcastToRoom(room.getSessionCode(), Map.of(
                "type", "CHAT",
                "message", saved
        ));
        broadcastRoomUpdate(room);
        broadcastRoomListToAgents();
    }

    private String validateAttachment(String attachmentType, String attachmentData) {
        if (attachmentData == null || attachmentData.isBlank()) {
            return null;
        }
        if (attachmentData.length() > MAX_ATTACHMENT_BASE64_LENGTH) {
            return "Tệp đính kèm quá lớn. Vui lòng chọn ảnh hoặc video nhỏ hơn 10 MB.";
        }
        boolean validMime = attachmentType != null && (attachmentType.startsWith("image/") || attachmentType.startsWith("video/"));
        boolean validPrefix = attachmentData.startsWith("data:image/") || attachmentData.startsWith("data:video/");
        if (!validMime || !validPrefix) {
            return "Chỉ hỗ trợ gửi tệp hình ảnh (PNG, JPG, GIF, WEBP) hoặc video (MP4, WEBM).";
        }
        return null;
    }

    private void handleTyping(WebSocketSession session, JsonNode json) {
        String code = text(json, "sessionCode").toUpperCase();
        if (code.isEmpty()) return;

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("type", "TYPING");
        payload.put("sessionCode", code);
        payload.put("senderName", text(json, "senderName"));
        payload.put("senderRole", text(json, "senderRole").toUpperCase());
        payload.put("typing", json.path("typing").asBoolean(false));

        broadcastToRoomExcept(code, session, payload);
    }

    private void handleClaimRoom(WebSocketSession session, JsonNode json) {
        if (!"agent".equals(sessionRoles.get(session.getId()))) {
            sendError(session, "Bạn không có quyền thực hiện thao tác này.");
            return;
        }
        String code = text(json, "sessionCode").toUpperCase();
        Object authName = session.getAttributes().get("agentName");
        String agentName = (authName != null) ? authName.toString() : "Nhân viên CSKH";
        ChatRoom room = roomManager.getRoom(code);
        if (room == null) {
            sendError(session, "Không tìm thấy phiên hỗ trợ.");
            return;
        }
        if (room.getStatus() == RoomStatus.CLOSED) {
            sendError(session, "Phiên hỗ trợ đã đóng, không thể tiếp nhận.");
            return;
        }

        ChatMessage joinMsg = roomManager.claimRoom(room, agentName);
        if (joinMsg != null) {
            broadcastToRoom(room.getSessionCode(), Map.of(
                    "type", "CHAT",
                    "message", joinMsg
            ));
        }
        broadcastRoomUpdate(room);
        broadcastRoomListToAgents();
    }

    private void handleCloseRoom(WebSocketSession session, JsonNode json) {
        String code = text(json, "sessionCode").toUpperCase();
        String closedBy;
        if ("agent".equals(sessionRoles.get(session.getId()))) {
            Object authName = session.getAttributes().get("agentName");
            closedBy = (authName != null) ? authName.toString() : "Nhân viên CSKH";
        } else {
            closedBy = text(json, "closedBy");
        }
        ChatRoom room = roomManager.getRoom(code);
        if (room == null) {
            sendError(session, "Không tìm thấy phiên hỗ trợ.");
            return;
        }

        ChatMessage closeMsg = roomManager.closeRoom(room, closedBy);
        if (closeMsg != null) {
            broadcastToRoom(room.getSessionCode(), Map.of(
                    "type", "CHAT",
                    "message", closeMsg
            ));
        }
        broadcastRoomUpdate(room);
        broadcastRoomListToAgents();
    }

    private void handleMarkRead(JsonNode json) {
        String code = text(json, "sessionCode").toUpperCase();
        String role = text(json, "role").toUpperCase();
        ChatRoom room = roomManager.getRoom(code);
        if (room == null) return;

        if ("AGENT".equals(role)) {
            room.setUnreadForAgent(0);
            broadcastRoomListToAgents();
        } else {
            room.setUnreadForCustomer(0);
        }
    }

    private void joinRoomChannel(WebSocketSession session, String sessionCode) {
        leaveCurrentRoom(session);
        roomSessions.computeIfAbsent(sessionCode, k -> ConcurrentHashMap.newKeySet()).add(session);
        sessionActiveRoom.put(session.getId(), sessionCode);
    }

    private void leaveCurrentRoom(WebSocketSession session) {
        String oldRoom = sessionActiveRoom.remove(session.getId());
        if (oldRoom != null) {
            Set<WebSocketSession> set = roomSessions.get(oldRoom);
            if (set != null) {
                set.remove(session);
                if (set.isEmpty()) {
                    roomSessions.remove(oldRoom);
                }
            }
        }
    }

    private void sendRoomHistory(WebSocketSession session, ChatRoom room) {
        sendJson(session, Map.of(
                "type", "ROOM_JOINED",
                "room", roomManager.toSummary(room),
                "messages", roomManager.copyMessages(room)
        ));
    }

    private void sendRoomListAndStats(WebSocketSession session) {
        sendJson(session, Map.of(
                "type", "ROOM_LIST",
                "rooms", roomManager.getRoomSummaries(),
                "stats", roomManager.getStats()
        ));
    }

    private void broadcastRoomListToAgents() {
        Map<String, Object> payload = Map.of(
                "type", "ROOM_LIST",
                "rooms", roomManager.getRoomSummaries(),
                "stats", roomManager.getStats()
        );
        agentSessions.forEach(s -> sendJson(s, payload));
    }

    private void broadcastRoomUpdate(ChatRoom room) {
        broadcastToRoom(room.getSessionCode(), Map.of(
                "type", "ROOM_UPDATE",
                "room", roomManager.toSummary(room)
        ));
    }

    private void broadcastToRoom(String sessionCode, Object payload) {
        Set<WebSocketSession> targets = roomSessions.get(sessionCode);
        if (targets == null) return;
        targets.forEach(s -> sendJson(s, payload));
    }

    private void broadcastToRoomExcept(String sessionCode, WebSocketSession exclude, Object payload) {
        Set<WebSocketSession> targets = roomSessions.get(sessionCode);
        if (targets == null) return;
        targets.forEach(s -> {
            if (!s.getId().equals(exclude.getId())) {
                sendJson(s, payload);
            }
        });
    }

    private void sendError(WebSocketSession session, String message) {
        sendJson(session, Map.of("type", "ERROR", "message", message));
    }

    private void sendJson(WebSocketSession session, Object payload) {
        if (session == null || !session.isOpen()) return;
        try {
            String json = objectMapper.writeValueAsString(payload);
            synchronized (session) {
                if (session.isOpen()) {
                    session.sendMessage(new TextMessage(json));
                }
            }
        } catch (IOException | IllegalStateException e) {
            log.warn("[WebSocket] Không gửi được dữ liệu tới sessionId={}: {}", session.getId(), e.getMessage());
        }
    }

    private String text(JsonNode json, String field) {
        JsonNode node = json.get(field);
        return (node == null || node.isNull()) ? "" : node.asText();
    }
}
