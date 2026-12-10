package com.example.androidmessageapp.foundation.contracts;

import androidx.lifecycle.LiveData;
import java.util.Set;

/**
 * Shared visibility port, implemented by the chat/device owners. A snapshot contains
 * all conversations with at least one visible surface, so closing a bubble cannot
 * hide a conversation that is still visible in the main app.
 */
public interface ActiveConversationTracker {
    LiveData<Set<String>> observeVisibleConversation();
    void setVisible(String surfaceId, String conversationIdOrNull);
    void remove(String surfaceId);
}
