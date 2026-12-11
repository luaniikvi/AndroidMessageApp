package com.example.member3.network;

import androidx.lifecycle.LiveData;
import com.example.androidmessageapp.foundation.contracts.*;
import org.json.JSONObject;

/** Application-scoped facade over the same store used by identity and HttpApi. */
public final class SessionProviderAdapter implements SessionProvider {
    private final SessionStore sessions;
    private final HttpApi api;
    public SessionProviderAdapter(SessionStore sessions, HttpApi api) {
        this.sessions = java.util.Objects.requireNonNull(sessions);
        this.api = java.util.Objects.requireNonNull(api);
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
    @Override public void logout() {
        // Capture the old credential for best-effort server revocation before closing local scopes.
        // Offline logout still clears local credentials immediately.
        try { api.request("POST", "auth/logout", new JSONObject(), true, (data, error) -> { }); }
        finally { sessions.clear(); }
    }
    public void revoke(String sessionId) { sessions.revoke(sessionId); }
}
