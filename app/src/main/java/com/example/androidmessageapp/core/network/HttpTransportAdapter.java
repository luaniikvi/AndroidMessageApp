package com.example.androidmessageapp.core.network;

import com.example.androidmessageapp.core.contracts.*;
import org.json.JSONObject;

/** Shares HttpApi's authentication, refresh and cancellation pipeline with feature consumers. */
public final class HttpTransportAdapter implements HttpTransport {
    private final HttpApi api;
    private final Long identity;
    public HttpTransportAdapter(HttpApi api) { this(api, null); }
    private HttpTransportAdapter(HttpApi api, Long identity) {
        this.api = java.util.Objects.requireNonNull(api); this.identity = identity;
    }

    /** Capture once when activating a feature session; refresh preserves this binding. */
    public HttpTransportAdapter forCurrentSession() {
        return new HttpTransportAdapter(api, identity == null ? api.sessionIdentity() : identity);
    }

    @Override public Subscription execute(Request request, SessionPolicy policy, Callback<Response> callback) {
        java.util.Objects.requireNonNull(policy);
        JSONObject body;
        try { body = request.jsonBody == null ? null : new JSONObject(request.jsonBody); }
        catch (Exception invalid) { callback.onError(new ApiError("INVALID_REQUEST", 0, null)); return Subscription.NONE; }
        Api.Callback completion = (data, error) -> {
                    if (error == null) callback.onSuccess((Response) data);
                    else callback.onError(error(error));
                };
        String path = request.path.substring("/api/v1/".length());
        Api.Task task = identity == null ? api.requestResponse(request.method, path, body, completion)
                : api.requestResponse(identity, request.method, path, body, completion);
        return task::cancel;
    }

    static ApiError error(ApiFailure failure) {
        JSONObject fields = null;
        try { if (failure.fields != null) fields = new JSONObject(failure.fields); }
        catch (Exception invalid) { return new ApiError("INVALID_RESPONSE", failure.status, null); }
        long delay = 0;
        if (failure.retryAfter != null) {
            try { delay = Math.max(0, Math.multiplyExact(Long.parseLong(failure.retryAfter.trim()), 1000)); }
            catch (RuntimeException invalid) {
                try { delay = Math.max(0, java.time.Duration.between(java.time.Instant.now(),
                        java.time.ZonedDateTime.parse(failure.retryAfter, java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME).toInstant()).toMillis()); }
                catch (RuntimeException ignored) { }
            }
        }
        return new ApiError(failure.code, failure.status, fields, delay);
    }
}
