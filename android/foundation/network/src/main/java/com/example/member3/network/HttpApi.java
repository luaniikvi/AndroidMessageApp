package com.example.member3.network;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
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
import com.example.androidmessageapp.foundation.contracts.HttpTransport;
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
        synchronized (sessions) {
            generation = sessions.generation(); identityEpoch = sessions.identityEpoch();
            token = authenticated ? sessions.token() : null; actor = sessions.userId();
        }
        Future<?> future = this.io.submit(() -> {
            Object data = null;
            ApiFailure error = null;
            try {
                if (authenticated && token == null) {
                    throw new ApiFailure("AUTH_REQUIRED");
                }
                try {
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
                                        && Objects.equals(renewed, sessions.token())) sessions.clear();
                            }
                            throw retryFailure;
                        }
                    } else {
                        if (!authenticated || failure.status != 401 || this.sessions.generation() != generation) throw failure;
                        synchronized (sessions) {
                            if (sessions.generation() == generation) sessions.clear();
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

    private synchronized CompletableFuture<String> refreshToken(long expectedGeneration, long expectedIdentity) {
        if (sessions.identityEpoch() != expectedIdentity) {
            CompletableFuture<String> stale = new CompletableFuture<>();
            stale.completeExceptionally(new ApiFailure("SESSION_REVOKED")); return stale;
        }
        if (refreshIdentity != expectedIdentity) {
            refresh = new SingleFlight<>(); refreshIdentity = expectedIdentity;
        }
        return this.refresh.run(this.refreshIo, () -> {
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
        try {
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(12000);
            connection.setReadTimeout(15000);
            connection.setRequestMethod(method);
            connection.setRequestProperty("Accept", "application/json");
            if (token != null) {
                connection.setRequestProperty("Authorization", "Bearer " + token);
            }
            if (body != null) {
                byte[] bytes = body.toString().getBytes(StandardCharsets.UTF_8);
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                connection.setFixedLengthStreamingMode(bytes.length);
                try (OutputStream out = connection.getOutputStream();){
                    out.write(bytes);
                }
            }
            return readJson(connection, raw);

        }
        finally {
            connection.disconnect();
        }
    }

    private Object readJson(HttpsURLConnection connection, boolean raw) throws Exception {
        int status;
        InputStream stream;
        stream = (status = connection.getResponseCode()) >= 400 ? connection.getErrorStream() : connection.getInputStream();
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
            if (status == 401) throw new ApiFailure(issue.getString("code"), status, issue.optJSONObject("fields") == null ? null : issue.getJSONObject("fields").toString(), connection.getHeaderField("Retry-After"));
            return response(connection, status, envelope);
        }
        if (status < 200 || status >= 300) {
            JSONObject error = envelope.getJSONObject("error");
            throw new ApiFailure(error.getString("code"), status, error.optJSONObject("fields") == null ? null : error.getJSONObject("fields").toString(), connection.getHeaderField("Retry-After"));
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
                        connection.setRequestProperty("Accept", request.mimeType);
                        connection.setRequestProperty("Accept-Encoding", "identity");
                        int status = connection.getResponseCode();
                        if (status >= 400) return readJson(connection, false);
                        if (status != 200) throw new ApiFailure("INVALID_RESPONSE", status, null, null);
                        String mime = connection.getContentType();
                        String encoding = connection.getHeaderField("Content-Encoding");
                        if (mime == null || !request.mimeType.equalsIgnoreCase(mime.split(";", 2)[0].trim())
                                || (encoding != null && !"identity".equalsIgnoreCase(encoding))) {
                            throw new ApiFailure("INVALID_RESPONSE");
                        }
                        String length = connection.getHeaderField("Content-Length");
                        if (length != null && (!length.matches("[0-9]+")
                                || Long.parseLong(length) != request.sizeBytes)) {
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
                        if (bytes.size() != request.sizeBytes) throw new ApiFailure("INVALID_RESPONSE");
                        return bytes.toByteArray();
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
        AtomicBoolean cancelled = new AtomicBoolean();
        String actor = this.sessions.userId();
        long transferEpoch = sessions.identityEpoch();
        String token = this.sessions.token();
        Future<?> future = this.io.submit(() -> {
            JSONObject data = null;
            ApiFailure error = null;
            try {
                boolean jpeg;
                if (token == null) {
                    throw new ApiFailure("AUTH_REQUIRED");
                }
                ByteArrayOutputStream buffer = new ByteArrayOutputStream();
                try (InputStream in = context.getContentResolver().openInputStream(uri);){
                    int n;
                    if (in == null) {
                        throw new ApiFailure("INVALID_REQUEST");
                    }
                    byte[] chunk = new byte[8192];
                    while ((n = in.read(chunk)) != -1) {
                        if (buffer.size() + n > 0xA00000) {
                            throw new ApiFailure("FILE_TOO_LARGE");
                        }
                        buffer.write(chunk, 0, n);
                    }
                }
                byte[] bytes = buffer.toByteArray();
                boolean png = bytes.length > 8 && (bytes[0] & 0xFF) == 137 && bytes[1] == 80 && bytes[2] == 78 && bytes[3] == 71 && bytes[4] == 13 && bytes[5] == 10 && bytes[6] == 26 && bytes[7] == 10;
                jpeg = bytes.length > 3 && (bytes[0] & 0xFF) == 255 && (bytes[1] & 0xFF) == 216 && (bytes[2] & 0xFF) == 255;
                if (!png && !jpeg) {
                    throw new ApiFailure("UNSUPPORTED_FILE_TYPE");
                }
                String boundary = "member3" + UUID.randomUUID();
                HttpsURLConnection connection = (HttpsURLConnection)this.base.resolve("attachments").toURL().openConnection();
                try {
                    InputStream stream;
                    connection.setInstanceFollowRedirects(false);
                    connection.setConnectTimeout(12000);
                    connection.setReadTimeout(15000);
                    connection.setRequestMethod("POST");
                    connection.setDoOutput(true);
                    connection.setChunkedStreamingMode(8192);
                    connection.setRequestProperty("Authorization", "Bearer " + token);
                    connection.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + boundary);
                    connection.setRequestProperty("Accept", "application/json");
                    try (OutputStream out = connection.getOutputStream();){
                        String head = "--" + boundary + "\r\nContent-Disposition: form-data; name=\"purpose\"\r\n\r\nAVATAR\r\n--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"avatar." + (png ? "png" : "jpg") + "\"\r\nContent-Type: " + (png ? "image/png" : "image/jpeg") + "\r\n\r\n";
                        out.write(head.getBytes(StandardCharsets.UTF_8));
                        out.write(bytes);
                        out.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
                    }
                    int status = connection.getResponseCode();
                    stream = status >= 400 ? connection.getErrorStream() : connection.getInputStream();
                    if (stream == null) {
                        throw new ApiFailure("INVALID_RESPONSE");
                    }
                    ByteArrayOutputStream response = new ByteArrayOutputStream();
                    try (InputStream in = stream;){
                        int n;
                        byte[] chunk = new byte[4096];
                        while ((n = in.read(chunk)) != -1) {
                            if (response.size() + n > 65536) {
                                throw new ApiFailure("INVALID_RESPONSE");
                            }
                            response.write(chunk, 0, n);
                        }
                    }
                    JSONObject envelope = new JSONObject(response.toString("UTF-8"));
                    envelope.getString("requestId");
                    if (status != 201) {
                        JSONObject issue = envelope.getJSONObject("error");
                        throw new ApiFailure(issue.getString("code"), status, null, connection.getHeaderField("Retry-After"));
                    }
                    data = envelope.getJSONObject("data");
                }
                finally {
                    connection.disconnect();
                }
                if (!Objects.equals(actor, this.sessions.userId()) || transferEpoch != sessions.identityEpoch()) {
                    throw new ApiFailure("SESSION_REVOKED");
                }
            }
            catch (Exception e) {
                error = e instanceof ApiFailure ? (ApiFailure)e : new ApiFailure(e instanceof IOException ? "OFFLINE" : "INVALID_RESPONSE");
            }
            JSONObject result = data;
            ApiFailure issue = error;
            this.delivery.execute(() -> {
                if (!cancelled.get() && !closed.get()) {
                    callback.complete(transferEpoch == sessions.identityEpoch() ? result : null,
                            transferEpoch == sessions.identityEpoch() ? issue : new ApiFailure("SESSION_REVOKED"));
                }
            });
        });
        return () -> {
            cancelled.set(true);
            future.cancel(true);
        };
    }

    public Api.Task loadAvatar(String attachmentId, Api.Callback callback) {
        if (!UUID.fromString(attachmentId).toString().equalsIgnoreCase(attachmentId)) {
            throw new IllegalArgumentException();
        }
        AtomicBoolean cancelled = new AtomicBoolean();
        String actor = this.sessions.userId();
        long transferEpoch = sessions.identityEpoch();
        String token = this.sessions.token();
        Future<?> future = this.io.submit(() -> {
            Bitmap data = null;
            ApiFailure failure = null;
            try {
                if (token == null) {
                    throw new ApiFailure("AUTH_REQUIRED");
                }
                HttpsURLConnection connection = (HttpsURLConnection)this.base.resolve("attachments/" + attachmentId + "/content").toURL().openConnection();
                try {
                    connection.setInstanceFollowRedirects(false);
                    connection.setConnectTimeout(12000);
                    connection.setReadTimeout(15000);
                    connection.setRequestProperty("Authorization", "Bearer " + token);
                    if (connection.getResponseCode() != 200) {
                        throw new ApiFailure("ACCESS_DENIED");
                    }
                    String mime = connection.getContentType();
                    if (mime == null || !mime.startsWith("image/png") && !mime.startsWith("image/jpeg")) {
                        throw new ApiFailure("UNSUPPORTED_FILE_TYPE");
                    }
                    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                    try (InputStream in = connection.getInputStream();){
                        int n;
                        byte[] chunk = new byte[8192];
                        while ((n = in.read(chunk)) != -1) {
                            if (bytes.size() + n > 0xA00000) {
                                throw new ApiFailure("FILE_TOO_LARGE");
                            }
                            bytes.write(chunk, 0, n);
                        }
                    }
                    byte[] encoded = bytes.toByteArray();
                    BitmapFactory.Options options = new BitmapFactory.Options();
                    options.inJustDecodeBounds = true;
                    BitmapFactory.decodeByteArray((byte[])encoded, (int)0, (int)encoded.length, (BitmapFactory.Options)options);
                    if (options.outWidth < 1 || options.outHeight < 1) {
                        throw new ApiFailure("INVALID_RESPONSE");
                    }
                    options.inSampleSize = 1;
                    while (options.outWidth / options.inSampleSize > 256 || options.outHeight / options.inSampleSize > 256) {
                        options.inSampleSize *= 2;
                    }
                    options.inJustDecodeBounds = false;
                    data = BitmapFactory.decodeByteArray((byte[])encoded, (int)0, (int)encoded.length, (BitmapFactory.Options)options);
                    if (data == null) {
                        throw new ApiFailure("INVALID_RESPONSE");
                    }
                }
                finally {
                    connection.disconnect();
                }
                if (!Objects.equals(actor, this.sessions.userId()) || transferEpoch != sessions.identityEpoch()) {
                    throw new ApiFailure("SESSION_REVOKED");
                }
            }
            catch (Exception e) {
                failure = e instanceof ApiFailure ? (ApiFailure)e : new ApiFailure("OFFLINE");
            }
            Bitmap result = data;
            ApiFailure error = failure;
            this.delivery.execute(() -> {
                if (!cancelled.get() && !closed.get()) {
                    callback.complete(transferEpoch == sessions.identityEpoch() ? result : null,
                            transferEpoch == sessions.identityEpoch() ? error : new ApiFailure("SESSION_REVOKED"));
                }
            });
        });
        return () -> {
            cancelled.set(true);
            future.cancel(true);
        };
    }

    @Override
    public void close() {
        synchronized (sessions) { closed.set(true); }
        transfers.forEach(AttachmentUploadClient.Attempt::run);
        transfers.forEach(AttachmentUploadClient.Attempt::finish);
        this.io.shutdownNow();
        this.refreshIo.shutdownNow();
    }
}

