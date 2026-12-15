package com.example.androidmessageapp.feature.chat.data;

import com.example.androidmessageapp.feature.chat.model.ChatMessage;
import com.example.androidmessageapp.feature.chat.model.ChatValues;
import com.example.androidmessageapp.core.network.*;
import java.io.ByteArrayInputStream;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.Executor;
import java.util.function.*;
import org.json.JSONObject;

/** One chat activation. Close on session disposal. Metadata must come from this session's
 * authenticated message projections, never a filename, URL, or an untrusted intent.
 * The backend has no standalone attachment metadata endpoint. */
public final class HttpAttachmentApi implements AttachmentApi, AutoCloseable {
    interface UploadWire {
        Api.Task send(AttachmentUploadClient.Request request, AttachmentUploadClient.Source source,
                LongConsumer progress, Api.Callback callback);
    }
    interface DownloadWire {
        Api.Task send(AttachmentDownloadClient.Request request, LongConsumer progress, Api.Callback callback);
    }
    private final UploadWire uploads;
    private final DownloadWire downloads;
    private final SessionScope scope;
    private final BooleanSupplier active;
    private final Executor worker;
    private final Function<String, AttachmentModels.Metadata> metadata;
    private final Set<Pending<?>> pending = new HashSet<>();
    private boolean closed;

    /** Production repository resolver; only server-projected messages supply download metadata. */
    public HttpAttachmentApi(HttpApi api, ChatRepository repository, SessionScope scope, Executor worker) {
        this(api, scope, () -> repository.isActive(scope), worker,
                id -> repository.attachmentMetadata(scope, id));
    }

    /** Construct while the supplied scope is active; captured clients never change account. */
    public HttpAttachmentApi(HttpApi api, SessionScope scope, BooleanSupplier active, Executor worker,
            Function<String, AttachmentModels.Metadata> metadata) {
        this(api.attachmentUploads()::upload, api.attachmentDownloads()::download,
                scope, active, worker, metadata);
        if (!active.getAsBoolean()) { close(); throw new IllegalStateException("Session ended"); }
    }

    HttpAttachmentApi(UploadWire uploads, DownloadWire downloads, SessionScope scope,
            BooleanSupplier active, Executor worker, Function<String, AttachmentModels.Metadata> metadata) {
        this.uploads = Objects.requireNonNull(uploads); this.downloads = Objects.requireNonNull(downloads);
        this.scope = Objects.requireNonNull(scope); this.active = Objects.requireNonNull(active);
        this.worker = Objects.requireNonNull(worker); this.metadata = Objects.requireNonNull(metadata);
    }

    @Override public Subscription upload(SessionScope session, AttachmentModels.UploadRequest request,
            AttachmentTransfer.Source source, ProgressCallback progress,
            ChatApi.Callback<AttachmentModels.Metadata> callback) {
        Pending<AttachmentModels.Metadata> call = begin(session, callback, null);
        if (call == null) return Subscription.NONE;
        try {
            Api.Task task = uploads.send(new AttachmentUploadClient.Request(request.purpose.name(),
                    request.conversationId, request.fileName, request.mimeType, request.sizeBytes), source::open,
                    bytes -> call.progress(progress, bytes, request.sizeBytes), (data, error) -> {
                        if (!call.claim()) return;
                        if (error != null) { call.fail(error); return; }
                        AttachmentModels.Metadata result;
                        try {
                            result = decode((JSONObject) data);
                            if (result.purpose != request.purpose || result.sizeBytes != request.sizeBytes
                                    || !result.mimeType.equals(request.mimeType)
                                    || !result.fileName.equals(request.fileName)) throw new IllegalArgumentException();
                        } catch (Exception invalid) { call.fail("INVALID_RESPONSE"); return; }
                        call.success(result);
                    });
            call.install(task);
        } catch (RuntimeException failure) { call.fail("TRANSPORT_FAILURE"); }
        return call;
    }

    @Override public Subscription download(SessionScope session, String attachmentId,
            AttachmentTransfer.Destination destination, ProgressCallback progress,
            ChatApi.Callback<AttachmentModels.DownloadResult> callback) {
        String id = ChatValues.id(attachmentId);
        Pending<AttachmentModels.DownloadResult> call = begin(session, callback, destination);
        if (call == null) return Subscription.NONE;
        try {
            AttachmentModels.Metadata value = metadata.apply(id);
            if (value == null || !id.equals(value.id)) { call.fail("INVALID_RESPONSE"); return call; }
            Api.Task task = downloads.send(new AttachmentDownloadClient.Request(id, value.mimeType, value.sizeBytes),
                    bytes -> call.progress(progress, bytes, value.sizeBytes), (data, error) -> {
                        if (!call.claim()) return;
                        if (error != null) { call.fail(error); return; }
                        if (!(data instanceof byte[]) || ((byte[]) data).length != value.sizeBytes) {
                            call.fail("INVALID_RESPONSE"); return;
                        }
                        byte[] bytes = (byte[]) data;
                        AttachmentTransfer transfer = new AttachmentTransfer(() -> new ByteArrayInputStream(bytes),
                                destination, value.sizeBytes, call::live);
                        if (!call.installTransfer(transfer)) return;
                        synchronized (transfer) {
                            if (transfer.snapshot().state != AttachmentTransfer.State.QUEUED) return;
                            try {
                                transfer.start(worker, update -> {
                                    if (update.state == AttachmentTransfer.State.SUCCEEDED) {
                                        call.success(new AttachmentModels.DownloadResult(value));
                                    } else if (update.state == AttachmentTransfer.State.FAILED
                                            || update.state == AttachmentTransfer.State.CANCELLED) {
                                        call.fail(update.error);
                                    } else call.progress(progress, update.bytes, update.total);
                                });
                            } catch (RuntimeException rejected) {
                                call.fail("TRANSPORT_FAILURE");
                                destination.discard();
                            }
                        }
                    });
            call.install(task);
        } catch (RuntimeException failure) { call.fail("TRANSPORT_FAILURE"); }
        return call;
    }

