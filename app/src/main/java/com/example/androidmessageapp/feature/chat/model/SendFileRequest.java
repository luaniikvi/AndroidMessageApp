package com.example.androidmessageapp.feature.chat.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/** Immutable FILE message body. The server supplies sender, sequence and time. */
public final class SendFileRequest {
    public final String clientMessageId;
    public final ChatMessage.Type type = ChatMessage.Type.FILE;
    public final List<String> attachmentIds;
    public final String text;
    public final String replyToMessageId;

    public SendFileRequest(String clientMessageId, List<String> attachmentIds,
            String text, String replyToMessageId) {
        this.clientMessageId = ChatValues.id(clientMessageId);
        if (attachmentIds == null || attachmentIds.isEmpty() || attachmentIds.size() > 5) {
            throw new IllegalArgumentException("Invalid attachments");
        }
        ArrayList<String> copy = new ArrayList<>();
        for (String id : attachmentIds) {
            String validated = ChatValues.id(id);
            if (copy.contains(validated)) {
                throw new IllegalArgumentException("Duplicate attachment");
            }
            copy.add(validated);
        }
        this.attachmentIds = Collections.unmodifiableList(copy);
        this.text = ChatValues.text(text, 4000, false);
        this.replyToMessageId = replyToMessageId == null ? null : ChatValues.id(replyToMessageId);
    }
}
