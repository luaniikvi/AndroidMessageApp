package com.example.androidmessageapp.feature.conversations.polls.ui;

import androidx.lifecycle.MutableLiveData;
import com.example.androidmessageapp.core.contracts.*;
import com.example.androidmessageapp.feature.conversations.data.ConversationRepository;
import com.example.androidmessageapp.data.social.SocialEvents;
import com.example.androidmessageapp.data.social.model.*;
import com.example.androidmessageapp.core.ui.SocialViewModel;
import com.example.androidmessageapp.feature.conversations.polls.data.PollRepository;

public final class PollViewModel extends SocialViewModel {
    public final MutableLiveData<Poll> poll = new MutableLiveData<>();
    public final MutableLiveData<String> role = new MutableLiveData<>();
    public final MutableLiveData<Boolean> accessLost = new MutableLiveData<>(false);
    private final PollRepository repository;
    private final ConversationRepository conversations;
    private final SocialEvents events;
    private final String id, actorId;
    private final android.os.Handler handler = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable reconcile = this::refresh;
    private int reconcileAttempts;
    private String watched;
    private long requiredVersion;
    public PollViewModel(String id, String actorId, PollRepository repository, ConversationRepository conversations, SocialEvents events) {
        this.id = id; this.actorId = actorId; this.repository = repository; this.conversations = conversations; this.events = events;
        observe("roomFailure", events.roomFailures, failure -> {
            if (failure != null && failure.conversationId.equals(watched)) { onFailure(failure.error); error.setValue(failure.error); }
        });
        observe("events", events.changes(), e -> {
            if (e == null || e.optJSONObject("data") == null) return;
            org.json.JSONObject d = e.optJSONObject("data");
            if ("poll.updated".equals(e.optString("type")) && id.equals(d.optString("pollId"))) {
                if (d.optLong("version") > requiredVersion) { requiredVersion = d.optLong("version"); reconcileAttempts = 0; } refresh();
            } else if ("membership.changed".equals(e.optString("type")) && watched != null && watched.equals(d.optString("conversationId"))) {
                if (actorId.equals(d.optString("userId")) && "REMOVED".equals(d.optString("action"))) { onFailure(new ApiError("ACCESS_DENIED", 403, null)); }
                else refresh();
            }
        });
        reconnect(events, this::refresh); refresh();
    }
    public void refresh() {
        if (Boolean.TRUE.equals(accessLost.getValue())) return;
        loading.setValue(true); error.setValue(null);
        this.<Poll>read("poll", cb -> repository.get(id, cb), value -> {
            accept(value); loading.setValue(false);
            if (watched == null) { watched = value.conversationId; keep("room", events.watch(watched)); }
            if (Boolean.TRUE.equals(accessLost.getValue())) return;
            this.<Conversation>read("role", cb -> conversations.get(value.conversationId, cb), c -> role.setValue(c.myRole));
        });
    }
    private void accept(Poll value) {
        Poll old = poll.getValue();
        if (value.version < requiredVersion) { reconcile(); return; }
        reconcileAttempts = 0; handler.removeCallbacks(reconcile);
        if (value.supersedes(old, requiredVersion)) poll.setValue(value);
    }
    public void vote(String optionId) {
        Poll p = poll.getValue();
        if (p != null && !p.closed && !Boolean.TRUE.equals(accessLost.getValue()))
            for (Poll.Option option : p.options) if (option.id.equals(optionId)) { this.<Poll>write(cb -> repository.vote(id, optionId, cb), this::accept); return; }
    }
    public void close() {
        Poll p = poll.getValue();
        if (p != null && !p.closed && !Boolean.TRUE.equals(accessLost.getValue()) && Roles.closePoll(role.getValue(), actorId, p.creatorId))
            this.<Poll>write(cb -> repository.close(id, cb), this::accept);
    }
    private void reconcile() {
        handler.removeCallbacks(reconcile);
        if (++reconcileAttempts <= 3) handler.postDelayed(reconcile, 250);
        else error.setValue(new ApiError("STATE_CONFLICT", 409, null));
    }
    @Override protected void onFailure(ApiError e) {
        if (e.accessLost()) {
            cancel("poll"); cancel("role"); cancel("write"); cancel("room"); handler.removeCallbacks(reconcile);
            poll.setValue(null); role.setValue(null); loading.setValue(false); busy.setValue(false); accessLost.setValue(true);
        } else if ("POLL_CLOSED".equals(e.code) || "STATE_CONFLICT".equals(e.code)) reconcile();
    }
    @Override protected void onCleared() { handler.removeCallbacksAndMessages(null); super.onCleared(); }
}
