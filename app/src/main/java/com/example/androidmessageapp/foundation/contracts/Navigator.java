package com.example.androidmessageapp.foundation.contracts;

public interface Navigator {
    void open(Route route);
    void pickConversation(String requestId, PickResult callback);
    interface PickResult { void complete(String conversationIdOrNull); }
}
