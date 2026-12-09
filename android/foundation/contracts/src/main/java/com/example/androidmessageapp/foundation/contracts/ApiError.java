package com.example.androidmessageapp.foundation.contracts;

import org.json.JSONObject;

/** Never use message matching for control flow or include credentials in messages. */
public final class ApiError {
    public final String code;
    public final int httpStatus;
    public final JSONObject fields;
    public final long retryAfterMillis;
    public ApiError(String code, int httpStatus, JSONObject fields) {
        this(code, httpStatus, fields, 0);
    }
    public ApiError(String code, int httpStatus, JSONObject fields, long retryAfterMillis) {
        this.code = code; this.httpStatus = httpStatus; this.fields = fields; this.retryAfterMillis = retryAfterMillis;
    }
    public boolean accessLost() {
        return httpStatus == 401 || code.equals("ACCESS_DENIED") || code.equals("NOT_FOUND")
                || code.equals("SESSION_REVOKED") || code.equals("CALL_NOT_PARTICIPANT");
    }
}
