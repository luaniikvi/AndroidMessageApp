package com.example.androidmessageapp.domain;

/** Conversation kind stored as TEXT in Room; the enum is the single source of that value. */
public enum ConversationType {
    DIRECT("DIRECT"),
    GROUP("GROUP");

    private final String value;

    ConversationType(String value) {
        this.value = value;
    }

    public String value() {
        return value;
    }

    public static ConversationType fromValue(String value) {
        for (ConversationType type : values()) {
            if (type.value.equals(value)) return type;
        }
        return DIRECT;
    }
}
