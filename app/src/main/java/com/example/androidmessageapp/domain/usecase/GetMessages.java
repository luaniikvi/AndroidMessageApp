package com.example.androidmessageapp.domain.usecase;

import com.example.androidmessageapp.common.Callback;
import com.example.androidmessageapp.common.Result;
import com.example.androidmessageapp.domain.ErrorCode;
import com.example.androidmessageapp.domain.model.Message;
import com.example.androidmessageapp.domain.repository.MessageRepositoryPort;

import java.util.List;

/** Loads one conversation's history. */
public final class GetMessages {

    private final MessageRepositoryPort messages;

    public GetMessages(MessageRepositoryPort messages) {
        this.messages = messages;
    }

    public void execute(String conversationId, Callback<List<Message>> callback) {
        if (isBlank(conversationId)) {
            callback.onResult(Result.failure(ErrorCode.INVALID_INPUT));
            return;
        }
        messages.messagesOf(conversationId, callback);
    }

    static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }
}
