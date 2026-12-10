package com.example.member3.identity;

import android.os.Handler;
import android.os.Looper;
import com.example.member3.network.Api;
import com.example.member3.network.ApiFailure;
import com.example.member3.network.SessionStore;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import org.json.JSONException;
import org.json.JSONObject;

public final class IdentityRepository {
    private final Api api;
    private final SessionStore sessions;
    private final ExecutorService storage = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());

    public IdentityRepository(Api api, SessionStore sessions) {
        this.api = api;
        this.sessions = sessions;
    }

    public Api.Task call(String method, String path, JSONObject body, boolean auth, Api.Callback callback) {
        return this.api.request(method, path, body, auth, (data, error) -> {
            if (error == null) {
                try { validate(method, path, data); }
                catch (Exception invalid) { error = new ApiFailure("INVALID_RESPONSE"); }
            }
            callback.complete(error == null ? data : null, error);
        });
    }

    public Api.Task authenticate(String path, JSONObject body, Api.Callback callback) {
        long generation = this.sessions.generation();
        AtomicBoolean cancelled = new AtomicBoolean();
        Api.Task task = this.api.request("POST", path, body, false, (data, error) -> {
            if (cancelled.get() || storage.isShutdown()) return;
            if (error != null) {
                callback.complete(null, error);
                return;
            }
            this.storage.execute(() -> {
                ApiFailure issue = null;
                try {
                    if (cancelled.get()) return;
                    validate("GET", "me", ((JSONObject)data).getJSONObject("user"));
                    if (!this.sessions.replace(generation, (JSONObject)data)) {
                        throw new Exception();
                    }
                }
                catch (Exception e) {
                    issue = new ApiFailure("INVALID_RESPONSE");
                }
                ApiFailure failure = issue;
                this.main.post(() -> {
                    if (!cancelled.get()) {
                        callback.complete(data, failure);
                    }
                });
            });
        });
        return () -> {
            cancelled.set(true);
            task.cancel();
        };
    }

    public void close() {
        this.storage.shutdownNow();
    }

    private static void validate(String method, String path, Object data) throws Exception {
        if (path.equals("auth/password-reset/request")) {
            if (!(data instanceof JSONObject) || !((JSONObject)data).getBoolean("accepted")) throw new IllegalArgumentException();
        } else if ((path.equals("me") && !method.equals("DELETE")) || path.startsWith("users/")) {
            JSONObject user = (JSONObject)data;
            Validation.id(user.getString("id"));
            Validation.text(user.getString("displayName"), 50, true);
            if (!user.has("bio") || !user.has("avatarAttachmentId")) throw new IllegalArgumentException();
        } else if (path.equals("me/privacy")) {
            JSONObject privacy = (JSONObject)data;
            String visibility = privacy.getString("profileVisibility");
            if (!visibility.equals("FRIENDS") && !visibility.equals("EVERYONE")) throw new IllegalArgumentException();
            privacy.getBoolean("activityVisible");
        } else if (path.startsWith("friend-requests") && !method.equals("GET")) {
            JSONObject request = (JSONObject)data;
            Validation.id(request.getString("id"));
            request.getJSONObject("from"); request.getJSONObject("to");
            request.getString("status");
        } else if ((path.startsWith("blocks/") || path.startsWith("friends/") || path.equals("me/password") || path.equals("auth/password-reset/confirm")) && data != null) {
            throw new IllegalArgumentException();
        }
    }

    public static JSONObject body(String ... pairs) {
        JSONObject value = new JSONObject();
        try {
            for (int i = 0; i < pairs.length; i += 2) {
                value.put(pairs[i], (Object)pairs[i + 1]);
            }
        }
        catch (JSONException error) {
            throw new IllegalArgumentException(error);
        }
        return value;
    }
}

