package com.example.androidmessageapp.domain.usecase;

import com.example.androidmessageapp.common.Callback;
import com.example.androidmessageapp.common.Result;
import com.example.androidmessageapp.domain.ErrorCode;
import com.example.androidmessageapp.domain.model.Conversation;
import com.example.androidmessageapp.domain.repository.ConversationRepositoryPort;

import java.util.List;

/** Loads the conversation list for one account. */
public final class GetConversations {

    private final ConversationRepositoryPort conversations;

    public GetConversations(ConversationRepositoryPort conversations) {
        this.conversations = conversations;
    }

    public void execute(String userId, Callback<List<Conversation>> callback) {
        if (isBlank(userId)) {
            callback.onResult(Result.failure(ErrorCode.INVALID_INPUT));
            return;
        }
        conversations.conversationsOf(userId, callback);
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }
}
