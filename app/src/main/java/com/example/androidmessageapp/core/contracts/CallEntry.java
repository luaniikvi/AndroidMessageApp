package com.example.androidmessageapp.core.contracts;

public interface CallEntry {
    void start(String conversationId, String mode);
    void open(String callId);
}
