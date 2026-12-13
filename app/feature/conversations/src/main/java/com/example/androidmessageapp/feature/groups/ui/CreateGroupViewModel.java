package com.example.androidmessageapp.feature.groups.ui;

import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.SavedStateHandle;
import com.example.androidmessageapp.feature.groups.data.GroupRepository;
import com.example.androidmessageapp.feature.social.core.IdempotentOperation;
import com.example.androidmessageapp.feature.social.data.Json;
import com.example.androidmessageapp.feature.social.model.Conversation;
import com.example.androidmessageapp.feature.social.ui.SocialViewModel;
import org.json.JSONArray;
import java.util.List;

public final class CreateGroupViewModel extends SocialViewModel {
    public final SavedStateHandle draft;
    public final MutableLiveData<Conversation> created = new MutableLiveData<>();
    private final GroupRepository repository;
    private final IdempotentOperation operation = new IdempotentOperation();
    public CreateGroupViewModel(GroupRepository repository, SavedStateHandle draft) {
        this.repository = repository; this.draft = draft;
        if (draft.contains("key")) operation.restore(draft.get("key"), draft.get("payload"));
    }
    public void submit(String name, List<String> members) {
        if (Boolean.TRUE.equals(busy.getValue()) || created.getValue() != null) return;
        try {
            repository.validate(name, members);
            String payload = Json.object("name", name.trim(), "memberIds", new JSONArray(members)).toString();
            String key = operation.begin(payload); draft.set("key", key); draft.set("payload", payload);
            this.<Conversation>write(cb -> repository.create(name, members, key, cb), c -> { operation.completed(); draft.remove("key"); draft.remove("payload"); created.setValue(c); });
        } catch (IllegalStateException e) { error.setValue(new com.example.androidmessageapp.foundation.contracts.ApiError("IDEMPOTENCY_CONFLICT", 409, null)); }
        catch (IllegalArgumentException e) { error.setValue(new com.example.androidmessageapp.foundation.contracts.ApiError("VALIDATION_ERROR", 422, null)); }
    }
    /** Explicit user action after reconciling uncertain results; never called on timeout. */
    public void newDraft() { operation.completed(); draft.remove("key"); draft.remove("payload"); }
    @Override protected void onFailure(com.example.androidmessageapp.foundation.contracts.ApiError failure) {
        if (failure.httpStatus == 422 && "VALIDATION_ERROR".equals(failure.code)) newDraft();
    }
}
