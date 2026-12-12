package com.example.androidmessageapp.ui.conversations;

import androidx.annotation.NonNull;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.example.androidmessageapp.common.Event;
import com.example.androidmessageapp.common.UiState;
import com.example.androidmessageapp.domain.ErrorCode;
import com.example.androidmessageapp.domain.model.Conversation;
import com.example.androidmessageapp.domain.usecase.GetConversations;
import com.example.androidmessageapp.ui.common.BaseViewModel;

import java.util.Collections;
import java.util.List;
import java.util.concurrent.Executor;

/** Owns the conversation list for one account and exposes it as a single immutable state. */
public final class ConversationsViewModel extends BaseViewModel {

    private final GetConversations getConversations;
    private final MutableLiveData<UiState<List<Conversation>>> state =
            new MutableLiveData<>(UiState.idle(Collections.<Conversation>emptyList()));
    private final MutableLiveData<Event<ErrorCode>> errors = new MutableLiveData<>();

    private String userId;
    private boolean loadedOnce;

    public ConversationsViewModel(@NonNull GetConversations getConversations,
            @NonNull Executor main) {
        super(main);
        this.getConversations = getConversations;
    }

    /** Called once from the Activity with the id carried by the launch intent. */
    public void start(@NonNull String userId) {
        this.userId = userId;
        load(userId);
    }

    @NonNull
    public LiveData<UiState<List<Conversation>>> state() {
        return state;
    }

    /** One-shot failure for a Toast; consumed once so a rotation never replays the message. */
    @NonNull
    public LiveData<Event<ErrorCode>> errors() {
        return errors;
    }

    /** Re-reads storage; safe to call from onResume or a retry tap. */
    public void refresh() {
        if (userId != null) load(userId);
    }

    private void load(@NonNull String account) {
        final List<Conversation> previous = rows();
        state.setValue(UiState.loading(previous));
        getConversations.execute(account, result -> post(() -> {
            if (result.isSuccess()) {
                loadedOnce = true;
                List<Conversation> loaded = result.value();
                state.setValue(UiState.success(
                        loaded == null ? Collections.<Conversation>emptyList() : loaded));
                return;
            }
            // A failed refresh keeps the rows already on screen; a failed first load shows none.
            state.setValue(UiState.error(
                    loadedOnce ? previous : Collections.<Conversation>emptyList(),
                    result.error()));
            errors.setValue(Event.of(result.error()));
        }));
    }

    @NonNull
    private List<Conversation> rows() {
        UiState<List<Conversation>> snapshot = state.getValue();
        if (snapshot == null || snapshot.data() == null) return Collections.emptyList();
        return snapshot.data();
    }
}

