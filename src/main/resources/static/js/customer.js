(function () {
    const STORAGE_KEY = "caredesk_customer_code";
    const HISTORY_KEY = "caredesk_customer_history";
    const MAX_HISTORY_ITEMS = 10;

    const prechatSection = document.getElementById("prechatSection");
    const prechatError = document.getElementById("prechatError");
    const tabNewChat = document.getElementById("tabNewChat");
    const tabResumeChat = document.getElementById("tabResumeChat");
    const startChatForm = document.getElementById("startChatForm");
    const startChatBtn = document.getElementById("startChatBtn");
    const prechatFileInput = document.getElementById("prechatFileInput");
    const prechatMediaPreview = document.getElementById("prechatMediaPreview");
    const resumeChatForm = document.getElementById("resumeChatForm");
    const resumeChatBtn = document.getElementById("resumeChatBtn");
    const sessionCodeInput = document.getElementById("sessionCodeInput");
    const recentSessionsSection = document.getElementById("recentSessionsSection");
    const recentSessionsList = document.getElementById("recentSessionsList");

    const chatSection = document.getElementById("chatSection");
    const roomTopicEl = document.getElementById("roomTopic");
    const roomStatusBadge = document.getElementById("roomStatusBadge");
    const roomSubInfo = document.getElementById("roomSubInfo");
    const copyCodeBtn = document.getElementById("copyCodeBtn");
    const messagesArea = document.getElementById("messagesArea");
    const typingIndicator = document.getElementById("typingIndicator");
    const composerPreview = document.getElementById("composerPreview");
    const messageForm = document.getElementById("messageForm");
    const chatFileInput = document.getElementById("chatFileInput");
    const attachBtn = document.getElementById("attachBtn");
    const messageInput = document.getElementById("messageInput");
    const sendBtn = document.getElementById("sendBtn");
    const newSessionBtn = document.getElementById("newSessionBtn");
    const connBadge = document.getElementById("connBadge");

    const MAX_ATTACHMENTS = 5;
    let socket = null;
    let currentRoom = null;
    let typingTimeout = null;
    let remoteTypingTimeout = null;
    let isTypingSent = false;
    let pendingAction = null;
    let prechatAttachments = [];
    let pendingExtraAttachments = [];
    let composerAttachments = [];

    function buildWsUrl() {
        const protocol = window.location.protocol === "https:" ? "wss:" : "ws:";
        return `${protocol}//${window.location.host}/ws/chat?role=customer`;
    }

    function showPrechat() {
        chatSection.classList.add("hidden");
        prechatSection.classList.remove("hidden");
    }

    function showChat() {
        prechatSection.classList.add("hidden");
        chatSection.classList.remove("hidden");
    }

    function showError(msg) {
        prechatError.textContent = msg;
        prechatError.classList.remove("hidden");
        startChatBtn.disabled = false;
        resumeChatBtn.disabled = false;
    }

    function renderAttachmentPreview(container, attachments, onRemoveAt) {
        if (!attachments || attachments.length === 0) {
            container.innerHTML = "";
            container.classList.add("hidden");
            return;
        }
        container.classList.remove("hidden");
        container.innerHTML = "";

        attachments.forEach((attachment, index) => {
            const row = document.createElement("div");
            row.className = "attachment-preview-row";

            const info = document.createElement("div");
            info.className = "attachment-preview-info";

            if (attachment.attachmentType.startsWith("image/")) {
                const thumb = document.createElement("img");
                thumb.className = "attachment-preview-thumb";
                thumb.src = attachment.attachmentData;
                info.appendChild(thumb);
            }

            const label = document.createElement("span");
            label.className = "attachment-preview-name";
            const kind = attachment.attachmentType.startsWith("video/") ? "Video" : "Ảnh";
            label.textContent = `${kind}: ${attachment.attachmentName} (${WsCommon.formatBytes(attachment.size)})`;
            info.appendChild(label);

            const removeBtn = document.createElement("button");
            removeBtn.type = "button";
            removeBtn.className = "btn btn-outline btn-sm";
            removeBtn.textContent = "Bỏ";
            removeBtn.addEventListener("click", () => onRemoveAt(index));

            row.appendChild(info);
            row.appendChild(removeBtn);
            container.appendChild(row);
        });
    }

    function clearPrechatAttachments() {
        prechatAttachments = [];
        prechatFileInput.value = "";
        renderAttachmentPreview(prechatMediaPreview, prechatAttachments, removePrechatAttachment);
    }

    function removePrechatAttachment(index) {
        prechatAttachments.splice(index, 1);
        renderAttachmentPreview(prechatMediaPreview, prechatAttachments, removePrechatAttachment);
    }

    function clearComposerAttachments() {
        composerAttachments = [];
        chatFileInput.value = "";
        renderAttachmentPreview(composerPreview, composerAttachments, removeComposerAttachment);
    }

    function removeComposerAttachment(index) {
        composerAttachments.splice(index, 1);
        renderAttachmentPreview(composerPreview, composerAttachments, removeComposerAttachment);
    }

    async function appendSelectedFiles(fileList, targetArray) {
        const files = Array.from(fileList || []);
        for (const file of files) {
            if (targetArray.length >= MAX_ATTACHMENTS) {
                throw new Error(`Bạn chỉ có thể gửi tối đa ${MAX_ATTACHMENTS} tệp trong một lần.`);
            }
            const parsed = await WsCommon.readMediaFile(file);
            if (parsed) {
                targetArray.push(parsed);
            }
        }
    }

    function loadSessionHistory() {
        try {
            const raw = localStorage.getItem(HISTORY_KEY);
            const list = raw ? JSON.parse(raw) : [];
            return Array.isArray(list) ? list : [];
        } catch (_) {
            return [];
        }
    }

    function saveSessionToHistory(room) {
        if (!room || !room.sessionCode) return;
        const list = loadSessionHistory().filter((item) => item.sessionCode !== room.sessionCode);
        list.unshift({
            sessionCode: room.sessionCode,
            topic: room.topic || "Phiên hỗ trợ",
            status: room.status || "WAITING",
            updatedAt: room.updatedAt || new Date().toISOString()
        });
        localStorage.setItem(HISTORY_KEY, JSON.stringify(list.slice(0, MAX_HISTORY_ITEMS)));
        renderRecentSessions();
    }

    function removeSessionFromHistory(code) {
        const list = loadSessionHistory().filter((item) => item.sessionCode !== code);
        localStorage.setItem(HISTORY_KEY, JSON.stringify(list));
        renderRecentSessions();
    }

    function renderRecentSessions() {
        const list = loadSessionHistory();
        if (list.length === 0) {
            recentSessionsSection.classList.add("hidden");
            recentSessionsList.innerHTML = "";
            return;
        }
        recentSessionsSection.classList.remove("hidden");
        recentSessionsList.innerHTML = "";

        list.forEach((item) => {
            const row = document.createElement("div");
            row.className = "recent-session-item";

            const main = document.createElement("div");
            main.className = "recent-session-main";
            const timeText = item.updatedAt ? new Date(item.updatedAt).toLocaleString("vi-VN") : "";
            main.innerHTML = `
                <div style="display:flex;align-items:center;gap:8px;">
                    <span class="recent-session-code">${WsCommon.escapeHtml(item.sessionCode)}</span>
                    <span class="status-pill status-${WsCommon.escapeHtml(item.status || "WAITING")}">${WsCommon.statusLabel(item.status)}</span>
                </div>
                <div class="recent-session-topic">${WsCommon.escapeHtml(item.topic)}</div>
                <div class="recent-session-time">${WsCommon.escapeHtml(timeText)}</div>
            `;
            main.addEventListener("click", () => {
                prechatError.classList.add("hidden");
                sessionCodeInput.value = item.sessionCode;
                resumeChatBtn.disabled = true;
                sendOrQueue({ action: "JOIN_ROOM", sessionCode: item.sessionCode });
            });

            const removeBtn = document.createElement("button");
            removeBtn.type = "button";
            removeBtn.className = "btn btn-outline btn-sm";
            removeBtn.textContent = "Xóa";
            removeBtn.addEventListener("click", (e) => {
                e.stopPropagation();
                removeSessionFromHistory(item.sessionCode);
            });

            row.appendChild(main);
            row.appendChild(removeBtn);
            recentSessionsList.appendChild(row);
        });
    }

    function setRoomHeader(room) {
        currentRoom = room;
        roomTopicEl.textContent = room.topic;
        roomStatusBadge.textContent = WsCommon.statusLabel(room.status);
        roomStatusBadge.className = "status-pill status-" + room.status;

        const agentText = room.assignedAgent ? ` • Nhân viên: ${room.assignedAgent}` : " • Đang chờ nhân viên tiếp nhận";
        roomSubInfo.textContent = `Mã phiên: ${room.sessionCode} • Khách: ${room.customerName}${agentText}`;
        copyCodeBtn.classList.remove("hidden");
        saveSessionToHistory(room);

        const closed = room.status === "CLOSED";
        messageInput.disabled = closed;
        attachBtn.disabled = closed;
        sendBtn.disabled = closed;
        if (closed) {
            clearComposerAttachments();
        }
        messageInput.placeholder = closed
            ? "Phiên hỗ trợ đã kết thúc. Nhấn 'Phiên mới' để tạo yêu cầu khác."
            : "Nhập tin nhắn hoặc đính kèm ảnh/video...";
    }

    function appendMessage(msg) {
        messagesArea.appendChild(WsCommon.renderMessageElement(msg, "CUSTOMER"));
        messagesArea.scrollTop = messagesArea.scrollHeight;
    }

    function sendWs(payload) {
        if (socket && socket.readyState === WebSocket.OPEN) {
            socket.send(JSON.stringify(payload));
            return true;
        }
        return false;
    }

    function handleServerEvent(data) {
        switch (data.type) {
            case "ROOM_JOINED":
                prechatError.classList.add("hidden");
                startChatBtn.disabled = false;
                resumeChatBtn.disabled = false;
                clearPrechatAttachments();
                sessionStorage.setItem(STORAGE_KEY, data.room.sessionCode);
                setRoomHeader(data.room);
                messagesArea.innerHTML = "";
                (data.messages || []).forEach(appendMessage);
                typingIndicator.textContent = "";
                showChat();
                if (pendingExtraAttachments.length > 0) {
                    const extras = pendingExtraAttachments.slice();
                    pendingExtraAttachments = [];
                    extras.forEach((att) => {
                        sendWs({
                            action: "CHAT",
                            sessionCode: data.room.sessionCode,
                            senderName: data.room.customerName,
                            senderRole: "CUSTOMER",
                            content: "",
                            attachmentName: att.attachmentName,
                            attachmentType: att.attachmentType,
                            attachmentData: att.attachmentData
                        });
                    });
                }
                break;

            case "ROOM_UPDATE":
                if (currentRoom && data.room && data.room.sessionCode === currentRoom.sessionCode) {
                    setRoomHeader(data.room);
                }
                break;

            case "CHAT":
                if (data.message && currentRoom && data.message.sessionCode === currentRoom.sessionCode) {
                    appendMessage(data.message);
                    if (data.message.senderRole === "AGENT") {
                        sendWs({ action: "MARK_READ", sessionCode: currentRoom.sessionCode, role: "CUSTOMER" });
                    }
                }
                break;

            case "TYPING":
                if (data.senderRole !== "CUSTOMER") {
                    if (data.typing) {
                        typingIndicator.textContent = `${data.senderName || "Nhân viên CSKH"} đang nhập...`;
                        clearTimeout(remoteTypingTimeout);
                        remoteTypingTimeout = setTimeout(() => { typingIndicator.textContent = ""; }, 2500);
                    } else {
                        typingIndicator.textContent = "";
                    }
                }
                break;

            case "ERROR":
                if (prechatSection.classList.contains("hidden")) {
                    alert(data.message || "Đã xảy ra lỗi.");
                } else {
                    showError(data.message || "Đã xảy ra lỗi.");
                }
                break;
        }
    }

    function connectWebSocket() {
        WsCommon.updateConnectionBadge(connBadge, "connecting", "Đang kết nối...");
        socket = new WebSocket(buildWsUrl());

        socket.onopen = function () {
            WsCommon.updateConnectionBadge(connBadge, "connected", "Trực tuyến");
            if (pendingAction) {
                sendWs(pendingAction);
                pendingAction = null;
            } else if (currentRoom) {
                sendWs({ action: "JOIN_ROOM", sessionCode: currentRoom.sessionCode });
            }
        };

        socket.onmessage = function (event) {
            try {
                handleServerEvent(JSON.parse(event.data));
            } catch (_) {}
        };

        socket.onclose = function (event) {
            WsCommon.updateConnectionBadge(connBadge, "disconnected", "Mất kết nối");
            if (startChatBtn.disabled && !prechatSection.classList.contains("hidden")) {
                const reason = event && event.code === 1009
                    ? "Tệp gửi đi vượt quá giới hạn WebSocket của máy chủ."
                    : "Kết nối bị gián đoạn khi gửi yêu cầu. Vui lòng thử lại (hoặc khởi động lại server).";
                showError(reason);
            }
            if (resumeChatBtn.disabled && !prechatSection.classList.contains("hidden")) {
                showError("Kết nối bị gián đoạn. Vui lòng thử lại.");
            }
            setTimeout(connectWebSocket, 2500);
        };

        socket.onerror = function () {
            WsCommon.updateConnectionBadge(connBadge, "disconnected", "Lỗi kết nối");
        };
    }

    function sendOrQueue(payload) {
        if (!sendWs(payload)) {
            pendingAction = payload;
        }
    }

    function switchMode(mode) {
        prechatError.classList.add("hidden");
        if (mode === "resume") {
            tabNewChat.classList.remove("active");
            tabResumeChat.classList.add("active");
            startChatForm.classList.add("hidden");
            resumeChatForm.classList.remove("hidden");
            sessionCodeInput.focus();
        } else {
            tabResumeChat.classList.remove("active");
            tabNewChat.classList.add("active");
            resumeChatForm.classList.add("hidden");
            startChatForm.classList.remove("hidden");
        }
    }

    function sendTyping(typing) {
        if (!currentRoom || currentRoom.status === "CLOSED") return;
        sendWs({
            action: "TYPING",
            sessionCode: currentRoom.sessionCode,
            senderName: currentRoom.customerName,
            senderRole: "CUSTOMER",
            typing: typing
        });
    }

    tabNewChat.addEventListener("click", () => switchMode("new"));
    tabResumeChat.addEventListener("click", () => {
        renderRecentSessions();
        switchMode("resume");
    });

    copyCodeBtn.addEventListener("click", async () => {
        if (!currentRoom) return;
        try {
            await navigator.clipboard.writeText(currentRoom.sessionCode);
            const original = copyCodeBtn.textContent;
            copyCodeBtn.textContent = "Đã sao chép!";
            setTimeout(() => { copyCodeBtn.textContent = original; }, 1500);
        } catch (_) {
            alert("Mã phiên của bạn: " + currentRoom.sessionCode);
        }
    });

    prechatFileInput.addEventListener("change", async function () {
        prechatError.classList.add("hidden");
        try {
            await appendSelectedFiles(prechatFileInput.files, prechatAttachments);
            prechatFileInput.value = "";
            renderAttachmentPreview(prechatMediaPreview, prechatAttachments, removePrechatAttachment);
        } catch (err) {
            prechatFileInput.value = "";
            renderAttachmentPreview(prechatMediaPreview, prechatAttachments, removePrechatAttachment);
            showError(err.message);
        }
    });

    attachBtn.addEventListener("click", () => {
        if (!attachBtn.disabled) {
            chatFileInput.click();
        }
    });

    chatFileInput.addEventListener("change", async function () {
        try {
            await appendSelectedFiles(chatFileInput.files, composerAttachments);
            chatFileInput.value = "";
            renderAttachmentPreview(composerPreview, composerAttachments, removeComposerAttachment);
            messageInput.focus();
        } catch (err) {
            chatFileInput.value = "";
            renderAttachmentPreview(composerPreview, composerAttachments, removeComposerAttachment);
            alert(err.message);
        }
    });

    startChatForm.addEventListener("submit", function (e) {
        e.preventDefault();
        prechatError.classList.add("hidden");
        startChatBtn.disabled = true;

        const payload = {
            action: "CREATE_ROOM",
            customerName: document.getElementById("customerName").value.trim(),
            customerEmail: document.getElementById("customerEmail").value.trim(),
            topic: document.getElementById("topic").value.trim(),
            initialMessage: document.getElementById("initialMessage").value.trim()
        };
        if (prechatAttachments.length > 0) {
            const first = prechatAttachments[0];
            payload.attachmentName = first.attachmentName;
            payload.attachmentType = first.attachmentType;
            payload.attachmentData = first.attachmentData;
            pendingExtraAttachments = prechatAttachments.slice(1);
        } else {
            pendingExtraAttachments = [];
        }
        sendOrQueue(payload);
    });

    resumeChatForm.addEventListener("submit", function (e) {
        e.preventDefault();
        prechatError.classList.add("hidden");
        const code = sessionCodeInput.value.trim().toUpperCase();
        if (!code) {
            showError("Vui lòng nhập mã phiên hỗ trợ.");
            return;
        }
        resumeChatBtn.disabled = true;
        sendOrQueue({ action: "JOIN_ROOM", sessionCode: code });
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
        if ((!content && composerAttachments.length === 0) || !currentRoom) return;

        if (composerAttachments.length === 0) {
            sendWs({
                action: "CHAT",
                sessionCode: currentRoom.sessionCode,
                senderName: currentRoom.customerName,
                senderRole: "CUSTOMER",
                content: content
            });
        } else {
            composerAttachments.forEach((att, idx) => {
                sendWs({
                    action: "CHAT",
                    sessionCode: currentRoom.sessionCode,
                    senderName: currentRoom.customerName,
                    senderRole: "CUSTOMER",
                    content: idx === 0 ? content : "",
                    attachmentName: att.attachmentName,
                    attachmentType: att.attachmentType,
                    attachmentData: att.attachmentData
                });
            });
        }

        messageInput.value = "";
        clearComposerAttachments();
        isTypingSent = false;
        sendTyping(false);
    });

    newSessionBtn.addEventListener("click", function () {
        sessionStorage.removeItem(STORAGE_KEY);
        currentRoom = null;
        startChatForm.reset();
        resumeChatForm.reset();
        pendingExtraAttachments = [];
        clearPrechatAttachments();
        clearComposerAttachments();
        messagesArea.innerHTML = "";
        typingIndicator.textContent = "";
        switchMode("new");
        showPrechat();
    });

    connectWebSocket();
    renderRecentSessions();

    const urlCode = new URLSearchParams(window.location.search).get("code");
    const savedCode = sessionStorage.getItem(STORAGE_KEY);
    if (urlCode) {
        switchMode("resume");
        sessionCodeInput.value = urlCode.toUpperCase();
        sendOrQueue({ action: "JOIN_ROOM", sessionCode: urlCode.toUpperCase() });
    } else if (savedCode) {
        sendOrQueue({ action: "JOIN_ROOM", sessionCode: savedCode });
    }
})();
