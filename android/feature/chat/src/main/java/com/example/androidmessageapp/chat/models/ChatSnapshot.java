package com.example.androidmessageapp.chat.models;

import com.example.androidmessageapp.chat.data.ChatFailure;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Repository state. The Android ViewModel bridges observation to lifecycle-aware LiveData. */
public final class ChatSnapshot {
    public final boolean active;
    public final List<MessageRow> messages;
    public final String draft;
    public final boolean historyLoaded;
    public final boolean loadingHistory;
    public final String olderCursor;
    public final ChatFailure historyFailure;
    public final String searchQuery;
    public final List<ChatMessage> searchResults;
    public final boolean searchLoaded;
    public final boolean searching;
    public final String searchCursor;
    public final ChatFailure searchFailure;

    public ChatSnapshot(boolean active, List<MessageRow> messages, String draft,
            boolean historyLoaded, boolean loadingHistory, String olderCursor,
            ChatFailure historyFailure, String searchQuery, List<ChatMessage> searchResults,
            boolean searchLoaded, boolean searching, String searchCursor, ChatFailure searchFailure) {
        this.active = active;
        this.messages = Collections.unmodifiableList(new ArrayList<>(messages));
        this.draft = draft;
        this.historyLoaded = historyLoaded;
        this.loadingHistory = loadingHistory;
        this.olderCursor = olderCursor;
        this.historyFailure = historyFailure;
        this.searchQuery = searchQuery;
        this.searchResults = Collections.unmodifiableList(new ArrayList<>(searchResults));
        this.searchLoaded = searchLoaded;
        this.searching = searching;
        this.searchCursor = searchCursor;
        this.searchFailure = searchFailure;
    }

    public static ChatSnapshot inactive() {
        return new ChatSnapshot(false, Collections.emptyList(), "", false, false, null, null,
                "", Collections.emptyList(), false, false, null, null);
    }
}
