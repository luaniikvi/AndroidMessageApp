package com.example.androidmessageapp.feature.calls.ui;

import androidx.lifecycle.MutableLiveData;
import com.example.androidmessageapp.feature.calls.data.CallRepository;
import com.example.androidmessageapp.feature.calls.model.Call;
import com.example.androidmessageapp.feature.social.data.SocialEvents;
import com.example.androidmessageapp.feature.social.data.ConversationLookup;
import com.example.androidmessageapp.feature.social.model.Page;
import com.example.androidmessageapp.feature.social.ui.SocialViewModel;
import com.example.androidmessageapp.foundation.contracts.ApiError;
import java.util.*;

public final class CallHistoryViewModel extends SocialViewModel {
    public final MutableLiveData<List<Call>> items = new MutableLiveData<>(Collections.emptyList());
    public final MutableLiveData<Map<String, com.example.androidmessageapp.feature.social.model.Conversation>> destinations = new MutableLiveData<>(Collections.emptyMap());
    private final CallRepository repository;
    private final String conversationId;
    private String cursor;
    private boolean more;
    private final ConversationLookup conversations;
    public CallHistoryViewModel(String conversationId, CallRepository repository, ConversationLookup conversations, SocialEvents events) {
        this.conversationId = conversationId; this.repository = repository;
        this.conversations = conversations;
        observe("events", events.changes(), e -> { if (e != null && "call.updated".equals(e.optString("type"))) refresh(); });
        reconnect(events, this::refresh); refresh();
    }
    public void refresh() { cursor = null; more = true; load(true); }
    public void more() { if (more && !Boolean.TRUE.equals(loading.getValue())) load(false); }
    private void load(boolean replace) {
        loading.setValue(true); error.setValue(null); String requested = cursor;
        this.<Page<Call>>read("history", cb -> repository.history(conversationId, requested, cb), page -> {
            LinkedHashMap<String, Call> next = new LinkedHashMap<>();
            if (!replace) for (Call c : items.getValue()) next.put(c.id, c);
            for (Call c : page.items) { Call old = next.get(c.id); if (old == null || c.version >= old.version) next.put(c.id, c); }
            items.setValue(new ArrayList<>(next.values())); cursor = page.nextCursor;
            for (Call call : page.items) name(call.conversationId);
            more = cursor != null && !cursor.equals(requested); loading.setValue(false);
        });
    }
    private void name(String id) {
        if (destinations.getValue().containsKey(id)) return;
        Map<String, com.example.androidmessageapp.feature.social.model.Conversation> placeholder = new LinkedHashMap<>(destinations.getValue()); placeholder.put(id, null); destinations.setValue(placeholder);
        this.<com.example.androidmessageapp.feature.social.model.Conversation>readOptional("name:" + id, cb -> conversations.get(id, cb), value -> {
                Map<String, com.example.androidmessageapp.feature.social.model.Conversation> next = new LinkedHashMap<>(destinations.getValue()); next.put(id, value);
                if (next.size() > 200) next.remove(next.keySet().iterator().next()); destinations.setValue(next);
        }, failure -> { /* History access is independent of conversation access. */ });
    }
    @Override protected void onFailure(ApiError failure) { if (failure.accessLost()) items.setValue(Collections.emptyList()); }
}
