package com.example.androidmessageapp.feature.chat.data;

import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Objects;
import java.util.concurrent.Executor;
import java.util.concurrent.ForkJoinPool;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * Bounded, cancellable streaming primitive used by the attachment adapter.
 *
 * <p>The primitive owns neither a network request nor a URI grant. A transport
 * supplies a fresh source for every attempt and a private destination supplies
 * a discard operation. The destination is committed by its owner only after
 * {@link State#SUCCEEDED} has been reported.</p>
 */
public final class AttachmentTransfer implements AutoCloseable {
    public static final int BUFFER_BYTES = 16 * 1024;
    public static final long MAX_BYTES = 10L * 1024 * 1024;

    public enum State { QUEUED, RUNNING, SUCCEEDED, FAILED, CANCELLED }

    public interface Source {
        InputStream open() throws IOException;
    }

    /** A destination must never expose a partial file. */
    public interface Destination {
        OutputStream open() throws IOException;
        void discard();
    }

    public static final class Progress {
        public final State state;
        public final long bytes;
        public final long total;
        /** Stable safe code; never a server message or a path. */
        public final String error;

        public Progress(State state, long bytes, long total, String error) {
            this.state = state;
            this.bytes = bytes;
            this.total = total;
            this.error = error;
        }
    }

    private final Source source;
    private final Destination destination;
    private final long size;
    private final BooleanSupplier authorized;
    private final Executor closeExecutor;
    private State state = State.QUEUED;
    private InputStream input;
    private OutputStream output;
    private long bytes;
    private String error;
    private Consumer<Progress> listener;
    private boolean discarded;

    public AttachmentTransfer(Source source, Destination destination, long size,
            BooleanSupplier authorized) {
        this(source, destination, size, authorized, ForkJoinPool.commonPool());
    }

    /** The close executor makes cancellation independent from provider close latency. */
    public AttachmentTransfer(Source source, Destination destination, long size,
            BooleanSupplier authorized, Executor closeExecutor) {
        if (size < 0 || size > MAX_BYTES) {
            throw new IllegalArgumentException("Invalid size");
        }
        this.source = Objects.requireNonNull(source);
        this.destination = Objects.requireNonNull(destination);
        this.size = size;
        this.authorized = Objects.requireNonNull(authorized);
        this.closeExecutor = Objects.requireNonNull(closeExecutor);
    }

    /** Starts exactly one attempt. A retry must create a fresh instance. */
    public synchronized void start(Executor worker, Consumer<Progress> listener) {
        if (state != State.QUEUED) {
            throw new IllegalStateException("Already started");
        }
        this.listener = Objects.requireNonNull(listener);
        state = State.RUNNING;
        notifyListener(new Progress(state, bytes, size, null));
        Objects.requireNonNull(worker).execute(this::copy);
    }

    public synchronized Progress snapshot() {
        return new Progress(state, bytes, size, error);
    }

    private boolean isAuthorized() {
        try {
            return authorized.getAsBoolean();
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    private void checkRunning() throws IOException {
        State current;
        synchronized (this) {
            current = state;
        }
        if (current != State.RUNNING || !isAuthorized()) {
            throw new IOException("Cancelled");
        }
    }

    private void copy() {
        boolean complete = false;
        try {
            checkRunning();
            try (InputStream in = source.open()) {
                synchronized (this) {
                    input = in;
                }
                checkRunning();
                try (OutputStream out = destination.open()) {
                    synchronized (this) {
                        output = out;
                    }
                    byte[] buffer = new byte[BUFFER_BYTES];
                    while (true) {
                        checkRunning();
                        int count = in.read(buffer);
                        if (count == -1) {
                            break;
                        }
                        if (count == 0) {
                            continue;
                        }
                        checkRunning();
                        synchronized (this) {
                            if (bytes + count > size || bytes + count > MAX_BYTES) {
                                throw new IOException("Invalid length");
                            }
                        }
                        out.write(buffer, 0, count);
                        Progress update;
                        synchronized (this) {
                            bytes += count;
                            update = new Progress(state, bytes, size, null);
                        }
                        notifyListener(update);
                    }
                    synchronized (this) {
                        if (bytes != size) {
                            throw new IOException("Truncated stream");
                        }
                    }
                    out.flush();
                }
            }
            checkRunning();
            synchronized (this) {
                if (state == State.RUNNING) {
                    state = State.SUCCEEDED;
                    complete = true;
                }
            }
            notifyListener(snapshot());
        } catch (IOException | RuntimeException failure) {
            boolean discard;
            Progress update;
            synchronized (this) {
                if (state == State.RUNNING) {
                    state = isAuthorized() ? State.FAILED : State.CANCELLED;
                    error = state == State.CANCELLED ? "CANCELLED" : "STREAM_FAILED";
                }
                discard = state != State.SUCCEEDED;
                update = new Progress(state, bytes, size, error);
            }
            if (discard) discardOnce();
            notifyListener(update);
        } finally {
            synchronized (this) {
                input = null;
                output = null;
                listener = null;
            }
            if (!complete) discardOnce();
        }
    }

    private void discardOnce() {
        synchronized (this) {
            if (discarded) return;
            discarded = true;
        }
        try {
            destination.discard();
        } catch (RuntimeException ignored) {
            // A failed cleanup never exposes the partial destination through this API.
        }
    }

    /** Listener failures are isolated from transfer state and worker threads. */
    private void notifyListener(Progress update) {
        Consumer<Progress> callback;
        synchronized (this) {
            callback = listener;
        }
        if (callback != null) {
            try {
                callback.accept(update);
            } catch (RuntimeException ignored) {
                // UI/session bridges must perform their own lifecycle checks.
            }
        }
    }

    /** Marks cancellation immediately and closes provider streams asynchronously. */
    @Override
    public void close() {
        InputStream currentInput;
        OutputStream currentOutput;
        Progress update;
        synchronized (this) {
            if (state == State.SUCCEEDED || state == State.FAILED || state == State.CANCELLED) {
                return;
            }
            state = State.CANCELLED;
            error = "CANCELLED";
            currentInput = input;
            currentOutput = output;
            update = new Progress(state, bytes, size, error);
        }
        notifyListener(update);
        closeExecutor.execute(() -> {
            closeQuietly(currentInput);
            closeQuietly(currentOutput);
        });
    }

    private static void closeQuietly(Closeable stream) {
        if (stream != null) {
            try {
                stream.close();
            } catch (IOException | RuntimeException ignored) {
                // Cancellation remains final even if a provider refuses to close.
            }
        }
    }
}
