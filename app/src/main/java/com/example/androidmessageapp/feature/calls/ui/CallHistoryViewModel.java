package com.example.androidmessageapp.feature.calls.ui;

import androidx.lifecycle.MutableLiveData;
import com.example.androidmessageapp.feature.calls.data.CallHistoryCache;
import com.example.androidmessageapp.feature.calls.data.CallRepository;
import com.example.androidmessageapp.feature.calls.model.Call;
import com.example.androidmessageapp.feature.calls.model.CallPeer;
import com.example.androidmessageapp.data.social.SocialEvents;
import com.example.androidmessageapp.data.social.ConversationLookup;
import com.example.androidmessageapp.data.social.model.Conversation;
import com.example.androidmessageapp.data.social.model.Page;
import com.example.androidmessageapp.core.ui.SocialViewModel;
import com.example.androidmessageapp.core.contracts.ApiError;
import java.util.*;

public final class CallHistoryViewModel extends SocialViewModel {
    public final MutableLiveData<List<Call>> items = new MutableLiveData<>(Collections.emptyList());
    public final MutableLiveData<Map<String, CallPeer>> destinations = new MutableLiveData<>(Collections.emptyMap());
    public final MutableLiveData<Boolean> offline = new MutableLiveData<>(false);
    private final CallRepository repository;
    private final CallHistoryCache cache;
    private final String conversationId;
    private final ConversationLookup conversations;
    private final Set<String> pendingNames = new HashSet<>();
    private final Set<String> verifiedNames = new HashSet<>();
    private String cursor;
    private boolean restoring, hasSnapshot;

    public CallHistoryViewModel(String conversationId, CallRepository repository, ConversationLookup conversations,
                                SocialEvents events, CallHistoryCache cache) {
        this.conversationId = conversationId;
        this.repository = repository;
        this.conversations = conversations;
        this.cache = cache;
        restoring = true;
        observe("events", events.changes(), e -> {
            if (e != null && "call.updated".equals(e.optString("type"))) reloadHistory();
        });
        reconnect(events, this::refresh);
        if (cache == null) {
            restored(null);
        } else {
            loading.setValue(true);
            this.<CallHistoryCache.Snapshot>read("cache", cb -> cache.load(conversationId, cb), this::restored);
        }
    }

    private void restored(CallHistoryCache.Snapshot snapshot) {
        if (snapshot != null) {
            hasSnapshot = true;
            destinations.setValue(snapshot.peers);
            items.setValue(snapshot.calls);
        }
        restoring = false;
        refresh();
    }

    public void refresh() {
        verifiedNames.clear();
        reloadHistory();
    }

    private void reloadHistory() {
        if (restoring) return;
        cursor = null;
        load();
    }

    public void more() {
        if (cursor != null && !Boolean.TRUE.equals(loading.getValue())) load();
    }

    private void load() {
        loading.setValue(true);
        error.setValue(null);
        String requested = cursor;
        this.<Page<Call>>readOptional("history", cb -> repository.history(conversationId, requested, cb), page -> {
            LinkedHashMap<String, Call> next = new LinkedHashMap<>();
            if (requested != null) for (Call c : items.getValue()) next.put(c.id, c);
            Set<String> names = new LinkedHashSet<>();
            for (Call c : page.items) {
                Call old = next.get(c.id);
                if (old == null || c.version >= old.version) next.put(c.id, c);
                names.add(c.conversationId);
            }
            hasSnapshot = true;
            offline.setValue(false);
            cursor = Objects.equals(requested, page.nextCursor) ? null : page.nextCursor;
            List<Call> rows = new ArrayList<>(next.values());
            items.setValue(rows);
            if (cache != null) cache.save(conversationId, rows, cursor != null);
            for (String id : names) name(id);
            loading.setValue(false);
        }, this::failed);
    }

    private void failed(ApiError failure) {
        if (failure.accessLost() || failure.httpStatus == 403) {
            for (String id : pendingNames) cancel("name:" + id);
            pendingNames.clear();
            verifiedNames.clear();
            cursor = null;
            hasSnapshot = false;
            destinations.setValue(Collections.emptyMap());
            items.setValue(Collections.emptyList());
            if (cache != null) cache.invalidate(conversationId);
        }
        boolean disconnected = failure.httpStatus == 0 && ("OFFLINE".equals(failure.code)
                || "TIMEOUT".equals(failure.code) || "NETWORK_ERROR".equals(failure.code)
                || "TRANSPORT_ERROR".equals(failure.code));
        offline.setValue(disconnected && hasSnapshot);
        if (!disconnected || !hasSnapshot) error.setValue(failure);
        loading.setValue(false);
    }

    private void name(String id) {
        // A call can emit several updates. Resolve each peer once per refresh.
        if (verifiedNames.contains(id) || !pendingNames.add(id)) return;
        this.<Conversation>readOptional("name:" + id, cb -> conversations.get(id, cb), value -> {
            pendingNames.remove(id);
            verifiedNames.add(id);
            updatePeer(id, new CallPeer(value));
        }, failure -> {
            pendingNames.remove(id);
            // History access is independent of conversation access.
            if (failure.accessLost() || failure.httpStatus == 403) updatePeer(id, null);
        });
    }

    private void updatePeer(String id, CallPeer peer) {
        CallPeer old = destinations.getValue().get(id);
        if (peer != null && old != null && old.title.equals(peer.title)
                && Objects.equals(old.avatarAttachmentId, peer.avatarAttachmentId)) return;
        Map<String, CallPeer> next = new LinkedHashMap<>(destinations.getValue());
        if (peer == null) next.remove(id);
        else next.put(id, peer);
        destinations.setValue(next);
        if (cache != null) cache.peer(id, peer);
    }
}
