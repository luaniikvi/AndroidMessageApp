package com.example.androidmessageapp.feature.chat.model;

/** The exact immutable TEXT send body. Actor, seq and server time are never submitted. */
public final class SendTextRequest {
    public final String clientMessageId;
    public final ChatMessage.Type type = ChatMessage.Type.TEXT;
    public final String text;
    public final String replyToMessageId;

    public SendTextRequest(String clientMessageId, String text, String replyToMessageId) {
        this.clientMessageId = ChatValues.id(clientMessageId);
        this.text = ChatValues.text(text, 4000, true);
        this.replyToMessageId = replyToMessageId == null ? null : ChatValues.id(replyToMessageId);
    }
}
