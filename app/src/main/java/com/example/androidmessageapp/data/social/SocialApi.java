package com.example.androidmessageapp.data.social;

import com.example.androidmessageapp.core.contracts.*;
import org.json.JSONObject;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;

/** Async envelope decoder; GET single-flight only. Never retries writes or refreshes tokens. */
public final class SocialApi implements AutoCloseable {
    private final HttpTransport transport;
    private final Executor worker, delivery;
    private final Map<String, Flight> reads = new HashMap<>();
    private final List<Flight> active = new ArrayList<>();
    private boolean closed;
    // One 429 must not mute reads of a different endpoint: the server keeps one budget per
    // credential, so the remaining window is learnt from whichever call exhausted it. Keying by
    // path used to let a limited conversation mute the inbox (or a presence probe) for a minute,
    // which the UI showed as "Thao tác quá nhanh" on a screen the user had not touched.
    private final Map<String, long[]> limits = new HashMap<>();
    public SocialApi(HttpTransport transport, Executor worker, Executor delivery) {
        this.transport = transport; this.worker = worker; this.delivery = delivery;
    }
    public static String query(String value) {
        try { return URLEncoder.encode(value, "UTF-8"); } catch (java.io.UnsupportedEncodingException impossible) { throw new AssertionError(impossible); }
    }
    public <T> Subscription request(String method, String path, JSONObject body, Json.Parser<T> parser, Callback<T> callback) {
        return request(method, path, body, parser, callback, true);
    }
    /** Access checks must start after the relevant invalidation, never join an older GET. */
    public <T> Subscription getFresh(String path, Json.Parser<T> parser, Callback<T> callback) {
        return request("GET", path, null, parser, callback, false);
    }
    private <T> Subscription request(String method, String path, JSONObject body, Json.Parser<T> parser, Callback<T> callback, boolean coalesceReads) {
        Pending<T> pending = new Pending<>(parser, callback);
        final String serializedBody = body == null ? null : body.toString();
        String key = coalesceReads && method.equals("GET") ? path : null;
        Flight flight;
        synchronized (this) {
            if (closed) { pending.cancelled.set(true); return Subscription.NONE; }
            long[] limit = limits.get(path);
            if (limit != null) {
                long elapsed = java.util.concurrent.TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - limit[0]);
                if (elapsed < limit[1]) {
                    long remaining = limit[1] - elapsed;
                    delivery.execute(() -> { synchronized (SocialApi.this) { if (closed || pending.cancelled.get()) return; } callback.onError(new ApiError("RATE_LIMITED", 429, null, remaining)); });
                    return () -> pending.cancelled.set(true);
                }
                limits.remove(path);
            }
            flight = key == null ? null : reads.get(key);
            if (flight != null) { flight.pending.add(pending); return () -> cancel(pending); }
            flight = new Flight(key, path); flight.pending.add(pending); active.add(flight);
            if (key != null) reads.put(key, flight);
        }
        Flight target = flight;
        executeWorker(() -> {
            synchronized (SocialApi.this) { if (closed || target.done) return; }
            Subscription request;
            try {
                request = transport.execute(new HttpTransport.Request(method, "/api/v1" + path, serializedBody),
                        HttpTransport.SessionPolicy.AUTHENTICATED, new Callback<HttpTransport.Response>() {
                    @Override public void onSuccess(HttpTransport.Response response) { finish(target, response, null); }
                    @Override public void onError(ApiError error) { finish(target, null, error); }
                });
            } catch (RuntimeException e) { finish(target, null, new ApiError("TRANSPORT_ERROR", 0, null)); return; }
            synchronized (SocialApi.this) {
                if (target.done || closed) request.close(); else target.transport = request;
            }
        });
        return () -> cancel(pending);
    }
    private synchronized void cancel(Pending<?> pending) {
        pending.cancelled.set(true);
        for (Flight flight : new ArrayList<>(active)) {
            if (!flight.pending.contains(pending)) continue;
            boolean any = false;
            for (Pending<?> item : flight.pending) if (!item.cancelled.get()) any = true;
            if (!any) { flight.done = true; active.remove(flight); if (flight.key != null) reads.remove(flight.key); flight.transport.close(); }
        }
    }
    private void finish(Flight flight, HttpTransport.Response response, ApiError failure) {
        List<Pending<?>> listeners;
        synchronized (this) {
            if (flight.done || closed) return;
            flight.done = true; active.remove(flight); if (flight.key != null) reads.remove(flight.key);
            listeners = new ArrayList<>(flight.pending);
        }
        executeWorker(() -> {
            JSONObject envelope = null;
            ApiError error = failure;
            if (error == null) {
                try {
                    envelope = new JSONObject(response.body);
                    Json.text(envelope, "requestId");
                    if (response.statusCode < 200 || response.statusCode >= 300) {
                        JSONObject e = envelope.getJSONObject("error");
                        Json.text(e, "message"); Object fields = e.get("fields");
                        long retryAfter = response.statusCode == 429 ? retryAfter(response.headers) : 0;
                        error = new ApiError(Json.text(e, "code"), response.statusCode, fields == JSONObject.NULL ? null : (JSONObject) fields, retryAfter);
                        if (retryAfter > 0) synchronized (SocialApi.this) { limits.put(flight.path, new long[]{System.nanoTime(), retryAfter}); }
                    } else envelope.get("data");
                } catch (Exception e) { error = new ApiError("INVALID_RESPONSE", response == null ? 0 : response.statusCode, null); }
            }
            for (Pending<?> pending : listeners) decode(pending, envelope, error);
        });
    }
    private <T> void decode(Pending<T> pending, JSONObject envelope, ApiError error) {
        if (pending.cancelled.get()) return;
        T result = null;
        if (error == null) {
            try {
                if (pending.parser == null) {
                    if (envelope.get("data") != JSONObject.NULL) throw new org.json.JSONException("Expected null data");
                } else result = pending.parser.parse(envelope.getJSONObject("data"));
            }
            catch (Exception e) { error = new ApiError("INVALID_RESPONSE", 0, null); }
        }
        T value = result; ApiError failure = error;
        delivery.execute(() -> {
            synchronized (SocialApi.this) { if (closed || pending.cancelled.get()) return; }
            if (failure == null) pending.callback.onSuccess(value); else pending.callback.onError(failure);
        });
    }
    private static long retryAfter(Map<String, String> headers) {
        for (Map.Entry<String, String> header : headers.entrySet()) if (header.getKey().equalsIgnoreCase("Retry-After")) {
            try { return Math.max(0, Math.multiplyExact(Long.parseLong(header.getValue().trim()), 1000)); }
            catch (RuntimeException e) {
                try { return Math.max(0, java.time.Duration.between(java.time.Instant.now(), java.time.ZonedDateTime.parse(header.getValue(), java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME).toInstant()).toMillis()); } catch (RuntimeException ignored) { return 0; }
            }
        }
        return 0;
    }
    private void executeWorker(Runnable task) {
        try { worker.execute(task); }
        catch (java.util.concurrent.RejectedExecutionException failure) {
            // Session cleanup can race a late response before decoding is queued.
            synchronized (this) { if (!closed) throw failure; }
        }
    }
    @Override public synchronized void close() {
        closed = true;
        for (Flight flight : new ArrayList<>(active)) { flight.done = true; flight.transport.close(); for (Pending<?> p : flight.pending) p.cancelled.set(true); }
        active.clear(); reads.clear(); limits.clear();
    }
    private static final class Pending<T> {
        final Json.Parser<T> parser; final Callback<T> callback; final AtomicBoolean cancelled = new AtomicBoolean();
        Pending(Json.Parser<T> parser, Callback<T> callback) { this.parser = parser; this.callback = callback; }
    }
    private static final class Flight {
        final String key, path; final List<Pending<?>> pending = new ArrayList<>();
        Subscription transport = Subscription.NONE; boolean done;
        Flight(String key, String path) { this.key = key; this.path = path; }
    }
}
