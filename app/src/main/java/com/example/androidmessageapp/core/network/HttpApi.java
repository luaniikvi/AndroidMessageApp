package com.example.androidmessageapp.core.network;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.ImageDecoder;
import java.nio.ByteBuffer;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.Executor;
import com.example.androidmessageapp.core.contracts.HttpTransport;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONObject;

public final class HttpApi
implements Api,
AutoCloseable {
    private final URI base;
    private final SessionStore sessions;
    private final ExecutorService io = Executors.newFixedThreadPool(4);
    private final ExecutorService refreshIo = Executors.newSingleThreadExecutor();
    private final Executor delivery;
    interface Connections { HttpsURLConnection open(URI target) throws IOException; }
    private final Connections connections;
    private SingleFlight<String> refresh = new SingleFlight<>();
    private long refreshIdentity = -1;
    private final AtomicBoolean closed = new AtomicBoolean();
    private final AvatarUploads avatars = new AvatarUploads();

    public HttpApi(String baseUrl, SessionStore sessions) {
        this(baseUrl, sessions, command -> new Handler(Looper.getMainLooper()).post(command),
                target -> (HttpsURLConnection) target.toURL().openConnection());
    }

    HttpApi(String baseUrl, SessionStore sessions, Executor delivery, Connections connections) {
        this.base = URI.create(baseUrl);
        if (!"https".equals(this.base.getScheme()) || this.base.getHost() == null || this.base.getUserInfo() != null || this.base.getQuery() != null || this.base.getFragment() != null || !this.base.getPath().endsWith("/api/v1/")) {
            throw new IllegalArgumentException("HTTPS base URL must end in /api/v1/");
        }
        this.sessions = sessions;
        this.delivery = delivery;
        this.connections = connections;
    }

    @Override
    public Api.Task request(String method, String path, JSONObject body, boolean authenticated, Api.Callback callback) {
        return requestInternal(method, path, body, authenticated, false, callback);
    }

    Api.Task requestResponse(String method, String path, JSONObject body, Api.Callback callback) {
        return requestInternal(method, path, body, true, true, callback);
    }

    long sessionIdentity() {
        synchronized (sessions) { return sessions.identityEpoch(); }
    }

    /** Bind session-scoped realtime to this HTTP client's store and HTTPS origin. */
    public URI sessionOrigin(SessionStore expected) {
        if (sessions != expected) throw new IllegalArgumentException("Different session store");
        return URI.create(base.getScheme() + "://" + base.getRawAuthority());
    }

    Api.Task requestResponse(long identity, String method, String path, JSONObject body, Api.Callback callback) {
        synchronized (sessions) {
            if (identity == sessions.identityEpoch() && sessions.token() != null) {
                // Capture credentials under the same monitor as the identity check.
                return requestInternal(method, path, body, true, true, callback);
            }
        }
        callback.complete(null, new ApiFailure("SESSION_REVOKED"));
        return () -> { };
    }

    private interface Exchange { Object run(String token) throws Exception; }

    private Api.Task requestInternal(String method, String path, JSONObject body, boolean authenticated, boolean raw, Api.Callback callback) {
        return requestInternal(authenticated, callback, token -> exchange(method, path, body, token, raw));
    }

    private Api.Task requestInternal(boolean authenticated, Api.Callback callback, Exchange exchange) {
        AtomicBoolean cancelled = new AtomicBoolean();
        final long generation, identityEpoch;
        final String token, actor;
        final boolean expired;
        synchronized (sessions) {
            generation = sessions.generation(); identityEpoch = sessions.identityEpoch();
            token = authenticated ? sessions.token() : null; actor = sessions.userId();
            expired = authenticated && sessions.accessExpiresAtMillis() <= System.currentTimeMillis();
        }
        Future<?> future = this.io.submit(() -> {
            Object data = null;
            ApiFailure error = null;
            try {
                if (authenticated && token == null) {
                    throw new ApiFailure("AUTH_REQUIRED");
                }
                try {
                    // A cold start can issue several requests before the socket is ready.
                    // Reuse the same single-flight refresh path as a server-reported expiry.
                    if (expired) throw new ApiFailure("TOKEN_EXPIRED", 401, null, null);
                    data = exchange.run(token);
                }
                catch (ApiFailure failure) {
                    if (authenticated && failure.status == 401 && failure.code.equals("TOKEN_EXPIRED")) {
                        if (!Objects.equals(actor, this.sessions.userId()) || identityEpoch != sessions.identityEpoch()) {
                            throw new ApiFailure("SESSION_REVOKED");
                        }
                        String renewed;
                        CompletableFuture<String> pending = null;
                        synchronized (sessions) {
                            if (identityEpoch != sessions.identityEpoch()) throw new ApiFailure("SESSION_REVOKED");
                            if (sessions.generation() != generation) {
                                renewed = sessions.token();
                                if (Objects.equals(renewed, token) || renewed == null) throw new ApiFailure("SESSION_REVOKED");
                            } else {
                                renewed = null;
                            }
                        }
                        if (renewed == null) pending = refreshToken(generation, identityEpoch);
                        if (pending != null) renewed = pending.get();
                        if (identityEpoch != sessions.identityEpoch()) throw new ApiFailure("SESSION_REVOKED");
                        try { data = exchange.run(renewed); }
                        catch (ApiFailure retryFailure) {
                            synchronized (sessions) {
                                if (retryFailure.status == 401 && identityEpoch == sessions.identityEpoch()
                                        && Objects.equals(renewed, sessions.token())) {
                                    try { sessions.clear(); } catch (RuntimeException ignored) { }
                                }
                            }
                            throw retryFailure;
                        }
                    } else {
                        if (!authenticated || failure.status != 401 || this.sessions.generation() != generation) throw failure;
                        synchronized (sessions) {
                            if (sessions.generation() == generation) {
                                try { sessions.clear(); } catch (RuntimeException ignored) { }
                            }
                        }
                        throw failure;
                    }
                }
                if (authenticated && (!Objects.equals(actor, this.sessions.userId()) || identityEpoch != sessions.identityEpoch() || this.sessions.token() == null)) {
                    throw new ApiFailure("SESSION_REVOKED");
                }
            }
            catch (Exception failure) {
                Throwable throwable = failure instanceof ExecutionException ? failure.getCause() : failure;
                error = throwable instanceof ApiFailure ? (ApiFailure)throwable : new ApiFailure(throwable instanceof SocketTimeoutException ? "TIMEOUT" : (throwable instanceof IOException ? "OFFLINE" : "INVALID_RESPONSE"));
            }
            Object result = data;
            ApiFailure apiFailure = error;
            this.delivery.execute(() -> {
                if (!cancelled.get() && !closed.get()) {
                    if (authenticated && identityEpoch != sessions.identityEpoch()) {
                        callback.complete(null, new ApiFailure("SESSION_REVOKED"));
                    } else {
                        callback.complete(result, apiFailure);
                    }
                }
            });
        });
        return () -> {
            cancelled.set(true);
            future.cancel(true);
        };
    }

    private CompletableFuture<String> refreshToken(long expectedGeneration, long expectedIdentity) {
        final SingleFlight<String> flight;
        // Socket and HTTP refresh must use the same lock order, including during logout.
        synchronized (sessions) {
            if (sessions.identityEpoch() != expectedIdentity) {
                CompletableFuture<String> stale = new CompletableFuture<>();
                stale.completeExceptionally(new ApiFailure("SESSION_REVOKED")); return stale;
            }
            if (refreshIdentity != expectedIdentity) {
                refresh = new SingleFlight<>(); refreshIdentity = expectedIdentity;
            }
            flight = refresh;
        }
        return flight.run(this.refreshIo, () -> {
            final long epoch;
            final String token;
            synchronized (sessions) {
                if (sessions.identityEpoch() != expectedIdentity) throw new ApiFailure("SESSION_REVOKED");
                epoch = sessions.generation();
                if (epoch != expectedGeneration) {
                    if (sessions.token() == null) throw new ApiFailure("SESSION_REVOKED");
                    return sessions.token();
                }
                token = sessions.refreshToken();
                if (token == null) throw new ApiFailure("AUTH_REQUIRED");
            }
            try {
                JSONObject result = (JSONObject)this.exchange("POST", "auth/refresh", new JSONObject().put("refreshToken", (Object)token), null, false);
                if (!this.sessions.replaceRefresh(epoch, expectedIdentity, result)) {
                    throw new ApiFailure("SESSION_REVOKED");
                }
                return this.sessions.token();
            }
            catch (ApiFailure error) {
                if (error.status == 401 && this.sessions.generation() == epoch) {
                    synchronized (sessions) {
                        if (sessions.generation() == epoch) sessions.clear();
                    }
                }
                throw error;
            }
        });
    }

    public Api.Task refreshOnce(Api.Callback callback) {
        AtomicBoolean cancelled = new AtomicBoolean();
        final long generation, identity;
        synchronized (sessions) { generation = sessions.generation(); identity = sessions.identityEpoch(); }
        this.refreshToken(generation, identity).whenComplete((token, error) -> this.delivery.execute(() -> {
            if (cancelled.get() || closed.get()) {
                return;
            }
            Throwable cause = error instanceof CompletionException ? error.getCause() : error;
            if (identity != sessions.identityEpoch()) { callback.complete(null, new ApiFailure("SESSION_REVOKED")); return; }
            callback.complete(error == null ? token : null, cause == null ? null : (cause instanceof ApiFailure ? (ApiFailure)cause : new ApiFailure("OFFLINE")));
        }));
        return () -> cancelled.set(true);
    }

    private Object exchange(String method, String path, JSONObject body, String token, boolean raw) throws Exception {
        URI target;
        try { target = this.base.resolve(path); }
        catch (IllegalArgumentException invalid) { throw new ApiFailure("INVALID_REQUEST"); }
        if (!target.getScheme().equals(this.base.getScheme()) || !target.getAuthority().equals(this.base.getAuthority()) || !target.getPath().startsWith(this.base.getPath()) || path.startsWith("/") || target.getPath().contains("..") || target.getPath().contains("\\") || target.getRawPath().matches("(?i).*(%2e|%2f|%5c).*") || target.getFragment() != null) {
            throw new ApiFailure("INVALID_REQUEST");
        }
        HttpsURLConnection connection = connections.open(target);
        String operation = "GET".equals(method) && target.getPath().endsWith("/messages")
                ? "chat_history" : "api";
        int status = 0;
        try {
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(12000);
            connection.setReadTimeout(15000);
            connection.setRequestMethod(method);
            connection.setRequestProperty("Accept", "application/json");
            if (token != null) {
                connection.setRequestProperty("Authorization", "Bearer " + token);
            }
            // Android's URLConnection can add a form content type to an empty DELETE.
            // Send an explicit JSON object so the API's JSON parser can handle it.
            if (body == null && "DELETE".equals(method)) body = new JSONObject();
            if (body != null) {
                byte[] bytes = body.toString().getBytes(StandardCharsets.UTF_8);
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                connection.setFixedLengthStreamingMode(bytes.length);
                try (OutputStream out = connection.getOutputStream();){
                    out.write(bytes);
                }
            }
            status = connection.getResponseCode();
            return readJson(connection, raw, status, operation);

        }
        catch (Exception failure) {
            if (ConnectionDiagnostics.enabled()) {
                String prefix = operation + (status > 0 ? " http=" + status : "");
                if (failure instanceof ApiFailure) {
                    ApiFailure api = (ApiFailure) failure;
                    ConnectionDiagnostics.log(prefix + " server=" + ConnectionDiagnostics.serverCode(api.code));
                } else {
                    ConnectionDiagnostics.log(prefix + " cause=" + ConnectionDiagnostics.cause(failure));
                }
            }
            throw failure;
        }
        finally {
            connection.disconnect();
        }
    }

    private Object readJson(HttpsURLConnection connection, boolean raw) throws Exception {
        return readJson(connection, raw, connection.getResponseCode(), "api");
    }

    private Object readJson(HttpsURLConnection connection, boolean raw, int status, String operation) throws Exception {
        InputStream stream = status >= 400 ? connection.getErrorStream() : connection.getInputStream();
        if (stream == null) {
            throw new ApiFailure("INVALID_RESPONSE", status, null, null);
        }
        String content = connection.getContentType();
        if (content == null || !content.toLowerCase(Locale.ROOT).contains("application/json")) {
            throw new ApiFailure("INVALID_RESPONSE");
        }
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        try (InputStream in = stream;){
            int n;
            byte[] chunk = new byte[8192];
            while ((n = in.read(chunk)) != -1) {
                if (buffer.size() + n > 0x200000) {
                    throw new ApiFailure("INVALID_RESPONSE");
                }
                buffer.write(chunk, 0, n);
            }
        }
        JSONObject envelope = new JSONObject(buffer.toString("UTF-8"));
        envelope.getString("requestId");
        if (raw && (status < 200 || status >= 300)) {
            JSONObject issue = envelope.getJSONObject("error");
            if (status == 401) throw new ApiFailure(issue.getString("code"), status, issue.optJSONObject("fields") == null ? null : issue.getJSONObject("fields").toString(), connection.getHeaderField("Retry-After"), issue.optString("message", null));
            ConnectionDiagnostics.log(operation + " http=" + status + " server="
                    + ConnectionDiagnostics.serverCode(issue.optString("code")));
            return response(connection, status, envelope);
        }
        if (status < 200 || status >= 300) {
            JSONObject error = envelope.getJSONObject("error");
            throw new ApiFailure(error.getString("code"), status, error.optJSONObject("fields") == null ? null : error.getJSONObject("fields").toString(), connection.getHeaderField("Retry-After"), error.optString("message", null));
        }
        if (!envelope.has("data")) {
            throw new ApiFailure("INVALID_RESPONSE");
        }
        Object object = envelope.isNull("data") ? null : envelope.get("data");
        return raw ? response(connection, status, envelope) : object;
    }

    /** A captured identity; this object never rebinds itself after logout or account switch. */
    public AttachmentUploadClient attachmentUploads() {
        return new AttachmentUploadClient(this, sessionIdentity());
    }

    public AttachmentDownloadClient attachmentDownloads() {
        return new AttachmentDownloadClient(this, sessionIdentity());
    }

    Api.Task downloadAttachment(long identity, AttachmentDownloadClient.Request request,
            java.util.function.LongConsumer progress, Api.Callback callback) {
        return downloadAttachment(identity, request, progress, callback, null);
    }

    private Api.Task downloadAttachment(long identity, AttachmentDownloadClient.Request request,
            java.util.function.LongConsumer progress, Api.Callback callback, AvatarDecoder avatar) {
        AttachmentUploadClient.Attempt attempt = new AttachmentUploadClient.Attempt(
                () -> !closed.get() && identity == sessions.identityEpoch() && sessions.token() != null);
        attempt.onFinish = () -> { sessions.removeCleanup(attempt); transfers.remove(attempt); };
        Api.Task task;
        synchronized (sessions) {
            if (closed.get() || identity != sessions.identityEpoch() || sessions.token() == null) {
                task = null;
            } else {
                task = requestInternal(true, (data, failure) -> {
                    attempt.finish();
                    callback.complete(data, failure);
                }, token -> {
                    attempt.check();
                    HttpsURLConnection connection = connections.open(
                            base.resolve("attachments/" + request.attachmentId + "/content"));
                    try {
                        attempt.install(connection);
                        connection.setInstanceFollowRedirects(false);
                        connection.setConnectTimeout(12000);
                        connection.setReadTimeout(15000);
                        connection.setRequestMethod("GET");
                        connection.setRequestProperty("Authorization", "Bearer " + token);
                        connection.setRequestProperty("Accept", avatar == null ? request.mimeType : "image/png, image/jpeg");
                        connection.setRequestProperty("Accept-Encoding", "identity");
                        int status = connection.getResponseCode();
                        if (status >= 400) return readJson(connection, false);
                        if (status != 200) throw new ApiFailure("INVALID_RESPONSE", status, null, null);
                        String mime = connection.getContentType();
                        String encoding = connection.getHeaderField("Content-Encoding");
                        String actualMime = mime == null ? "" : mime.split(";", 2)[0].trim().toLowerCase(Locale.ROOT);
                        boolean allowedMime = avatar == null ? request.mimeType.equalsIgnoreCase(actualMime)
                                : "image/png".equals(actualMime) || "image/jpeg".equals(actualMime);
                        if (!allowedMime || (encoding != null && !"identity".equalsIgnoreCase(encoding))) {
                            throw new ApiFailure("INVALID_RESPONSE");
                        }
                        String length = connection.getHeaderField("Content-Length");
                        if (length != null && (!length.matches("[0-9]+")
                                || (avatar == null ? Long.parseLong(length) != request.sizeBytes
                                        : Long.parseLong(length) > request.sizeBytes))) {
                            throw new ApiFailure("INVALID_RESPONSE");
                        }
                        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                        try (InputStream in = connection.getInputStream()) {
                            attempt.install(in);
                            byte[] buffer = new byte[8192];
                            while (true) {
                                attempt.check();
                                int count = in.read(buffer);
                                if (count == -1) break;
                                attempt.check();
                                if ((long) bytes.size() + count > request.sizeBytes) throw new ApiFailure("INVALID_RESPONSE");
                                bytes.write(buffer, 0, count);
                                progress.accept(bytes.size());
                            }
                        }
                        attempt.check();
                        if ((avatar == null && bytes.size() != request.sizeBytes)
                                || (length != null && bytes.size() != Long.parseLong(length)))
                            throw new ApiFailure("INVALID_RESPONSE");
                        Object result = avatar == null ? bytes.toByteArray() : avatar.decode(bytes.toByteArray());
                        attempt.check();
                        return result;
                    } finally {
                        attempt.release();
                        connection.disconnect();
                    }
                });
                sessions.addCleanup(attempt);
                transfers.add(attempt);
            }
        }
        if (task == null) {
            callback.complete(null, new ApiFailure("SESSION_REVOKED"));
            return () -> { };
        }
        attempt.afterRegistration();
        Api.Task pending = task;
        return () -> { pending.cancel(); attempt.run(); };
    }

    Api.Task uploadAttachment(long identity, AttachmentUploadClient.Request request,
            AttachmentUploadClient.Source source, java.util.function.LongConsumer progress, Api.Callback callback) {
        AttachmentUploadClient.Attempt attempt = new AttachmentUploadClient.Attempt(
                () -> !closed.get() && identity == sessions.identityEpoch() && sessions.token() != null);
        attempt.onFinish = () -> { sessions.removeCleanup(attempt); transfers.remove(attempt); };
        Api.Task task;
        synchronized (sessions) {
            if (closed.get() || identity != sessions.identityEpoch() || sessions.token() == null) {
                task = null;
            } else {
                task = requestInternal(true, (data, failure) -> {
                    attempt.finish();
                    callback.complete(data, failure);
                }, token -> {
                    attempt.check();
                    HttpsURLConnection connection = connections.open(base.resolve("attachments"));
                    try {
                        attempt.install(connection);
                        connection.setInstanceFollowRedirects(false);
                        connection.setConnectTimeout(12000);
                        connection.setReadTimeout(15000);
                        connection.setRequestMethod("POST");
                        connection.setDoOutput(true);
                        connection.setRequestProperty("Authorization", "Bearer " + token);
                        connection.setRequestProperty("Accept", "application/json");
                        String boundary = "attachment" + UUID.randomUUID();
                        connection.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + boundary);
                        byte[] head = request.head(boundary);
                        byte[] tail = ("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8);
                        connection.setFixedLengthStreamingMode(head.length + request.sizeBytes + tail.length);
                        try (OutputStream out = connection.getOutputStream()) {
                            attempt.install(out);
                            out.write(head);
                            try (InputStream in = source.open()) {
                                attempt.install(in);
                                byte[] buffer = new byte[8192];
                                long sent = 0;
                                while (true) {
                                    attempt.check();
                                    int count = in.read(buffer);
                                    if (count == -1) break;
                                    attempt.check();
                                    if (sent + count > request.sizeBytes) throw new ApiFailure("INVALID_REQUEST");
                                    out.write(buffer, 0, count);
                                    sent += count;
                                    progress.accept(sent);
                                }
                                if (sent != request.sizeBytes) throw new ApiFailure("INVALID_REQUEST");
                            }
                            attempt.check();
                            out.write(tail);
                        }
                        attempt.check();
                        return readJson(connection, false);
                    } finally {
                        attempt.release();
                        connection.disconnect();
                    }
                });
                sessions.addCleanup(attempt);
                transfers.add(attempt);
            }
        }
        if (task == null) {
            callback.complete(null, new ApiFailure("SESSION_REVOKED"));
            return () -> { };
        }
        attempt.afterRegistration();
        Api.Task pending = task;
        return () -> { pending.cancel(); attempt.run(); };
    }

    private final java.util.Set<AttachmentUploadClient.Attempt> transfers = java.util.concurrent.ConcurrentHashMap.newKeySet();

    private static HttpTransport.Response response(HttpsURLConnection connection, int status, JSONObject envelope) {
        java.util.Map<String, String> headers = new java.util.HashMap<>();
        connection.getHeaderFields().forEach((name, values) -> {
            if (name != null && values != null) headers.put(name, String.join(", ", values));
        });
        return new HttpTransport.Response(status, envelope.toString(), headers);
    }

    public Api.Task uploadAvatar(Context context, Uri uri, Api.Callback callback) {
        return uploadImage(context, uri, null, callback);
    }

    /** The server checks MANAGE permission before accepting a group avatar. */
    public Api.Task uploadGroupAvatar(Context context, Uri uri, String conversationId, Api.Callback callback) {
        if (conversationId == null || !UUID.fromString(conversationId).toString().equalsIgnoreCase(conversationId))
            throw new IllegalArgumentException("Conversation id");
        return uploadImage(context, uri, conversationId, callback);
    }

    private Api.Task uploadImage(Context context, Uri uri, String conversationId, Api.Callback callback) {
        Context application = context.getApplicationContext();
        synchronized (sessions) {
            return avatars.start(sessions, attachmentUploads(), conversationId,
                    () -> application.getContentResolver().openInputStream(uri), io, delivery, callback);
        }
    }

    public Api.Task loadAvatar(String attachmentId, Api.Callback callback) {
        return loadAvatar(attachmentId, HttpApi::decodeAvatar, callback);
    }

    interface AvatarDecoder { Object decode(byte[] bytes) throws ApiFailure; }

    // Package seam keeps real HTTP/refresh/cancellation testable without Android bitmap stubs.
    Api.Task loadAvatar(String attachmentId, AvatarDecoder decoder, Api.Callback callback) {
        // Avatars have no caller-supplied metadata: this is a ceiling, not an exact body size.
        // The private download mode accepts only PNG/JPEG and validates any declared length.
        return downloadAttachment(sessionIdentity(),
                new AttachmentDownloadClient.Request(attachmentId, "image/png", 10L * 1024 * 1024),
                ignored -> { }, callback, decoder);
    }

    private static Bitmap decodeAvatar(byte[] encoded) throws ApiFailure {
        // ImageDecoder applies EXIF rotation and mirroring before centerCrop.
        try {
            return ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(encoded)),
                    (decoder, info, source) -> {
                        int width = info.getSize().getWidth(), height = info.getSize().getHeight();
                        int longest = Math.max(width, height);
                        if (longest > 256) decoder.setTargetSize(
                                Math.max(1, (int) (256L * width / longest)),
                                Math.max(1, (int) (256L * height / longest)));
                        decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                    });
        } catch (IOException | IllegalArgumentException invalid) {
            throw new ApiFailure("INVALID_RESPONSE");
        }
    }

    @Override
    public void close() {
        synchronized (sessions) { closed.set(true); }
        avatars.close();
        transfers.forEach(AttachmentUploadClient.Attempt::run);
        transfers.forEach(AttachmentUploadClient.Attempt::finish);
        this.io.shutdownNow();
        this.refreshIo.shutdownNow();
    }
}