    private static AttachmentModels.Metadata decode(JSONObject value) throws Exception {
        Object size = value.get("sizeBytes");
        if (!(size instanceof Number)) throw new IllegalArgumentException();
        return new AttachmentModels.Metadata(MessageJson.string(value, "id"),
                ChatMessage.Purpose.valueOf(MessageJson.string(value, "purpose")),
                MessageJson.string(value, "fileName"), MessageJson.string(value, "mimeType"),
                new java.math.BigDecimal(size.toString()).longValueExact(),
                Instant.parse(MessageJson.string(value, "createdAt")));
    }

    private <T> Pending<T> begin(SessionScope session, ChatApi.Callback<T> callback,
            AttachmentTransfer.Destination destination) {
        Pending<T> call = new Pending<>(callback, destination);
        synchronized (this) {
            if (!closed && session == scope && active.getAsBoolean()) { pending.add(call); return call; }
        }
        if (destination != null) destination.discard();
        callback.onFailure(new ChatFailure("SESSION_REVOKED"));
        return null;
    }

    private final class Pending<T> implements Subscription {
        final ChatApi.Callback<T> callback;
        final AttachmentTransfer.Destination destination;
        Api.Task task;
        AttachmentTransfer transfer;
        boolean done, responded;
        Pending(ChatApi.Callback<T> callback, AttachmentTransfer.Destination destination) {
            this.callback = Objects.requireNonNull(callback); this.destination = destination;
        }
        boolean live() {
            synchronized (HttpAttachmentApi.this) { return !done && !closed && active.getAsBoolean(); }
        }
        boolean claim() {
            synchronized (HttpAttachmentApi.this) {
                if (!live() || responded) return false;
                responded = true; return true;
            }
        }
        void install(Api.Task value) {
            boolean cancel;
            synchronized (HttpAttachmentApi.this) { cancel = !live(); if (!cancel) task = value; }
            if (cancel) value.cancel();
        }
        boolean installTransfer(AttachmentTransfer value) {
            synchronized (HttpAttachmentApi.this) {
                if (live()) { transfer = value; return true; }
            }
            value.close(); return false;
        }
        void progress(ProgressCallback listener, long bytes, long total) {
            if (live()) {
                try { listener.onProgress(new AttachmentTransfer.Progress(
                        AttachmentTransfer.State.RUNNING, bytes, total, null)); }
                catch (RuntimeException ignored) { /* A UI listener cannot fail an HTTP body. */ }
            }
        }
        void success(T value) {
            boolean deliver;
            synchronized (HttpAttachmentApi.this) {
                deliver = live();
                if (deliver) { done = true; pending.remove(this); }
            }
            if (deliver) callback.onSuccess(value); else close();
        }
        void fail(String code) {
            fail(new ApiFailure(code));
        }
        void fail(ApiFailure error) {
            boolean deliver;
            synchronized (HttpAttachmentApi.this) {
                deliver = live();
                if (!deliver) return;
                done = true; pending.remove(this);
            }
            cleanup();
            Instant retry = null;
            if (error.retryAfter != null) {
                try { retry = Instant.now().plusSeconds(Math.max(0, Long.parseLong(error.retryAfter.trim()))); }
                catch (RuntimeException invalid) {
                    try { retry = java.time.ZonedDateTime.parse(error.retryAfter,
                            java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME).toInstant(); }
                    catch (RuntimeException ignored) { }
                }
            }
            callback.onFailure(new ChatFailure("OFFLINE".equals(error.code) ? "NETWORK_ERROR" : error.code, retry));
        }
        @Override public void close() {
            synchronized (HttpAttachmentApi.this) {
                if (done) return;
                done = true; pending.remove(this);
            }
            cleanup();
        }
        void cleanup() {
            Api.Task cancel;
            AttachmentTransfer copy;
            synchronized (HttpAttachmentApi.this) { cancel = task; copy = transfer; }
            if (cancel != null) cancel.cancel();
            boolean discard = copy == null;
            if (copy != null) {
                synchronized (copy) {
                    AttachmentTransfer.State state = copy.snapshot().state;
                    discard = state == AttachmentTransfer.State.QUEUED || state == AttachmentTransfer.State.SUCCEEDED;
                    copy.close();
                }
            }
            // Transfer owns cleanup once it can open the destination.
            if (destination != null && discard) destination.discard();
        }
    }

    @Override public void close() {
        Set<Pending<?>> calls;
        synchronized (this) { closed = true; calls = new HashSet<>(pending); }
        for (Pending<?> call : calls) call.close();
    }
}
