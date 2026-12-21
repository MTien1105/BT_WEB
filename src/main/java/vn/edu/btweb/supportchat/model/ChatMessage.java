package vn.edu.btweb.supportchat.model;

import java.time.LocalDateTime;

public class ChatMessage {

    private String id;
    private String sessionCode;
    private String senderName;
    private SenderRole senderRole;
    private MessageType type;
    private String content;
    private String attachmentName;
    private String attachmentType;
    private String attachmentData;
    private LocalDateTime sentAt;

    public ChatMessage() {
    }

    public ChatMessage(String id, String sessionCode, String senderName,
                       SenderRole senderRole, MessageType type, String content, LocalDateTime sentAt) {
        this(id, sessionCode, senderName, senderRole, type, content, null, null, null, sentAt);
    }

    public ChatMessage(String id, String sessionCode, String senderName,
                       SenderRole senderRole, MessageType type, String content,
                       String attachmentName, String attachmentType, String attachmentData,
                       LocalDateTime sentAt) {
        this.id = id;
        this.sessionCode = sessionCode;
        this.senderName = senderName;
        this.senderRole = senderRole;
        this.type = type;
        this.content = content;
        this.attachmentName = attachmentName;
        this.attachmentType = attachmentType;
        this.attachmentData = attachmentData;
        this.sentAt = sentAt;
    }

    public String getId() {
        return id;
    }

    public String getSessionCode() {
        return sessionCode;
    }

    public String getSenderName() {
        return senderName;
    }

    public SenderRole getSenderRole() {
        return senderRole;
    }

    public MessageType getType() {
        return type;
    }

    public String getContent() {
        return content;
    }

    public String getAttachmentName() {
        return attachmentName;
    }

    public String getAttachmentType() {
        return attachmentType;
    }

    public String getAttachmentData() {
        return attachmentData;
    }

    public LocalDateTime getSentAt() {
        return sentAt;
    }
}
