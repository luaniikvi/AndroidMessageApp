package com.example.androidmessageapp.domain.usecase;

import com.example.androidmessageapp.common.Callback;
import com.example.androidmessageapp.common.Result;
import com.example.androidmessageapp.domain.ErrorCode;
import com.example.androidmessageapp.domain.model.Message;
import com.example.androidmessageapp.domain.repository.MessageRepositoryPort;

/**
 * Validates and stores one outgoing message. The 1..4000 code-point rule lives here rather than
 * in the Activity so the same rule protects every caller (screen, bubble, retry).
 */
public final class SendMessage {

    /** Inclusive code-point limit, matching the server contract for TEXT messages. */
    public static final int MAX_CONTENT_CODE_POINTS = 4000;

    private final MessageRepositoryPort messages;

    public SendMessage(MessageRepositoryPort messages) {
        this.messages = messages;
    }

    public void execute(String senderId, String conversationId, String content,
            Callback<Message> callback) {
        if (GetMessages.isBlank(senderId) || GetMessages.isBlank(conversationId)) {
            callback.onResult(Result.failure(ErrorCode.INVALID_INPUT));
            return;
        }
        String trimmed = content == null ? "" : content.trim();
        if (trimmed.isEmpty()
                || trimmed.codePointCount(0, trimmed.length()) > MAX_CONTENT_CODE_POINTS) {
            callback.onResult(Result.failure(ErrorCode.INVALID_INPUT));
            return;
        }
        messages.send(senderId, conversationId, trimmed, callback);
    }
}
