package com.example.androidmessageapp.core.network;

import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ForkJoinPool;
import java.util.function.BooleanSupplier;
import java.util.function.LongConsumer;
import javax.net.ssl.HttpsURLConnection;

/** Session-bound multipart transport. A source must reopen from byte zero for a refresh retry. */
public final class AttachmentUploadClient {
    public interface Source { InputStream open() throws IOException; }

    public static final class Request {
        public final String purpose, conversationId, fileName, mimeType;
        public final long sizeBytes;
        public Request(String purpose, String conversationId, String fileName, String mimeType, long sizeBytes) {
            if (!("CHAT".equals(purpose) || "AVATAR".equals(purpose) || "GROUP_AVATAR".equals(purpose))
                    || (!"AVATAR".equals(purpose) && conversationId == null)
                    || (conversationId != null && !conversationId.matches("[0-9a-fA-F]{8}(-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}"))
                    || fileName == null || fileName.isEmpty() || fileName.length() > 255
                    || fileName.equals(".") || fileName.equals("..") || fileName.matches("(?s).*[\\p{Cntrl}\\\"/\\\\].*")
                    || mimeType == null || !mimeType.matches("[a-z0-9.+-]+/[a-z0-9.+-]+")
                    || sizeBytes < 0 || sizeBytes > 10L * 1024 * 1024) {
                throw new IllegalArgumentException("Invalid upload");
            }
            this.purpose = purpose; this.conversationId = conversationId;
            this.fileName = fileName; this.mimeType = mimeType; this.sizeBytes = sizeBytes;
        }
        byte[] head(String boundary) {
            String head = field(boundary, "purpose", purpose);
            if (conversationId != null) head += field(boundary, "conversationId", conversationId);
            return (head + "--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\""
                    + fileName + "\"\r\nContent-Type: " + mimeType + "\r\n\r\n").getBytes(StandardCharsets.UTF_8);
        }
        private static String field(String boundary, String key, String value) {
            return "--" + boundary + "\r\nContent-Disposition: form-data; name=\"" + key + "\"\r\n\r\n" + value + "\r\n";
        }
    }

    private final HttpApi api;
    private final long identity;
    AttachmentUploadClient(HttpApi api, long identity) { this.api = api; this.identity = identity; }

    public Api.Task upload(Request request, Source source, LongConsumer progress, Api.Callback callback) {
        return api.uploadAttachment(identity, Objects.requireNonNull(request), Objects.requireNonNull(source),
                Objects.requireNonNull(progress), Objects.requireNonNull(callback));
    }

    /** Cancellation closes blocking streams away from the session store/UI monitor. */
    static final class Attempt implements Runnable {
        final BooleanSupplier authorized;
        private boolean cancelled, finished;
        private final List<Closeable> streams = new ArrayList<>();
        private HttpsURLConnection connection;
        Runnable onFinish;
        Attempt(BooleanSupplier authorized) { this.authorized = authorized; }
        void check() throws IOException {
            if (!authorized.getAsBoolean()) throw new IOException("Session ended");
            synchronized (this) { if (cancelled) throw new IOException("Cancelled"); }
        }
        synchronized void install(HttpsURLConnection value) throws IOException {
            if (cancelled) { ForkJoinPool.commonPool().execute(value::disconnect); throw new IOException("Cancelled"); }
            connection = value;
        }
        synchronized void install(Closeable value) throws IOException {
            if (value == null) throw new IOException("Missing stream");
            if (cancelled) { ForkJoinPool.commonPool().execute(() -> close(value)); throw new IOException("Cancelled"); }
            streams.add(value);
        }
        synchronized void release() { streams.clear(); connection = null; }
        void finish() {
            synchronized (this) { finished = true; }
            onFinish.run();
        }
        void afterRegistration() {
            boolean done;
            synchronized (this) { done = finished; }
            if (done) onFinish.run();
        }
        @Override public void run() {
            List<Closeable> active;
            HttpsURLConnection current;
            synchronized (this) {
                if (cancelled) return;
                cancelled = true; active = new ArrayList<>(streams); current = connection;
            }
            finish();
            ForkJoinPool.commonPool().execute(() -> {
                if (current != null) current.disconnect();
                active.forEach(Attempt::close);
            });
        }
        static void close(Closeable value) { try { value.close(); } catch (IOException | RuntimeException ignored) { } }
    }
}
