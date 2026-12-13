package com.example.androidmessageapp.feature.identity.model;

import java.util.Locale;
import java.util.UUID;

public final class Validation {
    private Validation() {
    }

    public static String email(String value) {
        String email = value.trim().toLowerCase(Locale.ROOT);
        if (email.length() > 254 || !email.matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+")) {
            throw new IllegalArgumentException();
        }
        return email;
    }

    public static String text(String value, int max, boolean required) {
        if (required && value.trim().isEmpty() || value.codePointCount(0, value.length()) > max) {
            throw new IllegalArgumentException();
        }
        return value;
    }

    public static String password(String value) {
        if (value.length() < 8 || value.length() > 128) {
            throw new IllegalArgumentException();
        }
        return value;
    }

    public static String id(String value) {
        if (!UUID.fromString(value).toString().equalsIgnoreCase(value)) {
            throw new IllegalArgumentException();
        }
        return value;
    }
}

