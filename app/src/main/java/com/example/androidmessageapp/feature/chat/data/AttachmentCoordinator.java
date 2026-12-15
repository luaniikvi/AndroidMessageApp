package com.example.androidmessageapp.feature.chat.data;

import com.example.androidmessageapp.feature.chat.data.AttachmentModels.DownloadResult;
import com.example.androidmessageapp.feature.chat.data.AttachmentModels.Metadata;
import com.example.androidmessageapp.feature.chat.data.AttachmentModels.UploadRequest;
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
        private ChatFailure lastFailure;
        private boolean started;
        private boolean terminal;
        private long attempt;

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
            this.attachmentId = com.example.androidmessageapp.feature.chat.model.ChatValues.id(attachmentId);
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
            long identity = ++attempt;
            worker.execute(() -> invoke(identity));
        }

        private void invoke(long identity) {
            synchronized (this) {
                if (terminal || identity != attempt || !active.getAsBoolean()) return;
            }
            try {
                if (uploadRequest != null) {
                    @SuppressWarnings("unchecked")
                    Operation<Metadata> self = (Operation<Metadata>) this;
                    Subscription handle = api.upload(session, uploadRequest, source, update -> self.onProgress(identity, update),
                            new ChatApi.Callback<Metadata>() {
                                @Override public void onSuccess(Metadata value) { succeed(identity, (T) value); }
                                @Override public void onFailure(ChatFailure failure) { fail(identity, failure); }
                            });
                    install(identity, handle);
                } else {
                    @SuppressWarnings("unchecked")
                    Operation<DownloadResult> self = (Operation<DownloadResult>) this;
                    Subscription handle = api.download(session, attachmentId, destination, update -> self.onProgress(identity, update),
                            new ChatApi.Callback<DownloadResult>() {
                                @Override public void onSuccess(DownloadResult value) { succeed(identity, (T) value); }
                                @Override public void onFailure(ChatFailure failure) { fail(identity, failure); }
                            });
                    install(identity, handle);
                }
            } catch (RuntimeException exception) {
                fail(identity, new ChatFailure("TRANSPORT_FAILURE"));
            }
        }

        private void install(long identity, Subscription handle) {
            Subscription checked = Objects.requireNonNull(handle);
            synchronized (this) {
                if (terminal || identity != attempt || !active.getAsBoolean()) {
                    checked.close();
                } else {
                    subscription = checked;
                }
            }
        }

        private synchronized void onProgress(long identity, AttachmentTransfer.Progress update) {
            if (terminal || identity != attempt || !active.getAsBoolean()) return;
            snapshot = new Snapshot(map(update.state), update.bytes, update.total, update.error);
            try {
                progress.accept(update);
            } catch (RuntimeException ignored) { }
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

        private synchronized void succeed(long identity, T value) {
            boolean invalid;
            boolean inactive;
            synchronized (this) {
                if (terminal || identity != attempt) {
                    return;
                }
                inactive = !active.getAsBoolean();
                invalid = !inactive && (value == null || !validResult(value));
                if (inactive) {
                    terminal = true;
                    snapshot = new Snapshot(State.CANCELLED, snapshot.bytes, snapshot.total, "CANCELLED");
                }
                if (invalid) {
                    // Keep the destination private and discard it below, outside this lock.
                } else {
                    if (!inactive) {
                        terminal = true;
                        snapshot = new Snapshot(State.SUCCEEDED, snapshot.bytes, snapshot.total, null);
                    }
                }
            }
            if (inactive) {
                discardDestination();
                return;
            }
            if (invalid) {
                fail(identity, new ChatFailure("INVALID_RESPONSE"));
                return;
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

        private synchronized void fail(long identity, ChatFailure failure) {
            Subscription current;
            synchronized (this) {
                if (terminal || identity != attempt) return;
                terminal = true;
                snapshot = new Snapshot(active.getAsBoolean() ? State.FAILED : State.CANCELLED,
                        snapshot.bytes, snapshot.total, failure == null ? "INVALID_RESPONSE" : failure.code);
                lastFailure = failure == null ? new ChatFailure("INVALID_RESPONSE") : failure;
                current = subscription;
            }
            current.close();
            discardDestination();
            try { result.onFailure(failure == null ? new ChatFailure("INVALID_RESPONSE") : failure); }
            catch (RuntimeException ignored) { }
        }

        private void discardDestination() {
            if (destination != null) {
                try { destination.discard(); } catch (RuntimeException ignored) { }
            }
        }

        public synchronized boolean retry() {
            if (!terminal || snapshot.state != State.FAILED || lastFailure == null
                    || !lastFailure.canRetryAt(java.time.Instant.now()) || !active.getAsBoolean()) return false;
            terminal = false;
            started = false;
            lastFailure = null;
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
