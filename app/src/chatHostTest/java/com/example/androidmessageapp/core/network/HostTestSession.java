package com.example.androidmessageapp.core.network;

import org.json.JSONObject;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.UUID;

/** In-memory credentials for host lifecycle tests; never writes the real session store. */
public final class HostTestSession {
    private HostTestSession() { }
    public static SessionStore create(String user) throws Exception {
        SessionStore store = new SessionStore(new SessionStore.Persistence() {
            @Override public JSONObject read() { return null; }
            @Override public void write(JSONObject value) { }
            @Override public void clear() { }
        });
        String claims = new JSONObject().put("sub", user).put("sid", UUID.randomUUID().toString()).toString();
        store.save(new JSONObject().put("user", new JSONObject().put("id", user))
                .put("accessToken", "test." + Base64.getUrlEncoder().withoutPadding()
                        .encodeToString(claims.getBytes(StandardCharsets.UTF_8)) + ".test")
                .put("refreshToken", "test-only").put("accessExpiresAt", "2099-01-01T00:00:00Z")
                .put("refreshExpiresAt", "2099-01-01T00:00:00Z"));
        return store;
    }
}
