package com.example.androidmessageapp.feature.chat.model;

import com.example.androidmessageapp.feature.chat.data.ChatFailure;

/** Local sends have no invented server seq, timestamp, or receipt. */
public final class MessageRow {
    public enum SendState { SENDING, FAILED, SENT }

    public final String stableKey;
    public final ChatMessage message;
    public final SendTextRequest pendingRequest;
    public final SendFileRequest pendingFileRequest;
    public final SendState sendState;
    public final ChatFailure failure;

    private MessageRow(String stableKey, ChatMessage message, SendTextRequest pendingRequest,
            SendFileRequest pendingFileRequest, SendState sendState, ChatFailure failure) {
        this.stableKey = stableKey;
        this.message = message;
        this.pendingRequest = pendingRequest;
        this.pendingFileRequest = pendingFileRequest;
        this.sendState = sendState;
        this.failure = failure;
    }

    public static MessageRow sent(ChatMessage message) {
        return new MessageRow(message.clientKey(), message, null, null, SendState.SENT, null);
    }

    public static MessageRow outgoing(String userId, SendTextRequest request, ChatFailure failure) {
        return new MessageRow(userId + ":" + request.clientMessageId, null, request, null,
                failure == null ? SendState.SENDING : SendState.FAILED, failure);
    }

    public static MessageRow outgoingFile(String userId, SendFileRequest request,
            ChatFailure failure) {
        return new MessageRow(userId + ":" + request.clientMessageId, null, null, request,
                failure == null ? SendState.SENDING : SendState.FAILED, failure);
    }
}
