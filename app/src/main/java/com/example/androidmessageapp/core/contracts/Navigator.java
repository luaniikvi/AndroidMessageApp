package com.example.androidmessageapp.core.contracts;

public interface Navigator {
    void open(Route route);
    void pickConversation(String requestId, PickResult callback);
    interface PickResult { void complete(String conversationIdOrNull); }
}
