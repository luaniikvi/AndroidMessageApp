package com.example.androidmessageapp.chat.data;

import com.example.androidmessageapp.chat.data.AttachmentModels.DownloadResult;
import com.example.androidmessageapp.chat.data.AttachmentModels.Metadata;
import com.example.androidmessageapp.chat.data.AttachmentModels.UploadRequest;
import java.util.Objects;
import java.util.concurrent.Executor;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Owns one upload/download attempt and preserves a stable request for retry. */
public final class AttachmentCoordinator {
    public enum State { QUEUED, RUNNING, SUCCEEDED, FAILED, CANCELLED }

    public static final class Snapshot {
        public final State state;
        public final long bytes;
        public final long total;
        public final String error;
        Snapshot(State state, long bytes, long total, String error) {
            this.state = state;
            this.bytes = bytes;
            this.total = total;
            this.error = error;
        }
    }

    public interface Result<T> {
        void onSuccess(T value);
        void onFailure(ChatFailure failure);
    }

    private final AttachmentApi api;
    private final SessionScope session;
    private final Executor worker;
    private final BooleanSupplier active;

    public AttachmentCoordinator(AttachmentApi api, SessionScope session, Executor worker,
            BooleanSupplier active) {
        this.api = Objects.requireNonNull(api);
        this.session = Objects.requireNonNull(session);
        this.worker = Objects.requireNonNull(worker);
        this.active = Objects.requireNonNull(active);
    }

    public Operation<Metadata> upload(UploadRequest request, AttachmentTransfer.Source source,
            Consumer<AttachmentTransfer.Progress> progress, Result<Metadata> result) {
        return new Operation<>(request, source, null, progress, result);
    }

    public Operation<DownloadResult> download(String attachmentId,
            AttachmentTransfer.Destination destination,
            Consumer<AttachmentTransfer.Progress> progress, Result<DownloadResult> result) {
        return new Operation<>(AttachmentModels.safeFileName("download"), attachmentId, destination,
                progress, result);
    }

    public final class Operation<T> implements AutoCloseable {
        private final UploadRequest uploadRequest;
        private final AttachmentTransfer.Source source;
        private final String attachmentId;
        private final AttachmentTransfer.Destination destination;
        private final Consumer<AttachmentTransfer.Progress> progress;
        private final Result<T> result;
        private Subscription subscription = Subscription.NONE;
        private Snapshot snapshot = new Snapshot(State.QUEUED, 0, 0, null);
        private boolean started;
        private boolean terminal;

        private Operation(UploadRequest request, AttachmentTransfer.Source source,
                AttachmentTransfer.Destination unused, Consumer<AttachmentTransfer.Progress> progress,
                Result<T> result) {
            uploadRequest = request;
            this.source = Objects.requireNonNull(source);
            attachmentId = null;
            destination = null;
            this.progress = Objects.requireNonNull(progress);
            this.result = Objects.requireNonNull(result);
        }

        private Operation(String ignored, String attachmentId, AttachmentTransfer.Destination destination,
                Consumer<AttachmentTransfer.Progress> progress, Result<T> result) {
            uploadRequest = null;
            source = null;
            this.attachmentId = com.example.androidmessageapp.chat.models.ChatValues.id(attachmentId);
            this.destination = Objects.requireNonNull(destination);
            this.progress = Objects.requireNonNull(progress);
            this.result = Objects.requireNonNull(result);
        }

        public synchronized Snapshot snapshot() {
            return snapshot;
        }

        public synchronized void start() {
            if (started) {
                throw new IllegalStateException("Already started");
            }
            started = true;
            if (!active.getAsBoolean()) {
                cancelLocked();
                return;
            }
            snapshot = new Snapshot(State.RUNNING, 0, uploadRequest == null ? 0 : uploadRequest.sizeBytes,
                    null);
            worker.execute(this::invoke);
        }

