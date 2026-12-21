package com.example.androidmessageapp.di;

import android.content.Context;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.widget.ImageView;
import com.example.androidmessageapp.core.contracts.*;
import com.example.androidmessageapp.feature.identity.AvatarHost;
import com.example.androidmessageapp.core.network.*;
import java.lang.ref.WeakReference;
import java.util.HashSet;
import java.util.Set;
import java.util.WeakHashMap;
import org.json.JSONObject;

/** One session's avatar requests. Owns no Activity; close on session or host disposal. */
public final class AvatarGateway implements AttachmentGateway, AvatarHost, AutoCloseable {
    interface Backend extends AvatarHost {
        Api.Task uploadGroup(Uri uri, String room, Api.Callback callback);
    }
    private final SessionStore sessions;
    private final long identity;
    private final Backend backend;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Set<Pending> pending = new HashSet<>();
    private final WeakHashMap<ImageView, Pending> views = new WeakHashMap<>();
    private final Runnable cleanup = this::close;
    private volatile boolean closed;

    public AvatarGateway(Context context, HttpApi api, SessionStore sessions) {
        this(sessions, backend(context.getApplicationContext(), api, sessions));
    }

    private static Backend backend(Context app, HttpApi api, SessionStore sessions) {
        api.sessionOrigin(sessions); // Reject mismatched HTTP/session owners.
        return new Backend() {
            public Api.Task loadAvatar(String id, Api.Callback cb) { return api.loadAvatar(id, cb); }
            public Api.Task uploadAvatar(Uri uri, Api.Callback cb) { return api.uploadAvatar(app, uri, cb); }
            public Api.Task uploadGroup(Uri uri, String room, Api.Callback cb) {
                return api.uploadGroupAvatar(app, uri, room, cb);
            }
        };
    }

    AvatarGateway(SessionStore sessions, Backend backend) {
        requireMain();
        this.sessions = sessions; this.backend = backend;
        synchronized (sessions) {
            if (!sessions.snapshot().authenticated) throw new IllegalStateException("No session");
            identity = sessions.identityEpoch();
            sessions.addCleanup(cleanup);
        }
    }

    private boolean active() { return !closed && identity == sessions.identityEpoch(); }
    private static void requireMain() {
        if (Looper.myLooper() != Looper.getMainLooper()) throw new IllegalStateException("Main thread required");
    }
    private void deliver(Runnable action) {
        if (Looper.myLooper() == Looper.getMainLooper()) action.run(); else main.post(action);
    }
    private interface Start { Api.Task run(Api.Callback cb); }

    private Pending start(Start operation, Api.Callback callback, ImageView target) {
        requireMain();
        Pending request = new Pending(callback, target);
        synchronized (sessions) {
            if (!active()) throw new IllegalStateException("Avatar scope closed");
            pending.add(request);
            if (target != null) views.put(target, request);
            try {
                Api.Task task = operation.run((data, error) -> deliver(() -> request.complete(data, error)));
                request.task = task;
                if (request.done) task.cancel(); // Also handles synchronous completion/reentrant disposal.
            } catch (IllegalArgumentException invalid) {
                request.complete(null, new ApiFailure("INVALID_REQUEST"));
            } catch (RuntimeException failure) {
                request.cancel();
                throw failure;
            }
        }
        return request;
    }

    @Override public Api.Task loadAvatar(String id, Api.Callback cb) {
        return start(done -> backend.loadAvatar(id, done), cb, null);
    }
    @Override public Api.Task uploadAvatar(Uri uri, Api.Callback cb) {
        return start(done -> backend.uploadAvatar(uri, done), cb, null);
    }
    @Override public Subscription uploadGroupAvatar(Uri uri, String room, Callback<String> cb) {
        Pending request = start(done -> backend.uploadGroup(uri, room, done), (data, error) -> {
            if (error != null) { cb.onError(error(error)); return; }
            String id;
            try {
                id = ((JSONObject) data).getString("id");
                if (!java.util.UUID.fromString(id).toString().equalsIgnoreCase(id)) throw new IllegalArgumentException();
            } catch (Exception invalid) { cb.onError(new ApiError("INVALID_RESPONSE", 0, null)); return; }
            cb.onSuccess(id);
        }, null);
        return request::cancel;
    }
    private static ApiError error(ApiFailure failure) {
        JSONObject fields = null;
        try { if (failure.fields != null) fields = new JSONObject(failure.fields); }
        catch (Exception invalid) { return new ApiError("INVALID_RESPONSE", failure.status, null); }
        return new ApiError(failure.code, failure.status, fields);
    }
    @Override public Subscription loadAvatar(String id, ImageView target) {
        return loadAvatar(id, target, () -> {});
    }
    @Override public Subscription loadAvatar(String id, ImageView target, Runnable onFailure) {
        requireMain();
        Pending previous = views.get(target);
        if (previous != null) previous.cancel();
        target.setImageDrawable(null);
        Pending request = start(done -> backend.loadAvatar(id, done), (data, error) -> {
            if (error != null || !(data instanceof Bitmap)) onFailure.run();
        }, target);
        return request::cancel;
    }

    @Override public void close() {
        closed = true;
        sessions.removeCleanup(cleanup);
        deliver(() -> {
            for (Pending request : new HashSet<>(pending)) request.cancel();
            for (Pending request : new HashSet<>(views.values())) request.cancel();
        });
    }

    private final class Pending implements Api.Task {
        private final WeakReference<ImageView> target;
        private Api.Callback callback;
        private Api.Task task;
        private boolean done;
        private volatile boolean cancelled;
        Pending(Api.Callback callback, ImageView target) {
            this.callback = callback; this.target = new WeakReference<>(target);
        }
        void complete(Object data, ApiFailure error) {
            if (done) return;
            if (cancelled || !active()) { cancel(); return; }
            done = true; pending.remove(this);
            ImageView view = target.get();
            if (view != null && views.get(view) == this)
                view.setImageBitmap(error == null && data instanceof Bitmap ? (Bitmap) data : null);
            Api.Callback cb = callback; callback = null; task = null;
            if (cb != null) cb.complete(data, error);
        }
        @Override public void cancel() {
            cancelled = true; // Fence callbacks already queued before main-thread cleanup.
            deliver(() -> {
                done = true; pending.remove(this); callback = null;
                Api.Task old = task; task = null;
                if (old != null) old.cancel();
                ImageView view = target.get();
                if (view != null && views.get(view) == this) {
                    views.remove(view); view.setImageDrawable(null);
                }
                target.clear();
            });
        }
    }
}
