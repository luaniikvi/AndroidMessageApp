package com.example.androidmessageapp.chat.data;

import com.example.androidmessageapp.chat.models.ChatMessage;
import com.example.androidmessageapp.chat.models.SendFileRequest;

/** POST /api/v1/conversations/{id}/messages for the FILE union member. */
public interface ChatFileApi {
    Subscription sendFile(SessionScope session, String conversationId, SendFileRequest request,
            ChatApi.Callback<ChatMessage> callback);
}
