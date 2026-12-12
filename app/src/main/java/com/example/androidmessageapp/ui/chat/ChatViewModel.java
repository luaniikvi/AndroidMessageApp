package com.example.androidmessageapp.ui.chat;

import androidx.annotation.NonNull;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.example.androidmessageapp.common.Event;
import com.example.androidmessageapp.common.UiState;
import com.example.androidmessageapp.domain.ErrorCode;
import com.example.androidmessageapp.domain.model.Message;
import com.example.androidmessageapp.domain.usecase.GetMessages;
import com.example.androidmessageapp.domain.usecase.SendMessage;
import com.example.androidmessageapp.ui.common.BaseViewModel;

import java.util.Collections;
import java.util.List;
import java.util.concurrent.Executor;

/**
 * Chat screen state: the message list plus one-shot send/load failures. Validation and persistence
 * belong to the use cases; this class only sequences them and drops stale results after a restart.
 */
public final class ChatViewModel extends BaseViewModel {

    private final GetMessages getMessages;
    private final SendMessage sendMessage;
    private final MutableLiveData<UiState<List<Message>>> state =
            new MutableLiveData<>(UiState.idle(Collections.<Message>emptyList()));
    private final MutableLiveData<Event<ErrorCode>> errors = new MutableLiveData<>();
    private final MutableLiveData<Event<Integer>> sent = new MutableLiveData<>();

    private String userId;
    private String conversationId;
    private int generation;
    private boolean sending;

    public ChatViewModel(@NonNull GetMessages getMessages, @NonNull SendMessage sendMessage,
            @NonNull Executor main) {
        super(main);
        this.getMessages = getMessages;
        this.sendMessage = sendMessage;
    }

    public void start(@NonNull String userId, @NonNull String conversationId) {
        if (conversationId.equals(this.conversationId) && userId.equals(this.userId)) {
            load();
            return;
        }
        this.userId = userId;
        this.conversationId = conversationId;
        generation++;
        state.setValue(UiState.idle(Collections.<Message>emptyList()));
        load();
    }

    @NonNull
    public LiveData<UiState<List<Message>>> state() {
        return state;
    }

    /** One-shot failure for a Toast; consumed once so rotation never replays it. */
    @NonNull
    public LiveData<Event<ErrorCode>> errors() {
        return errors;
    }

    /**
     * One-shot success signal. The composer clears its text only when the send actually committed,
     * so a rejected message never destroys what the user typed.
     */
    @NonNull
    public LiveData<Event<Integer>> sent() {
        return sent;
    }

    public void refresh() {
        if (conversationId != null) load();
    }

    /**
     * Sends the typed text. Empty or oversized input is rejected by {@link SendMessage}, so the View
     * can hand over raw text without duplicating the rule.
     */
    public void send(@NonNull String text) {
        if (userId == null || conversationId == null || sending) return;
        final int epoch = generation;
        sending = true;
        sendMessage.execute(userId, conversationId, text, result -> post(() -> {
            if (epoch != generation) {
                sending = false;
                return;
            }
            sending = false;
            if (result.isSuccess()) {
                sent.setValue(Event.of(0));
                load();
                return;
            }
            state.setValue(UiState.error(rows(), result.error()));
            errors.setValue(Event.of(result.error()));
        }));
    }

    private void load() {
        if (conversationId == null) return;
        final int epoch = generation;
        final List<Message> previous = rows();
        state.setValue(UiState.loading(previous));
        getMessages.execute(conversationId, result -> post(() -> {
            if (epoch != generation) return;
            if (result.isSuccess()) {
                List<Message> loaded = result.value();
                state.setValue(UiState.success(
                        loaded == null ? Collections.<Message>emptyList() : loaded));
                return;
            }
            state.setValue(UiState.error(previous, result.error()));
            errors.setValue(Event.of(result.error()));
        }));
    }

    @NonNull
    private List<Message> rows() {
        UiState<List<Message>> snapshot = state.getValue();
        if (snapshot == null || snapshot.data() == null) return Collections.emptyList();
        return snapshot.data();
    }
}

