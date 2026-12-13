package com.example.androidmessageapp.feature.social.ui;

import androidx.lifecycle.*;
import com.example.androidmessageapp.foundation.contracts.*;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

public abstract class SocialViewModel extends ViewModel {
    public final MutableLiveData<Boolean> loading = new MutableLiveData<>(false);
    public final MutableLiveData<Boolean> busy = new MutableLiveData<>(false);
    public final MutableLiveData<ApiError> error = new MutableLiveData<>();
    private final Map<String, Subscription> slots = new HashMap<>();
    private boolean cleared;
    private final android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());
    public interface Task<T> { Subscription start(Callback<T> callback); }
    protected <T> void read(String slot, Task<T> task, Consumer<T> success) { run(slot, false, task, success); }
    protected <T> void readOptional(String slot, Task<T> task, Consumer<T> success, Consumer<ApiError> failureAction) { run(slot, false, task, success, failureAction); }
    protected <T> void write(Task<T> task, Consumer<T> success) {
        if (Boolean.TRUE.equals(busy.getValue())) return;
        busy.setValue(true); error.setValue(null); run("write", true, task, success);
    }
    private <T> void run(String key, boolean write, Task<T> task, Consumer<T> success) {
        run(key, write, task, success, failure -> { loading.setValue(false); onFailure(failure); error.setValue(failure); });
    }
    private <T> void run(String key, boolean write, Task<T> task, Consumer<T> success, Consumer<ApiError> failureAction) {
        if (cleared) return;
        cancel(key);
        Guard guard = new Guard(); slots.put(key, guard);
        try {
            Subscription request = task.start(new Callback<T>() {
                @Override public void onSuccess(T value) {
                    onMain(() -> {
                        if (cleared || !guard.complete()) return;
                        slots.remove(key); if (write) busy.setValue(false); success.accept(value);
                    });
                }
                @Override public void onError(ApiError failure) {
                    onMain(() -> {
                        if (cleared || !guard.complete()) return;
                        slots.remove(key); if (write) busy.setValue(false);
                        failureAction.accept(failure);
                    });
                }
            });
            guard.request = request; if (guard.cancelled) request.close();
        } catch (IllegalArgumentException | IllegalStateException e) {
            guard.close();
            slots.remove(key); loading.setValue(false); if (write) busy.setValue(false);
            error.setValue(new ApiError("VALIDATION_ERROR", 422, null));
        }
    }
    protected void onFailure(ApiError failure) { }
    private void onMain(Runnable runnable) { if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) runnable.run(); else main.post(runnable); }
    protected void keep(String key, Subscription subscription) { cancel(key); slots.put(key, subscription); }
    protected <T> void observe(String key, LiveData<T> source, Consumer<T> listener) {
        Observer<T> observer = listener::accept; source.observeForever(observer);
        keep(key, () -> source.removeObserver(observer));
    }
    protected void reconnect(com.example.androidmessageapp.feature.social.data.SocialEvents events, Runnable refresh) {
        Long initial = events.reconnects.getValue();
        observe("reconnect", events.reconnects, value -> { if (value != null && !value.equals(initial)) refresh.run(); });
    }
    protected void cancel(String key) { Subscription old = slots.remove(key); if (old != null) old.close(); }
    @Override protected void onCleared() {
        cleared = true; main.removeCallbacksAndMessages(null); for (Subscription subscription : slots.values()) subscription.close(); slots.clear();
    }
    private static final class Guard implements Subscription {
        Subscription request = Subscription.NONE; boolean cancelled, completed;
        boolean complete() { if (cancelled || completed) return false; completed = true; return true; }
        public void close() { cancelled = true; request.close(); }
    }
}
