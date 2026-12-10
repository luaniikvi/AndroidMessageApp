package com.example.androidmessageapp.chat.view;

import android.os.Handler;
import android.os.Looper;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;
import com.example.androidmessageapp.chat.data.ChatRepository;
import com.example.androidmessageapp.chat.data.ChatActions;
import com.example.androidmessageapp.chat.data.ChatFeatureApi;
import com.example.androidmessageapp.chat.data.Subscription;
import com.example.androidmessageapp.chat.models.ChatSnapshot;
import java.util.List;
import java.util.function.Consumer;

/** One instance per conversation/session, shared by surfaces via their host's ViewModelStore.
 * Holds no View, Activity, navigation callback or LifecycleOwner. */
public final class ChatViewModel extends ViewModel {
    private final ChatRepository.Conversation conversation;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final MutableLiveData<ChatSnapshot> state = new MutableLiveData<>();
    private Subscription observation = Subscription.NONE;
    private boolean cleared;

    public ChatViewModel(ChatRepository.Conversation conversation) {
        this.conversation = java.util.Objects.requireNonNull(conversation);
        state.setValue(conversation.snapshot());
        if (conversation.snapshot().active) {
            observation = conversation.observe(ignored -> {
                // Resolve again at delivery: a queued callback must not expose pre-logout state.
                main.post(() -> {
                    if (!cleared) state.setValue(conversation.snapshot());
                });
            });
        }
    }

    public LiveData<ChatSnapshot> state() { return state; }
    public ChatSnapshot snapshot() { return conversation.snapshot(); }
    public com.example.androidmessageapp.chat.data.SessionScope conversationScope() {
        return conversation.sessionScope();
    }
    public void draft(String text) {
        if (snapshot().active) conversation.saveDraft(text);
    }
    public void send(String text, String replyTo) {
        if (snapshot().active) conversation.sendText(text, replyTo);
    }
    public void refresh() {
        if (snapshot().active) conversation.refreshLatest();
    }
    public void older() {
        if (snapshot().active) conversation.loadOlder();
    }
    public void search(String query) {
        if (snapshot().active) conversation.search(query);
    }
    public void moreSearch() {
        if (snapshot().active) conversation.loadMoreSearch();
    }
    public void retry(String clientMessageId) {
        if (snapshot().active) conversation.retry(clientMessageId);
    }
    public void perform(ChatActions.Api api, ChatActions.Command command,
            Consumer<com.example.androidmessageapp.chat.data.ChatFailure> failure) {
        if (snapshot().active) conversation.perform(api, command, failure);
    }
    public void sendFile(ChatFeatureApi api, List<String> attachmentIds, String caption,
            String replyToMessageId) {
        if (snapshot().active) conversation.sendFile(api, attachmentIds, caption, replyToMessageId);
    }

    @Override protected void onCleared() {
        cleared = true;
        observation.close();
        main.removeCallbacksAndMessages(null);
    }
}
