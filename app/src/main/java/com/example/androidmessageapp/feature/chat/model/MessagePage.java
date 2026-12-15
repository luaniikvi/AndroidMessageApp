package com.example.androidmessageapp.feature.chat.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/** Decoded Page<Message>; cursor is opaque, including punctuation and whitespace. */
public final class MessagePage {
    public final List<ChatMessage> items;
    public final String nextCursor;

    public MessagePage(List<ChatMessage> items, String nextCursor) {
        ArrayList<ChatMessage> copy = new ArrayList<>(Objects.requireNonNull(items));
        for (ChatMessage message : copy) {
            Objects.requireNonNull(message);
        }
        this.items = Collections.unmodifiableList(copy);
        this.nextCursor = nextCursor;
    }
}
