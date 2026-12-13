package com.example.androidmessageapp.core.network;

import java.io.*;
import java.util.concurrent.*;
import org.json.JSONObject;

/** Bounded image preparation followed by the existing session-bound multipart transport. */
final class AvatarUploads implements AutoCloseable {
    private final java.util.Set<Pending> pendingCalls = ConcurrentHashMap.newKeySet();
    private volatile boolean closed;
    Api.Task start(SessionStore sessions, AttachmentUploadClient uploads, String conversationId,
            AttachmentUploadClient.Source source, Executor worker, Executor delivery, Api.Callback callback) {
        Pending pending = new Pending(sessions);
        synchronized (sessions) {
            if (closed || sessions.token() == null) {
                delivery.execute(() -> pending.complete(callback, null, new ApiFailure(closed ? "OFFLINE" : "AUTH_REQUIRED")));
                return pending;
            }
            sessions.addCleanup(pending);
            pendingCalls.add(pending);
            if (closed) pending.cancel();
        }
        try {
            worker.execute(() -> {
                try {
                    if (pending.cancelled()) return;
                    byte[] bytes;
                    try (InputStream input = source.open(); ByteArrayOutputStream buffer = new ByteArrayOutputStream()) {
                        if (input == null) throw new ApiFailure("INVALID_REQUEST");
                        if (!pending.install(input)) return;
                        byte[] chunk = new byte[8192];
                        int count;
                        while ((count = input.read(chunk)) != -1) {
                            if (pending.cancelled()) return;
                            if (buffer.size() + count > 10 * 1024 * 1024) throw new ApiFailure("FILE_TOO_LARGE");
                            buffer.write(chunk, 0, count);
                        }
                        bytes = buffer.toByteArray();
                    } finally { pending.clearInput(); }
                    boolean png = bytes.length >= 8 && bytes[0] == (byte)137 && bytes[1] == 80
                            && bytes[2] == 78 && bytes[3] == 71 && bytes[4] == 13 && bytes[5] == 10
                            && bytes[6] == 26 && bytes[7] == 10;
                    boolean jpeg = bytes.length >= 3 && bytes[0] == (byte)255 && bytes[1] == (byte)216 && bytes[2] == (byte)255;
                    if (!png && !jpeg) throw new ApiFailure("UNSUPPORTED_FILE_TYPE");
                    if (pending.cancelled()) return;
                    String purpose = conversationId == null ? "AVATAR" : "GROUP_AVATAR";
                    AttachmentUploadClient.Request request = new AttachmentUploadClient.Request(purpose,
                            conversationId, "avatar." + (png ? "png" : "jpg"), png ? "image/png" : "image/jpeg", bytes.length);
                    pending.install(uploads.upload(request, () -> new ByteArrayInputStream(bytes), ignored -> { },
                            (data, error) -> {
                                // Do not accept malformed or mismatched projections as a successful avatar upload.
                                if (error == null) {
                                    try {
                                        JSONObject value = (JSONObject)data;
                                        String id = value.getString("id");
                                        if (!java.util.UUID.fromString(id).toString().equalsIgnoreCase(id)
                                                || !purpose.equals(value.getString("purpose"))) throw new IllegalArgumentException();
                                    } catch (Exception invalid) { data = null; error = new ApiFailure("INVALID_RESPONSE"); }
                                }
                                pending.complete(callback, data, error);
                            }));
                } catch (Exception failure) {
                    ApiFailure error = failure instanceof ApiFailure ? (ApiFailure)failure : new ApiFailure("INVALID_REQUEST");
                    delivery.execute(() -> pending.complete(callback, null, error));
                }
            });
        } catch (RejectedExecutionException rejected) {
            delivery.execute(() -> pending.complete(callback, null, new ApiFailure("OFFLINE")));
        }
        return pending;
    }

    @Override public void close() {
        closed = true;
        pendingCalls.forEach(Pending::cancel);
    }

    private final class Pending implements Api.Task, Runnable {
        private final SessionStore sessions;
        private boolean cancelled, done;
        private InputStream input;
        private Api.Task upload;
        Pending(SessionStore sessions) { this.sessions = sessions; }
        synchronized boolean cancelled() { return cancelled; }
        synchronized boolean install(InputStream value) {
            if (cancelled) return false;
            input = value; return true;
        }
        synchronized void clearInput() { input = null; }
        void install(Api.Task value) {
            boolean cancel;
            synchronized (this) { cancel = cancelled || done; if (!cancel) upload = value; }
            if (cancel) value.cancel();
        }
        void complete(Api.Callback callback, Object data, ApiFailure error) {
            synchronized (sessions) {
                synchronized (this) {
                    if (cancelled || done) return;
                    done = true;
                }
                sessions.removeCleanup(this);
                pendingCalls.remove(this);
                callback.complete(data, error);
            }
        }
        public void run() { cancel(); }
        public void cancel() {
            InputStream stream; Api.Task task;
            synchronized (this) { cancelled = true; stream = input; task = upload; }
            sessions.removeCleanup(this);
            pendingCalls.remove(this);
            if (task != null) task.cancel();
            if (stream != null) ForkJoinPool.commonPool().execute(() -> {
                try { stream.close(); } catch (IOException ignored) { }
            });
        }
    }
}
