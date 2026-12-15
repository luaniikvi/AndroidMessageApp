package com.example.androidmessageapp.feature.chat.model;

import java.util.UUID;

/** Validation shared by the chat boundary. Never includes private input in exceptions. */
public final class ChatValues {
    private ChatValues() { }

    public static String id(String value) {
        try {
            if (value != null && UUID.fromString(value).toString().equalsIgnoreCase(value)) {
                return value.toLowerCase(java.util.Locale.ROOT);
            }
        } catch (IllegalArgumentException exception) {
            // UUID's exception includes its input. Replace it without retaining a cause.
        }
        throw new IllegalArgumentException("Expected UUID");
    }

    public static String text(String value, int maximum, boolean required) {
        if (value == null) {
            if (required) {
                throw new IllegalArgumentException("Text required");
            }
            return null;
        }
        if (value.codePointCount(0, value.length()) > maximum
                || (required && value.codePoints().allMatch(c -> Character.isWhitespace(c)
                        || Character.isSpaceChar(c)))) {
            throw new IllegalArgumentException("Invalid text length");
        }
        return value;
    }
}
