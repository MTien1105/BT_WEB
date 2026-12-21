package vn.edu.btweb.supportchat.model;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

public class ChatRoom {

    private String sessionCode;
    private String customerName;
    private String customerEmail;
    private String topic;
    private String assignedAgent;
    private RoomStatus status = RoomStatus.WAITING;
    private int unreadForAgent = 0;
    private int unreadForCustomer = 0;
    private String lastMessagePreview = "";
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private LocalDateTime closedAt;
    private final List<ChatMessage> messages = new ArrayList<>();

    public ChatRoom(String sessionCode, String customerName, String customerEmail, String topic) {
        this.sessionCode = sessionCode;
        this.customerName = customerName;
        this.customerEmail = customerEmail;
        this.topic = topic;
        this.createdAt = LocalDateTime.now();
        this.updatedAt = this.createdAt;
    }

    public String getSessionCode() {
        return sessionCode;
    }

    public String getCustomerName() {
        return customerName;
    }

    public String getCustomerEmail() {
        return customerEmail;
    }

    public String getTopic() {
        return topic;
    }

    public String getAssignedAgent() {
        return assignedAgent;
    }

    public void setAssignedAgent(String assignedAgent) {
        this.assignedAgent = assignedAgent;
    }

    public RoomStatus getStatus() {
        return status;
    }

    public void setStatus(RoomStatus status) {
        this.status = status;
    }

    public int getUnreadForAgent() {
        return unreadForAgent;
    }

    public void setUnreadForAgent(int unreadForAgent) {
        this.unreadForAgent = unreadForAgent;
    }

    public int getUnreadForCustomer() {
        return unreadForCustomer;
    }

    public void setUnreadForCustomer(int unreadForCustomer) {
        this.unreadForCustomer = unreadForCustomer;
    }

    public String getLastMessagePreview() {
        return lastMessagePreview;
    }

    public void setLastMessagePreview(String lastMessagePreview) {
        this.lastMessagePreview = lastMessagePreview;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(LocalDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }

    public LocalDateTime getClosedAt() {
        return closedAt;
    }

    public void setClosedAt(LocalDateTime closedAt) {
        this.closedAt = closedAt;
    }

    public List<ChatMessage> getMessages() {
        return messages;
    }
}
