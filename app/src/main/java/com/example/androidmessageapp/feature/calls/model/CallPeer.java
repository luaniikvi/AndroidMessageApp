package com.example.androidmessageapp.feature.calls.model;

import com.example.androidmessageapp.data.social.model.Conversation;

/** Only the display fields needed by call history. Never store chat previews here. */
public final class CallPeer {
    public final String title, avatarAttachmentId;

    public CallPeer(Conversation conversation) {
        this(conversation.title, conversation.avatarAttachmentId);
    }

    public CallPeer(String title, String avatarAttachmentId) {
        this.title = title;
        this.avatarAttachmentId = avatarAttachmentId;
    }
}
