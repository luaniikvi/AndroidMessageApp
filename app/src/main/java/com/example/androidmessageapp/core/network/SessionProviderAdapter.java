package com.example.androidmessageapp.core.network;

import androidx.lifecycle.LiveData;
import com.example.androidmessageapp.core.contracts.*;
import org.json.JSONObject;

/** Application-scoped facade over the same store used by identity and HttpApi. */
public final class SessionProviderAdapter implements SessionProvider {
    private final SessionStore sessions;
    private final HttpApi api;
    private final java.util.concurrent.Executor background;
    private final java.util.function.BooleanSupplier onMainThread;
    private volatile java.util.function.Consumer<RuntimeException> logoutFailure = failure -> { };
    private volatile Runnable onLogoutInitiated = () -> { };

    public SessionProviderAdapter(SessionStore sessions, HttpApi api) {
        this(sessions, api, null, null);
    }

    public SessionProviderAdapter(SessionStore sessions, HttpApi api,
            java.util.concurrent.Executor background,
            java.util.function.BooleanSupplier onMainThread) {
        this.sessions = java.util.Objects.requireNonNull(sessions);
        this.api = java.util.Objects.requireNonNull(api);
        this.background = background;
        this.onMainThread = onMainThread;
    }

    @Override public LiveData<SessionState> observeSession() { return sessions.observeState(); }
    @Override public String getAccessToken() { return sessions.token(); }
    @Override public Subscription refreshOnce(Callback<SessionState> callback) {
        Api.Task task = api.refreshOnce((data, error) -> {
            if (error == null) callback.onSuccess(sessions.snapshot());
            else callback.onError(HttpTransportAdapter.error(error));
        });
        return task::cancel;
    }

    @Override public void logout() { logout(null); }

    /**
     * Single shared logout coordinator: best-effort server work (device unregister hook and
     * session revocation, both using the captured old bearer) runs before the local fence.
     * The fence detaches identity/scopes/pending callbacks synchronously on the caller thread;
     * the durable keystore/prefs wipe runs off the main thread and completion is acknowledged
     * only after it actually finishes. A rejected executor keeps the fence, reports failure
     * and never falls back to wiping the disk on the main thread.
     */
    @Override public void logout(java.util.function.Consumer<RuntimeException> completion) {
        final String expectedSessionId = sessions.sessionId();
        try { onLogoutInitiated.run(); } catch (RuntimeException ignored) { }
        // requestInternal captures the old bearer and actor before the fence below.
        try { api.request("POST", "auth/logout", new JSONObject(), true, (data, error) -> { }); }
        catch (RuntimeException ignored) { }
        final long fence;
        try { fence = sessions.fenceIfCurrent(expectedSessionId); }
        catch (RuntimeException fenceFailure) { report(completion, fenceFailure); return; }
        if (fence < 0) { report(completion, null); return; }
        Runnable clear = () -> sessions.clearDurable(fence, failure -> report(completion, failure));
        if (background == null || (onMainThread != null && !onMainThread.getAsBoolean())) {
            clear.run();
            return;
        }
        try { background.execute(clear); }
        catch (RuntimeException rejected) {
            // The identity is already fenced; surface the failure instead of clearing on main.
            report(completion, new IllegalStateException("Session persistence", rejected));
        }
    }

    private void report(java.util.function.Consumer<RuntimeException> completion, RuntimeException failure) {
        try {
            if (completion != null) completion.accept(failure);
            else if (failure != null) logoutFailure.accept(failure);
        } catch (RuntimeException ignored) { }
    }

    /** Best-effort device unregister hook run before the local fence; must capture the old bearer. */
    public void onLogoutInitiated(Runnable action) {
        onLogoutInitiated = action == null ? () -> { } : action;
    }

    /** Receives the persistence failure after in-memory fencing; null is never reported. */
    public void onLogoutFailure(java.util.function.Consumer<RuntimeException> listener) {
        logoutFailure = listener == null ? failure -> { } : listener;
    }

    public void revoke(String sessionId) { sessions.revoke(sessionId); }
}