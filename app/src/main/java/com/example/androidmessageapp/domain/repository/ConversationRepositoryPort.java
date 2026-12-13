package com.example.androidmessageapp.domain.repository;

import com.example.androidmessageapp.common.Callback;
import com.example.androidmessageapp.domain.model.Conversation;

import java.util.List;

public interface ConversationRepositoryPort {

    void conversationsOf(String userId, Callback<List<Conversation>> callback);

    void createDirect(String userId, String otherUserId, Callback<Conversation> callback);
}
