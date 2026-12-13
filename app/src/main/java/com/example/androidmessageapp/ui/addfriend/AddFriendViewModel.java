package com.example.androidmessageapp.ui.addfriend;

import androidx.annotation.NonNull;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.example.androidmessageapp.common.Event;
import com.example.androidmessageapp.common.UiState;
import com.example.androidmessageapp.domain.ErrorCode;
import com.example.androidmessageapp.domain.model.User;
import com.example.androidmessageapp.domain.usecase.AddFriend;
import com.example.androidmessageapp.ui.common.BaseViewModel;

import java.util.concurrent.Executor;

/**
 * Add-friend screen state. The guards (empty email, unknown user, self-add, already a friend) are
 * rules in {@link AddFriend}; this class only tracks the in-flight command and its outcome.
 */
public final class AddFriendViewModel extends BaseViewModel {

    private final AddFriend addFriend;
    private final MutableLiveData<UiState<User>> state = new MutableLiveData<>(UiState.idle(null));
    private final MutableLiveData<Event<ErrorCode>> errors = new MutableLiveData<>();
    private final MutableLiveData<Event<User>> added = new MutableLiveData<>();

    private boolean submitting;

    public AddFriendViewModel(@NonNull AddFriend addFriend, @NonNull Executor main) {
        super(main);
        this.addFriend = addFriend;
    }

    @NonNull
    public LiveData<UiState<User>> state() {
        return state;
    }

    @NonNull
    public LiveData<Event<ErrorCode>> errors() {
        return errors;
    }

    /** Fires once when the friendship is created; the Activity navigates back from here. */
    @NonNull
    public LiveData<Event<User>> added() {
        return added;
    }

    public void submit(@NonNull String currentUserId, @NonNull String email) {
        if (submitting) return;
        submitting = true;
        state.setValue(UiState.loading(null));
        addFriend.execute(currentUserId, email, result -> post(() -> {
            submitting = false;
            if (result.isSuccess()) {
                state.setValue(UiState.success(result.value()));
                added.setValue(Event.of(result.value()));
                return;
            }
            state.setValue(UiState.error(null, result.error()));
            errors.setValue(Event.of(result.error()));
        }));
    }
}
