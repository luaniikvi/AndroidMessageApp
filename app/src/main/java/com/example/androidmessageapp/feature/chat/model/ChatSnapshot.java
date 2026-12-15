package com.example.androidmessageapp.feature.chat.model;

import com.example.androidmessageapp.feature.chat.data.ChatFailure;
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
    public final List<ChatMessage> pins;
    public final boolean pinsLoaded;
    public final boolean loadingPins;
    public final String pinsCursor;
    public final ChatFailure pinsFailure;

    public ChatSnapshot(boolean active, List<MessageRow> messages, String draft,
            boolean historyLoaded, boolean loadingHistory, String olderCursor,
            ChatFailure historyFailure, String searchQuery, List<ChatMessage> searchResults,
            boolean searchLoaded, boolean searching, String searchCursor, ChatFailure searchFailure) {
        this(active, messages, draft, historyLoaded, loadingHistory, olderCursor, historyFailure,
                searchQuery, searchResults, searchLoaded, searching, searchCursor, searchFailure,
                Collections.emptyList(), false, false, null, null);
    }

    public ChatSnapshot(boolean active, List<MessageRow> messages, String draft,
            boolean historyLoaded, boolean loadingHistory, String olderCursor,
            ChatFailure historyFailure, String searchQuery, List<ChatMessage> searchResults,
            boolean searchLoaded, boolean searching, String searchCursor, ChatFailure searchFailure,
            List<ChatMessage> pins, boolean pinsLoaded, boolean loadingPins, String pinsCursor,
            ChatFailure pinsFailure) {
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
        this.pins = Collections.unmodifiableList(new ArrayList<>(pins));
        this.pinsLoaded = pinsLoaded;
        this.loadingPins = loadingPins;
        this.pinsCursor = pinsCursor;
        this.pinsFailure = pinsFailure;
    }

    public static ChatSnapshot inactive() {
        return new ChatSnapshot(false, Collections.emptyList(), "", false, false, null, null,
                "", Collections.emptyList(), false, false, null, null);
    }
}
