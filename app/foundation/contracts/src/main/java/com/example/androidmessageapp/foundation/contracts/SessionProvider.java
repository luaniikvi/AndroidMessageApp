package com.example.androidmessageapp.foundation.contracts;

import androidx.lifecycle.LiveData;

/** N3 implements auth/refresh. Social never stores or refreshes tokens itself. */
public interface SessionProvider {
    LiveData<SessionState> observeSession();
    String getAccessToken();
    Subscription refreshOnce(Callback<SessionState> callback);
    void logout();

    /**
     * Coordinated logout. Implementations should detach the identity before returning and
     * acknowledge completion only once the local credential wipe has finished (or failed).
     * The default keeps lightweight providers that only implement {@link #logout()} working.
     */
    default void logout(java.util.function.Consumer<RuntimeException> completion) {
        logout();
        if (completion != null) completion.accept(null);
    }

    final class SessionState {
        public final String userId;
        public final String sessionId;
        public final boolean authenticated;
        public SessionState(String userId, String sessionId, boolean authenticated) {
            this.userId = userId; this.sessionId = sessionId; this.authenticated = authenticated;
        }
    }
}
