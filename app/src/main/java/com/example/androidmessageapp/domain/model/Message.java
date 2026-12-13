package com.example.androidmessageapp.domain.model;

import java.util.Objects;

/** One message row rendered by the chat screen. Immutable, so DiffUtil can compare it. */
public final class Message {

    private final String id;
    private final String senderId;
    private final String content;
    private final long sentAt;

    public Message(String id, String senderId, String content, long sentAt) {
        this.id = id;
        this.senderId = senderId;
        this.content = content;
        this.sentAt = sentAt;
    }

    public String id() {
        return id;
    }

    public String senderId() {
        return senderId;
    }

    public String content() {
        return content;
    }

    public long sentAt() {
        return sentAt;
    }

    public boolean isMine(String currentUserId) {
        return currentUserId != null && currentUserId.equals(senderId);
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof Message)) return false;
        Message message = (Message) other;
        return sentAt == message.sentAt
                && id.equals(message.id)
                && senderId.equals(message.senderId)
                && content.equals(message.content);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id, senderId, content, sentAt);
    }
}
