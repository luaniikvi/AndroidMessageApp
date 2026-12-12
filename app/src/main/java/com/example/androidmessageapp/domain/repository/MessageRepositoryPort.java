package com.example.androidmessageapp.domain.repository;

import com.example.androidmessageapp.common.Callback;
import com.example.androidmessageapp.domain.model.Message;

import java.util.List;

public interface MessageRepositoryPort {

    void messagesOf(String conversationId, Callback<List<Message>> callback);

    void send(String senderId, String conversationId, String content, Callback<Message> callback);
}
