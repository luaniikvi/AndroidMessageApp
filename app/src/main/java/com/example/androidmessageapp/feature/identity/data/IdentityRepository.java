package com.example.androidmessageapp.feature.identity.data;

import com.example.androidmessageapp.feature.identity.model.Validation;
import android.os.Handler;
import android.os.Looper;
import com.example.androidmessageapp.core.network.Api;
import com.example.androidmessageapp.core.network.ApiFailure;
import com.example.androidmessageapp.core.network.SessionStore;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import org.json.JSONException;
import org.json.JSONObject;

public final class IdentityRepository {
    private final Api api;
    private final SessionStore sessions;
    private final ExecutorService storage;
    private final Executor main;
    private final AtomicBoolean closed = new AtomicBoolean();

    public IdentityRepository(Api api, SessionStore sessions) {
        this(api, sessions, Executors.newSingleThreadExecutor(),
                command -> new Handler(Looper.getMainLooper()).post(command));
    }

    IdentityRepository(Api api, SessionStore sessions, ExecutorService storage, Executor main) {
        this.api = api;
        this.sessions = sessions;
        this.storage = storage;
        this.main = main;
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
        final long generation;
        final long startingIdentity;
        synchronized (sessions) {
            generation = sessions.generation();
            startingIdentity = sessions.identityEpoch();
        }
        AtomicBoolean cancelled = new AtomicBoolean();
        Api.Task task = this.api.request("POST", path, body, false, (data, error) -> {
            if (cancelled.get() || closed.get()) return;
            if (error != null) {
                deliver(null, error, startingIdentity, cancelled, callback);
                return;
            }
            try { this.storage.execute(() -> {
                ApiFailure issue = null;
                long identity = startingIdentity;
                try {
                    if (cancelled.get() || closed.get()) return;
                    validate("GET", "me", ((JSONObject)data).getJSONObject("user"));
                    synchronized (sessions) {
                        if (!sessions.replace(generation, (JSONObject)data)) {
                            throw new ApiFailure("SESSION_REVOKED");
                        }
                        identity = sessions.identityEpoch();
                    }
                }
                catch (Exception e) {
                    issue = e instanceof ApiFailure ? (ApiFailure)e : new ApiFailure("INVALID_RESPONSE");
                }
                deliver(data, issue, identity, cancelled, callback);
            }); } catch (RejectedExecutionException rejected) {
                if (!closed.get()) throw rejected;
            }
        });
        return () -> {
            cancelled.set(true);
            task.cancel();
        };
    }

    public void close() {
        closed.set(true);
        this.storage.shutdownNow();
    }

    private void deliver(Object data, ApiFailure error, long identity, AtomicBoolean cancelled, Api.Callback callback) {
        main.execute(() -> {
            if (cancelled.get() || closed.get()) return;
            synchronized (sessions) {
                ApiFailure failure = identity == sessions.identityEpoch() ? error : new ApiFailure("SESSION_REVOKED");
                callback.complete(failure == null ? data : null, failure);
            }
        });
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

