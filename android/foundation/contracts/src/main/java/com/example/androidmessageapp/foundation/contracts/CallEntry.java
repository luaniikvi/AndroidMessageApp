package com.example.androidmessageapp.foundation.contracts;

public interface CallEntry {
    void start(String conversationId, String mode);
    void open(String callId);
}
