package vn.edu.btweb.supportchat.service;

import org.springframework.stereotype.Service;
import vn.edu.btweb.supportchat.model.ChatMessage;
import vn.edu.btweb.supportchat.model.ChatRoom;
import vn.edu.btweb.supportchat.model.MessageType;
import vn.edu.btweb.supportchat.model.RoomStatus;
import vn.edu.btweb.supportchat.model.SenderRole;

import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Lưu trữ các phiên chat hỗ trợ trong bộ nhớ (in-memory) bằng ConcurrentHashMap.
 * Giữ mã nguồn tập trung hoàn toàn vào cơ chế WebSocket thuần.
 */
@Service
public class ChatRoomManager {

    private static final List<String> QUICK_REPLIES = List.of(
            "Xin chào! Mình là nhân viên CSKH, mình có thể hỗ trợ gì cho bạn hôm nay ạ?",
            "Cảm ơn bạn đã cung cấp thông tin. Mình đang kiểm tra giúp bạn ngay nhé!",
            "Bạn vui lòng cho mình xin mã đơn hàng hoặc email đăng ký để tra cứu nhanh hơn ạ.",
            "Vấn đề của bạn đã được xử lý xong. Bạn kiểm tra lại giúp mình nhé!",
            "Cảm ơn bạn đã liên hệ hỗ trợ. Chúc bạn một ngày tốt lành!"
    );

    private final Map<String, ChatRoom> rooms = new ConcurrentHashMap<>();
    private final AtomicLong messageSeq = new AtomicLong(1);

    public ChatRoomManager() {
        seedDemoRooms();
    }

    public ChatRoom createRoom(String customerName, String customerEmail, String topic, String initialMessage) {
        return createRoom(customerName, customerEmail, topic, initialMessage, null, null, null);
    }

    public ChatRoom createRoom(String customerName, String customerEmail, String topic, String initialMessage,
                               String attachmentName, String attachmentType, String attachmentData) {
        String code = generateSessionCode();
        ChatRoom room = new ChatRoom(code, customerName.trim(),
                customerEmail != null ? customerEmail.trim() : "", topic.trim());

        addMessage(room, "Hệ thống", SenderRole.SYSTEM, MessageType.SYSTEM,
                "Đã tạo phiên hỗ trợ " + code + ". Vui lòng chờ nhân viên CSKH tiếp nhận trong giây lát.");

        boolean hasText = initialMessage != null && !initialMessage.trim().isEmpty();
        boolean hasMedia = attachmentData != null && !attachmentData.isBlank();
        if (hasText || hasMedia) {
            addMessageWithAttachment(
                    room,
                    room.getCustomerName(),
                    SenderRole.CUSTOMER,
                    MessageType.CHAT,
                    hasText ? initialMessage.trim() : "",
                    attachmentName,
                    attachmentType,
                    attachmentData
            );
            room.setUnreadForAgent(1);
        }

        rooms.put(code, room);
        return room;
    }

    public ChatRoom getRoom(String sessionCode) {
        if (sessionCode == null || sessionCode.isBlank()) {
            return null;
        }
        return rooms.get(sessionCode.trim().toUpperCase());
    }

    public List<Map<String, Object>> getRoomSummaries() {
        return rooms.values().stream()
                .sorted(Comparator.comparing(ChatRoom::getUpdatedAt).reversed())
                .map(this::toSummary)
                .toList();
    }

