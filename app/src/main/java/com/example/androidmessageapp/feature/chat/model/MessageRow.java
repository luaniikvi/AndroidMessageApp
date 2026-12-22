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
    public final CallEntry call;

    public static final class CallEntry {
        public final java.time.Instant time;
        public final String title, subtitle;
        public final boolean outgoing, missed, video;
        public CallEntry(java.time.Instant time, String title, String subtitle, boolean outgoing, boolean missed, boolean video) {
            this.time = time;
            this.title = title;
            this.subtitle = subtitle;
            this.outgoing = outgoing;
            this.missed = missed;
            this.video = video;
        }
    }
    public static MessageRow call(String id, CallEntry entry) {
        return new MessageRow("call:" + id, null, null, null, SendState.SENT, null, entry);
    }
    public static java.util.List<MessageRow> interleave(java.util.List<MessageRow> messages,
            java.util.List<MessageRow> calls) {
        if (calls.isEmpty()) return messages;
        java.util.List<MessageRow> rows = new java.util.ArrayList<>(messages.size()+calls.size());
        int index = 0;
        for (MessageRow row : messages) {
            while (index < calls.size() && (row.message == null
                    || !calls.get(index).call.time.isAfter(row.message.createdAt))) rows.add(calls.get(index++));
            rows.add(row);
        }
        rows.addAll(calls.subList(index,calls.size()));
        return rows;
    }

    private MessageRow(String stableKey, ChatMessage message, SendTextRequest pendingRequest,
            SendFileRequest pendingFileRequest, SendState sendState, ChatFailure failure) {
        this(stableKey, message, pendingRequest, pendingFileRequest, sendState, failure, null);
    }

    private MessageRow(String stableKey, ChatMessage message, SendTextRequest pendingRequest,
            SendFileRequest pendingFileRequest, SendState sendState, ChatFailure failure, CallEntry call) {
        this.call = call;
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
