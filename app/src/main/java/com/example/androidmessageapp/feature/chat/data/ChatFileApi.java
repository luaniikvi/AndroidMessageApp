package com.example.androidmessageapp.feature.chat.data;

import com.example.androidmessageapp.feature.chat.model.ChatMessage;
import com.example.androidmessageapp.feature.chat.model.SendFileRequest;

/** POST /api/v1/conversations/{id}/messages for the FILE union member. */
public interface ChatFileApi {
    Subscription sendFile(SessionScope session, String conversationId, SendFileRequest request,
            ChatApi.Callback<ChatMessage> callback);
}