    public Map<String, Object> toSummary(ChatRoom room) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("sessionCode", room.getSessionCode());
        map.put("customerName", room.getCustomerName());
        map.put("customerEmail", room.getCustomerEmail());
        map.put("topic", room.getTopic());
        map.put("assignedAgent", room.getAssignedAgent());
        map.put("status", room.getStatus().name());
        map.put("unreadForAgent", room.getUnreadForAgent());
        map.put("unreadForCustomer", room.getUnreadForCustomer());
        map.put("lastMessagePreview", room.getLastMessagePreview());
        map.put("createdAt", room.getCreatedAt());
        map.put("updatedAt", room.getUpdatedAt());
        map.put("closedAt", room.getClosedAt());
        return map;
    }

    public Map<String, Object> getStats() {
        long waiting = 0, active = 0, closed = 0, totalMessages = 0;
        for (ChatRoom room : rooms.values()) {
            switch (room.getStatus()) {
                case WAITING -> waiting++;
                case ACTIVE -> active++;
                case CLOSED -> closed++;
            }
            synchronized (room.getMessages()) {
                totalMessages += room.getMessages().size();
            }
        }
        Map<String, Object> stats = new LinkedHashMap<>();
        stats.put("waiting", waiting);
        stats.put("active", active);
        stats.put("closed", closed);
        stats.put("totalRooms", rooms.size());
        stats.put("totalMessages", totalMessages);
        return stats;
    }

    public ChatMessage addMessage(ChatRoom room, String senderName, SenderRole role, MessageType type, String content) {
        return addMessageAt(room, senderName, role, type, content, LocalDateTime.now());
    }

    public ChatMessage addMessageWithAttachment(ChatRoom room, String senderName, SenderRole role,
                                                MessageType type, String content,
                                                String attachmentName, String attachmentType, String attachmentData) {
        LocalDateTime now = LocalDateTime.now();
        ChatMessage msg = new ChatMessage(
                String.valueOf(messageSeq.getAndIncrement()),
                room.getSessionCode(),
                senderName,
                role,
                type,
                content,
                attachmentName,
                attachmentType,
                attachmentData,
                now
        );
        synchronized (room.getMessages()) {
            room.getMessages().add(msg);
        }
        String preview = (content != null && !content.isBlank()) ? content : buildAttachmentPreview(attachmentType);
        room.setLastMessagePreview(truncate(preview));
        room.setUpdatedAt(now);
        return msg;
    }

    private String buildAttachmentPreview(String attachmentType) {
        if (attachmentType != null && attachmentType.startsWith("video/")) {
            return "[Video minh chứng]";
        }
        if (attachmentType != null && attachmentType.startsWith("image/")) {
            return "[Hình ảnh minh chứng]";
        }
        return "[Tệp đính kèm]";
    }

    public ChatMessage addMessageAt(ChatRoom room, String senderName, SenderRole role,
                                    MessageType type, String content, LocalDateTime sentAt) {
        ChatMessage msg = new ChatMessage(
                String.valueOf(messageSeq.getAndIncrement()),
                room.getSessionCode(),
                senderName,
                role,
                type,
                content,
                sentAt
        );
        synchronized (room.getMessages()) {
            room.getMessages().add(msg);
        }
        room.setLastMessagePreview(truncate(content));
        room.setUpdatedAt(sentAt);
        return msg;
    }

    public List<ChatMessage> copyMessages(ChatRoom room) {
        synchronized (room.getMessages()) {
            return new ArrayList<>(room.getMessages());
        }
    }

    public ChatMessage claimRoom(ChatRoom room, String agentName) {
        String normalizedAgent = (agentName == null || agentName.isBlank()) ? "Nhân viên CSKH" : agentName.trim();
        boolean firstClaim = room.getStatus() == RoomStatus.WAITING || room.getAssignedAgent() == null;
        room.setAssignedAgent(normalizedAgent);
        room.setStatus(RoomStatus.ACTIVE);
        room.setUnreadForAgent(0);
        room.setUpdatedAt(LocalDateTime.now());

        if (firstClaim) {
            return addMessage(room, "Hệ thống", SenderRole.SYSTEM, MessageType.JOIN,
                    normalizedAgent + " đã tham gia hỗ trợ phiên chat.");
        }
        return null;
    }

    public ChatMessage closeRoom(ChatRoom room, String closedBy) {
        if (room.getStatus() == RoomStatus.CLOSED) {
            return null;
        }
        String actor = (closedBy == null || closedBy.isBlank()) ? "Hệ thống" : closedBy.trim();
        room.setStatus(RoomStatus.CLOSED);
        room.setClosedAt(LocalDateTime.now());
        room.setUnreadForAgent(0);
        return addMessage(room, "Hệ thống", SenderRole.SYSTEM, MessageType.LEAVE,
                "Phiên hỗ trợ đã được đóng bởi " + actor + ". Cảm ơn bạn đã sử dụng dịch vụ!");
    }

    public List<String> getQuickReplies() {
        return QUICK_REPLIES;
    }

    private String generateSessionCode() {
        String code;
        do {
            code = "CS-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        } while (rooms.containsKey(code));
        return code;
    }

    private String truncate(String text) {
        if (text == null) return "";
        return text.length() > 80 ? text.substring(0, 77) + "..." : text;
    }

    private void seedDemoRooms() {
        ChatRoom r1 = new ChatRoom("CS-DEMO01", "Nguyễn Minh Tuấn", "tuan.nguyen@example.com",
                "Tra cứu trạng thái đơn hàng #DH2026");
        r1.setCreatedAt(LocalDateTime.now().minusMinutes(8));
        r1.setUnreadForAgent(1);
        addMessageAt(r1, "Hệ thống", SenderRole.SYSTEM, MessageType.SYSTEM,
                "Đã tạo phiên hỗ trợ CS-DEMO01. Vui lòng chờ nhân viên CSKH tiếp nhận trong giây lát.",
                LocalDateTime.now().minusMinutes(8));
        addMessageAt(r1, "Nguyễn Minh Tuấn", SenderRole.CUSTOMER, MessageType.CHAT,
                "Shop ơi cho mình hỏi đơn #DH2026 khi nào giao tới nơi ạ?",
                LocalDateTime.now().minusMinutes(6));
        rooms.put(r1.getSessionCode(), r1);

        ChatRoom r2 = new ChatRoom("CS-DEMO02", "Trần Thu Hà", "ha.tran@example.com",
                "Hỗ trợ đổi mật khẩu tài khoản");
        r2.setAssignedAgent("CSKH Lan Anh");
        r2.setStatus(RoomStatus.ACTIVE);
        r2.setCreatedAt(LocalDateTime.now().minusMinutes(22));
        addMessageAt(r2, "Hệ thống", SenderRole.SYSTEM, MessageType.SYSTEM,
                "Đã tạo phiên hỗ trợ CS-DEMO02.",
                LocalDateTime.now().minusMinutes(22));
        addMessageAt(r2, "Trần Thu Hà", SenderRole.CUSTOMER, MessageType.CHAT,
                "Chào shop, mình không nhận được email đặt lại mật khẩu.",
                LocalDateTime.now().minusMinutes(20));
        addMessageAt(r2, "Hệ thống", SenderRole.SYSTEM, MessageType.JOIN,
                "CSKH Lan Anh đã tham gia hỗ trợ phiên chat.",
                LocalDateTime.now().minusMinutes(18));
        addMessageAt(r2, "CSKH Lan Anh", SenderRole.AGENT, MessageType.CHAT,
                "Mình đã gửi lại link xác nhận qua email cho bạn rồi nhé! Bạn kiểm tra thêm mục Spam giúp mình.",
                LocalDateTime.now().minusMinutes(15));
        rooms.put(r2.getSessionCode(), r2);

        ChatRoom r3 = new ChatRoom("CS-DEMO03", "Lê Hoàng Nam", "nam.le@example.com",
                "Tư vấn chính sách bảo hành");
        r3.setAssignedAgent("CSKH Quốc Bảo");
        r3.setStatus(RoomStatus.CLOSED);
        r3.setCreatedAt(LocalDateTime.now().minusHours(2));
        r3.setClosedAt(LocalDateTime.now().minusHours(1).minusMinutes(40));
        addMessageAt(r3, "Lê Hoàng Nam", SenderRole.CUSTOMER, MessageType.CHAT,
                "Sản phẩm bên mình được bảo hành bao lâu vậy ạ?",
                LocalDateTime.now().minusHours(2));
        addMessageAt(r3, "CSKH Quốc Bảo", SenderRole.AGENT, MessageType.CHAT,
                "Dạ sản phẩm được bảo hành chính hãng 12 tháng, 1 đổi 1 trong 30 ngày đầu nếu có lỗi từ nhà sản xuất ạ.",
                LocalDateTime.now().minusHours(1).minusMinutes(50));
        addMessageAt(r3, "Hệ thống", SenderRole.SYSTEM, MessageType.LEAVE,
                "Phiên hỗ trợ đã được đóng bởi CSKH Quốc Bảo. Cảm ơn bạn đã sử dụng dịch vụ!",
                LocalDateTime.now().minusHours(1).minusMinutes(40));
        rooms.put(r3.getSessionCode(), r3);
    }
}
