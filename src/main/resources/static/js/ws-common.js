/**
 * Shared helpers for escaping HTML, formatting timestamps, rendering chat messages & media.
 */
window.WsCommon = (function () {
    const MAX_MEDIA_BYTES = 10 * 1024 * 1024; // 10 MB

    function escapeHtml(text) {
        if (text === null || text === undefined) return "";
        return String(text)
            .replace(/&/g, "&amp;")
            .replace(/</g, "&lt;")
            .replace(/>/g, "&gt;")
            .replace(/"/g, "&quot;")
            .replace(/'/g, "&#039;");
    }

    function formatTime(isoString) {
        if (!isoString) return "";
        const date = new Date(isoString);
        if (Number.isNaN(date.getTime())) return "";
        return date.toLocaleTimeString("vi-VN", {
            hour: "2-digit",
            minute: "2-digit"
        });
    }

    function formatBytes(bytes) {
        if (!bytes) return "";
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return (bytes / 1024).toFixed(1) + " KB";
        return (bytes / (1024 * 1024)).toFixed(1) + " MB";
    }

    function statusLabel(status) {
        switch (status) {
            case "WAITING": return "Đang chờ";
            case "ACTIVE": return "Đang hỗ trợ";
            case "CLOSED": return "Đã đóng";
            default: return status || "";
        }
    }

    function updateConnectionBadge(el, state, text) {
        if (!el) return;
        el.className = "conn-badge " + state;
        const label = el.querySelector(".conn-text");
        if (label) {
            label.textContent = text;
        }
    }

    function readMediaFile(file) {
        return new Promise((resolve, reject) => {
            if (!file) {
                resolve(null);
                return;
            }
            if (!file.type || (!file.type.startsWith("image/") && !file.type.startsWith("video/"))) {
                reject(new Error("Chỉ hỗ trợ tệp hình ảnh (PNG, JPG, GIF, WEBP) hoặc video (MP4, WEBM)."));
                return;
            }
            if (file.size > MAX_MEDIA_BYTES) {
                reject(new Error("Tệp quá lớn. Vui lòng chọn ảnh hoặc video nhỏ hơn 10 MB."));
                return;
            }
            const reader = new FileReader();
            reader.onload = () => {
                resolve({
                    attachmentName: file.name,
                    attachmentType: file.type,
                    attachmentData: reader.result,
                    size: file.size
                });
            };
            reader.onerror = () => reject(new Error("Không thể đọc tệp đã chọn."));
            reader.readAsDataURL(file);
        });
    }

    function openImageLightbox(src) {
        const overlay = document.createElement("div");
        overlay.className = "lightbox-overlay";
        const img = document.createElement("img");
        img.src = src;
        overlay.appendChild(img);
        overlay.addEventListener("click", () => overlay.remove());
        document.body.appendChild(overlay);
    }

    function renderMessageElement(msg, myRole) {
        const row = document.createElement("div");
        if (msg.senderRole === "SYSTEM" || msg.type === "SYSTEM" || msg.type === "JOIN" || msg.type === "LEAVE") {
            row.className = "msg-row system";
            row.innerHTML = `<div class="msg-bubble">${escapeHtml(msg.content)} • ${escapeHtml(formatTime(msg.sentAt))}</div>`;
            return row;
        }

        const isOutgoing = msg.senderRole === myRole;
        row.className = "msg-row " + (isOutgoing ? "outgoing" : "incoming");

        const meta = document.createElement("div");
        meta.className = "msg-meta";
        meta.textContent = `${msg.senderName} • ${formatTime(msg.sentAt)}`;
        row.appendChild(meta);

        const bubble = document.createElement("div");
        bubble.className = "msg-bubble";

        if (msg.content) {
            const textEl = document.createElement("div");
            textEl.textContent = msg.content;
            bubble.appendChild(textEl);
        }

        if (msg.attachmentData && typeof msg.attachmentData === "string") {
            const mediaWrap = document.createElement("div");
            mediaWrap.className = "msg-media";

            if (msg.attachmentType && msg.attachmentType.startsWith("image/") && msg.attachmentData.startsWith("data:image/")) {
                const img = document.createElement("img");
                img.src = msg.attachmentData;
                img.alt = msg.attachmentName || "Hình ảnh minh chứng";
                img.addEventListener("click", () => openImageLightbox(msg.attachmentData));
                mediaWrap.appendChild(img);
                bubble.appendChild(mediaWrap);
            } else if (msg.attachmentType && msg.attachmentType.startsWith("video/") && msg.attachmentData.startsWith("data:video/")) {
                const video = document.createElement("video");
                video.src = msg.attachmentData;
                video.controls = true;
                video.preload = "metadata";
                mediaWrap.appendChild(video);
                bubble.appendChild(mediaWrap);
            }

            if (msg.attachmentName) {
                const caption = document.createElement("div");
                caption.className = "msg-media-name";
                caption.textContent = msg.attachmentName;
                bubble.appendChild(caption);
            }
        }

        row.appendChild(bubble);
        return row;
    }

    return {
        escapeHtml,
        formatTime,
        formatBytes,
        statusLabel,
        updateConnectionBadge,
        readMediaFile,
        renderMessageElement
    };
})();
