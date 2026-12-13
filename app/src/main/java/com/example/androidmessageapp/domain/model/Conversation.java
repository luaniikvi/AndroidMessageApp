package com.example.androidmessageapp.domain.model;

import com.example.androidmessageapp.domain.ConversationType;

import java.util.Objects;

/** One row of the conversation list: resolved title plus the last message preview. */
public final class Conversation {

    private final String id;
    private final String title;
    private final ConversationType type;
    private final String lastMessage;

    public Conversation(String id, String title, ConversationType type, String lastMessage) {
        this.id = id;
        this.title = title;
        this.type = type;
        this.lastMessage = lastMessage;
    }

    public String id() {
        return id;
    }

    public String title() {
        return title;
    }

    public ConversationType type() {
        return type;
    }

    public String lastMessage() {
        return lastMessage;
    }

    public boolean isGroup() {
        return type == ConversationType.GROUP;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof Conversation)) return false;
        Conversation conversation = (Conversation) other;
        return id.equals(conversation.id)
                && title.equals(conversation.title)
                && type == conversation.type
                && lastMessage.equals(conversation.lastMessage);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id, title, type, lastMessage);
    }
}
