(function () {
    const connBadge = document.getElementById("connBadge");
    const agentDisplayName = document.getElementById("agentDisplayName");
    const searchInput = document.getElementById("searchInput");
    const filterTabs = document.getElementById("filterTabs");
    const roomListEl = document.getElementById("roomList");

    const statWaiting = document.getElementById("statWaiting");
    const statActive = document.getElementById("statActive");
    const statClosed = document.getElementById("statClosed");
    const statRooms = document.getElementById("statRooms");
    const statMessages = document.getElementById("statMessages");

    const emptyPanel = document.getElementById("emptyPanel");
    const activeChatPanel = document.getElementById("activeChatPanel");
    const activeCustomerName = document.getElementById("activeCustomerName");
    const activeStatusBadge = document.getElementById("activeStatusBadge");
    const activeRoomMeta = document.getElementById("activeRoomMeta");
    const claimBtn = document.getElementById("claimBtn");
    const closeRoomBtn = document.getElementById("closeRoomBtn");
    const messagesArea = document.getElementById("messagesArea");
    const typingIndicator = document.getElementById("typingIndicator");
    const quickRepliesBar = document.getElementById("quickRepliesBar");
    const messageForm = document.getElementById("messageForm");
    const messageInput = document.getElementById("messageInput");
    const sendBtn = document.getElementById("sendBtn");

    let socket = null;
    let allRooms = [];
    let activeFilter = "ALL";
    let selectedCode = null;
    let selectedRoom = null;
    let typingTimeout = null;
    let remoteTypingTimeout = null;
    let isTypingSent = false;

    function buildWsUrl() {
        const protocol = window.location.protocol === "https:" ? "wss:" : "ws:";
        return `${protocol}//${window.location.host}/ws/chat?role=agent`;
    }

    function getAgentName() {
        return (agentDisplayName && agentDisplayName.textContent.trim()) || "Nhân viên CSKH";
    }

    function sendWs(payload) {
        if (socket && socket.readyState === WebSocket.OPEN) {
            socket.send(JSON.stringify(payload));
            return true;
        }
        return false;
    }

    function updateStats(s) {
        if (!s) return;
        statWaiting.textContent = s.waiting;
        statActive.textContent = s.active;
        statClosed.textContent = s.closed;
        statRooms.textContent = s.totalRooms;
        statMessages.textContent = s.totalMessages;
    }

    function renderQuickReplies(items) {
        quickRepliesBar.innerHTML = "";
        (items || []).forEach((text) => {
            const btn = document.createElement("button");
            btn.type = "button";
            btn.className = "quick-reply-chip";
            btn.textContent = text;
            btn.addEventListener("click", () => {
                if (!messageInput.disabled) {
                    messageInput.value = text;
                    messageInput.focus();
                }
            });
            quickRepliesBar.appendChild(btn);
        });
    }

    function renderRoomList() {
        const q = searchInput.value.trim().toLowerCase();
        const filtered = allRooms.filter((r) => {
            if (activeFilter !== "ALL" && r.status !== activeFilter) return false;
            if (!q) return true;
            return (
                (r.customerName || "").toLowerCase().includes(q) ||
                (r.sessionCode || "").toLowerCase().includes(q) ||
                (r.topic || "").toLowerCase().includes(q)
            );
        });

        roomListEl.innerHTML = "";
        if (filtered.length === 0) {
            roomListEl.innerHTML = `<div style="padding:20px;text-align:center;color:var(--text-muted);font-size:13px;">Không có phiên hỗ trợ phù hợp.</div>`;
            return;
        }

        filtered.forEach((r) => {
            const item = document.createElement("div");
            item.className = "room-item" + (r.sessionCode === selectedCode ? " active" : "");
            const unreadHtml = r.unreadForAgent > 0 ? `<span class="unread-badge">${r.unreadForAgent}</span>` : "";
            item.innerHTML = `
                <div class="room-item-top">
                    <span class="room-item-name">${WsCommon.escapeHtml(r.customerName)}</span>
                    <div style="display:flex;align-items:center;gap:6px;">
                        ${unreadHtml}
                        <span class="status-pill status-${r.status}">${WsCommon.statusLabel(r.status)}</span>
                    </div>
                </div>
                <div class="room-item-topic">${WsCommon.escapeHtml(r.topic)}</div>
                <div class="room-item-preview">${WsCommon.escapeHtml(r.lastMessagePreview || "")}</div>
                <div style="display:flex;justify-content:space-between;margin-top:4px;font-size:11px;color:var(--text-muted);">
                    <span>${WsCommon.escapeHtml(r.sessionCode)}</span>
                    <span>${WsCommon.escapeHtml(WsCommon.formatTime(r.updatedAt))}</span>
                </div>
            `;
            item.addEventListener("click", () => selectRoom(r.sessionCode));
            roomListEl.appendChild(item);
        });
    }

    function updateActiveHeader(room) {
        selectedRoom = room;
        activeCustomerName.textContent = room.customerName;
        activeStatusBadge.textContent = WsCommon.statusLabel(room.status);
        activeStatusBadge.className = "status-pill status-" + room.status;
        const emailPart = room.customerEmail ? ` • ${room.customerEmail}` : "";
        const agentPart = room.assignedAgent ? ` • Phụ trách: ${room.assignedAgent}` : "";
        activeRoomMeta.textContent = `${room.sessionCode}${emailPart} • Chủ đề: ${room.topic}${agentPart}`;

        const closed = room.status === "CLOSED";
        claimBtn.disabled = closed;
        closeRoomBtn.disabled = closed;
        messageInput.disabled = closed;
        sendBtn.disabled = closed;
        messageInput.placeholder = closed
            ? "Phiên hỗ trợ đã đóng."
            : "Nhập phản hồi cho khách hàng...";
    }

    function appendMessage(msg) {
        messagesArea.appendChild(WsCommon.renderMessageElement(msg, "AGENT"));
        messagesArea.scrollTop = messagesArea.scrollHeight;
    }

    function selectRoom(sessionCode) {
        selectedCode = sessionCode;
        typingIndicator.textContent = "";
        renderRoomList();
        sendWs({ action: "JOIN_ROOM", sessionCode: sessionCode });
    }

    function sendTyping(typing) {
        if (!selectedRoom || selectedRoom.status === "CLOSED") return;
        sendWs({
            action: "TYPING",
            sessionCode: selectedRoom.sessionCode,
            senderName: getAgentName(),
            senderRole: "AGENT",
            typing: typing
        });
    }

    function handleServerEvent(data) {
        switch (data.type) {
            case "ROOM_LIST":
                allRooms = data.rooms || [];
                renderRoomList();
                updateStats(data.stats);
                break;

            case "QUICK_REPLIES":
                renderQuickReplies(data.items);
                break;

            case "ROOM_JOINED":
                emptyPanel.classList.add("hidden");
                activeChatPanel.classList.remove("hidden");
                updateActiveHeader(data.room);
                messagesArea.innerHTML = "";
                (data.messages || []).forEach(appendMessage);
                break;

            case "ROOM_UPDATE":
                if (selectedCode === data.room.sessionCode) {
                    updateActiveHeader(data.room);
                }
                break;

            case "CHAT":
                if (data.message && selectedCode === data.message.sessionCode) {
                    appendMessage(data.message);
                    if (data.message.senderRole === "CUSTOMER") {
                        sendWs({ action: "MARK_READ", sessionCode: selectedCode, role: "AGENT" });
                    }
                }
                break;

            case "TYPING":
                if (data.senderRole !== "AGENT") {
                    if (data.typing) {
                        typingIndicator.textContent = `${data.senderName || "Khách hàng"} đang nhập...`;
                        clearTimeout(remoteTypingTimeout);
                        remoteTypingTimeout = setTimeout(() => { typingIndicator.textContent = ""; }, 2500);
                    } else {
                        typingIndicator.textContent = "";
                    }
                }
                break;

            case "ERROR":
                alert(data.message || "Đã xảy ra lỗi.");
                break;
        }
    }

    function connectWebSocket() {
        WsCommon.updateConnectionBadge(connBadge, "connecting", "Đang kết nối...");
        socket = new WebSocket(buildWsUrl());

        socket.onopen = function () {
            WsCommon.updateConnectionBadge(connBadge, "connected", "Trực tuyến");
            if (selectedCode) {
                sendWs({ action: "JOIN_ROOM", sessionCode: selectedCode });
            }
        };

        socket.onmessage = function (event) {
            try {
                handleServerEvent(JSON.parse(event.data));
            } catch (_) {}
        };

        socket.onclose = function () {
            WsCommon.updateConnectionBadge(connBadge, "disconnected", "Mất kết nối");
            setTimeout(connectWebSocket, 2500);
        };

        socket.onerror = function () {
            WsCommon.updateConnectionBadge(connBadge, "disconnected", "Lỗi kết nối");
        };
    }

    filterTabs.addEventListener("click", function (e) {
        const btn = e.target.closest(".tab-btn");
        if (!btn) return;
        filterTabs.querySelectorAll(".tab-btn").forEach((b) => b.classList.remove("active"));
        btn.classList.add("active");
        activeFilter = btn.dataset.filter;
        renderRoomList();
    });

    searchInput.addEventListener("input", renderRoomList);

    claimBtn.addEventListener("click", function () {
        if (!selectedCode) return;
        sendWs({ action: "CLAIM_ROOM", sessionCode: selectedCode, agentName: getAgentName() });
    });

    closeRoomBtn.addEventListener("click", function () {
        if (!selectedCode) return;
        sendWs({ action: "CLOSE_ROOM", sessionCode: selectedCode, closedBy: getAgentName() });
    });

    messageInput.addEventListener("input", function () {
        if (!isTypingSent) {
            isTypingSent = true;
            sendTyping(true);
        }
        clearTimeout(typingTimeout);
        typingTimeout = setTimeout(() => {
            isTypingSent = false;
            sendTyping(false);
        }, 1200);
    });

    messageForm.addEventListener("submit", function (e) {
        e.preventDefault();
        const content = messageInput.value.trim();
        if (!content || !selectedRoom) return;

        sendWs({
            action: "CHAT",
            sessionCode: selectedRoom.sessionCode,
            senderName: getAgentName(),
            senderRole: "AGENT",
            content: content
        });

        messageInput.value = "";
        isTypingSent = false;
        sendTyping(false);
    });

    connectWebSocket();
})();
