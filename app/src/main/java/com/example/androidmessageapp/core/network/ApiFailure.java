package com.example.androidmessageapp.core.network;

public final class ApiFailure
extends Exception {
    public final String code;
    public final int status;
    public final String fields;
    public final String retryAfter;
    /**
     * The server's own human-readable explanation, when it sent one. Screens that
     * know their own context (a login form rejecting a password, a register form
     * rejecting a duplicate email) show this instead of guessing from the status
     * code, because one status can mean several things.
     */
    public final String message;

    public ApiFailure(String code, int status, String fields, String retryAfter) {
        this(code, status, fields, retryAfter, null);
    }

    public ApiFailure(String code, int status, String fields, String retryAfter, String message) {
        super(message == null || message.isEmpty() ? code : message);
        this.code = code;
        this.status = status;
        this.fields = fields;
        this.retryAfter = retryAfter;
        this.message = message;
    }

    public ApiFailure(String code) {
        this(code, 0, null, null);
    }
}