        private void invoke() {
            try {
                if (uploadRequest != null) {
                    @SuppressWarnings("unchecked")
                    Operation<Metadata> self = (Operation<Metadata>) this;
                    subscription = api.upload(session, uploadRequest, source, self::onProgress,
                            new ChatApi.Callback<Metadata>() {
                                @Override public void onSuccess(Metadata value) { succeed((T) value); }
                                @Override public void onFailure(ChatFailure failure) { fail(failure); }
                            });
                } else {
                    @SuppressWarnings("unchecked")
                    Operation<DownloadResult> self = (Operation<DownloadResult>) this;
                    subscription = api.download(session, attachmentId, destination, self::onProgress,
                            new ChatApi.Callback<DownloadResult>() {
                                @Override public void onSuccess(DownloadResult value) { succeed((T) value); }
                                @Override public void onFailure(ChatFailure failure) { fail(failure); }
                            });
                }
            } catch (RuntimeException exception) {
                fail(new ChatFailure("TRANSPORT_FAILURE"));
            }
        }

        private void onProgress(AttachmentTransfer.Progress update) {
            try {
                progress.accept(update);
            } catch (RuntimeException ignored) { }
            synchronized (this) {
                if (!terminal) {
                    snapshot = new Snapshot(map(update.state), update.bytes, update.total, update.error);
                }
            }
        }

        private State map(AttachmentTransfer.State state) {
            switch (state) {
                case RUNNING: return State.RUNNING;
                case SUCCEEDED: return State.SUCCEEDED;
                case FAILED: return State.FAILED;
                case CANCELLED: return State.CANCELLED;
                default: return State.QUEUED;
            }
        }

        private void succeed(T value) {
            if (value == null) {
                fail(new ChatFailure("INVALID_RESPONSE"));
                return;
            }
            if (!validResult(value)) {
                fail(new ChatFailure("INVALID_RESPONSE"));
                return;
            }
            synchronized (this) {
                if (terminal || !active.getAsBoolean()) {
                    return;
                }
                terminal = true;
                snapshot = new Snapshot(State.SUCCEEDED, snapshot.bytes, snapshot.total, null);
            }
            try { result.onSuccess(value); }
            catch (RuntimeException ignored) { }
        }

        private boolean validResult(T value) {
            if (uploadRequest != null) {
                Metadata metadata = (Metadata) value;
                return metadata.sizeBytes == uploadRequest.sizeBytes
                        && metadata.purpose == uploadRequest.purpose
                        && metadata.mimeType.equals(uploadRequest.mimeType);
            }
            DownloadResult download = (DownloadResult) value;
            if (!attachmentId.equals(download.metadata.id)) return false;
            if (snapshot.bytes != 0 && download.metadata.sizeBytes != snapshot.bytes) return false;
            if (destination instanceof AppPrivateTempDestination) {
                try {
                    ((AppPrivateTempDestination) destination).commit();
                } catch (RuntimeException | java.io.IOException exception) {
                    return false;
                }
            }
            return true;
        }

        private void fail(ChatFailure failure) {
            synchronized (this) {
                if (terminal) return;
                terminal = true;
                snapshot = new Snapshot(active.getAsBoolean() ? State.FAILED : State.CANCELLED,
                        snapshot.bytes, snapshot.total, failure == null ? "INVALID_RESPONSE" : failure.code);
            }
            try { result.onFailure(failure == null ? new ChatFailure("INVALID_RESPONSE") : failure); }
            catch (RuntimeException ignored) { }
        }

        public synchronized boolean retry() {
            if (!terminal || snapshot.state != State.FAILED || !active.getAsBoolean()) return false;
            terminal = false;
            started = false;
            snapshot = new Snapshot(State.QUEUED, 0, uploadRequest == null ? 0 : uploadRequest.sizeBytes, null);
            start();
            return true;
        }

        @Override public void close() {
            synchronized (this) {
                if (terminal) return;
                cancelLocked();
            }
        }

        private void cancelLocked() {
            terminal = true;
            snapshot = new Snapshot(State.CANCELLED, snapshot.bytes, snapshot.total, "CANCELLED");
            subscription.close();
        }
    }
}
