package com.example.androidmessageapp.foundation.contracts;

import java.util.Objects;

/** A local transport failure, distinct from an HTTP API error. Contains no request data. */
public final class TransportError {
    public final String code;
    public final long retryAfterMillis;

    public TransportError(String code, long retryAfterMillis) {
        this.code = Objects.requireNonNull(code, "code");
        if (code.isEmpty() || retryAfterMillis < 0) throw new IllegalArgumentException("Transport error");
        this.retryAfterMillis = retryAfterMillis;
    }

    public ApiError asApiError() { return new ApiError(code, 0, null, retryAfterMillis); }

    public static TransportError fromApiError(ApiError error) {
        Objects.requireNonNull(error, "error");
        if (error.httpStatus != 0) throw new IllegalArgumentException("HTTP errors are not transport failures");
        return new TransportError(error.code, Math.max(0, error.retryAfterMillis));
    }
}
