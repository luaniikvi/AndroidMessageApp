package com.example.androidmessageapp.feature.polls.ui;

import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.SavedStateHandle;
import com.example.androidmessageapp.feature.social.core.*;
import com.example.androidmessageapp.feature.social.data.Json;
import com.example.androidmessageapp.feature.social.model.*;
import com.example.androidmessageapp.feature.social.ui.SocialViewModel;
import com.example.androidmessageapp.feature.polls.data.PollRepository;
import com.example.androidmessageapp.feature.conversations.data.ConversationRepository;
import com.example.androidmessageapp.foundation.contracts.ApiError;
import org.json.JSONArray;
import java.util.*;

public final class CreatePollViewModel extends SocialViewModel {
    public final SavedStateHandle draft;
    public final MutableLiveData<List<String>> options;
    public final MutableLiveData<Poll> created = new MutableLiveData<>();
    public final MutableLiveData<Boolean> allowed = new MutableLiveData<>(false);
    private final PollRepository repository;
    private final String conversationId;
    private final IdempotentOperation operation = new IdempotentOperation();
    public CreatePollViewModel(String conversationId, String actorId, PollRepository repository, ConversationRepository conversations, com.example.androidmessageapp.feature.social.data.SocialEvents events, SavedStateHandle draft) {
        this.conversationId = conversationId; this.repository = repository; this.draft = draft;
        options = draft.getLiveData("options", new ArrayList<>(Arrays.asList("", "")));
        if (draft.contains("key")) operation.restore(draft.get("key"), draft.get("payload"));
        observe("membership", events.changes(), event -> {
            if (event == null || !"membership.changed".equals(event.optString("type"))) return;
            org.json.JSONObject data = event.optJSONObject("data");
            if (data != null && conversationId.equals(data.optString("conversationId")) && actorId.equals(data.optString("userId")) && "REMOVED".equals(data.optString("action"))) {
                cancel("access"); cancel("write"); ApiError lost = new ApiError("ACCESS_DENIED", 403, null); onFailure(lost); error.setValue(lost);
            }
        });
        this.<Conversation>read("access", cb -> conversations.get(conversationId, cb), c -> allowed.setValue("GROUP".equals(c.type)));
    }
    public void add() { List<String> next = new ArrayList<>(options.getValue()); if (next.size() < 10) { next.add(""); draft.set("options", new ArrayList<>(next)); } }
    public void remove(int index) { List<String> next = new ArrayList<>(options.getValue()); if (next.size() > 2) { next.remove(index); draft.set("options", new ArrayList<>(next)); } }
    public void edit(int index, String text) { List<String> next = new ArrayList<>(options.getValue()); if (index < 0 || index >= next.size()) return; next.set(index, text); draft.set("options", new ArrayList<>(next)); }
    public void submit(String question) {
        if (!Boolean.TRUE.equals(allowed.getValue()) || Boolean.TRUE.equals(busy.getValue()) || created.getValue() != null) return;
        try {
            List<String> values = new ArrayList<>(); for (String value : options.getValue()) values.add(value.trim());
            InputRules.poll(question, values);
            String payload = Json.object("question", question.trim(), "options", new JSONArray(values)).toString();
            String key = operation.begin(payload); draft.set("key", key); draft.set("payload", payload);
            this.<Poll>write(cb -> repository.create(conversationId, question, values, key, cb), value -> { operation.completed(); draft.remove("key"); created.setValue(value); });
        } catch (IllegalArgumentException e) { error.setValue(new ApiError("VALIDATION_ERROR", 422, null)); }
        catch (IllegalStateException e) { error.setValue(new ApiError("IDEMPOTENCY_CONFLICT", 409, null)); }
    }
    @Override protected void onFailure(ApiError e) {
        if (e.httpStatus == 422 && "VALIDATION_ERROR".equals(e.code)) { operation.completed(); draft.remove("key"); draft.remove("payload"); }
        if (e.accessLost()) { allowed.setValue(false); operation.completed(); draft.remove("key"); draft.remove("payload"); draft.remove("question"); draft.set("options", new ArrayList<>(Arrays.asList("", ""))); }
    }
}
