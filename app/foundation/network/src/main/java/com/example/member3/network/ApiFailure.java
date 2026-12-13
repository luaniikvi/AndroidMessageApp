package com.example.member3.network;

public final class ApiFailure
extends Exception {
    public final String code;
    public final int status;
    public final String fields;
    public final String retryAfter;

    public ApiFailure(String code, int status, String fields, String retryAfter) {
        super(code);
        this.code = code;
        this.status = status;
        this.fields = fields;
        this.retryAfter = retryAfter;
    }

    public ApiFailure(String code) {
        this(code, 0, null, null);
    }
}

