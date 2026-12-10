package com.example.androidmessageapp.foundation.contracts;

import androidx.lifecycle.LiveData;

/** N3 implements auth/refresh. N4 never stores or refreshes tokens itself. */
public interface SessionProvider {
    LiveData<SessionState> observeSession();
    String getAccessToken();
    Subscription refreshOnce(Callback<SessionState> callback);
    void logout();

    final class SessionState {
        public final String userId;
        public final String sessionId;
        public final boolean authenticated;
        public SessionState(String userId, String sessionId, boolean authenticated) {
            this.userId = userId; this.sessionId = sessionId; this.authenticated = authenticated;
        }
    }
}
