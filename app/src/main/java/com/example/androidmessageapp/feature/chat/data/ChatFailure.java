package com.example.androidmessageapp.feature.chat.data;

import java.time.Instant;
import java.util.Objects;

/** Safe error code only. Do not retain server messages, private field values, or tokens. */
public final class ChatFailure {
    public final String code;
    public final Instant retryAt;

    public ChatFailure(String code) {
        this(code, null);
    }

    public ChatFailure(String code, Instant retryAt) {
        this.code = Objects.requireNonNull(code);
        this.retryAt = retryAt;
    }

    public boolean canRetryAt(Instant now) {
        if ("RATE_LIMITED".equals(code)) {
            return retryAt != null && !now.isBefore(retryAt);
        }
        return "NETWORK_ERROR".equals(code) || "TIMEOUT".equals(code)
                || "INTERNAL_ERROR".equals(code) || "SERVICE_UNAVAILABLE".equals(code);
    }

    public boolean endsSession() {
        return "AUTH_REQUIRED".equals(code) || "SESSION_REVOKED".equals(code);
    }
}
