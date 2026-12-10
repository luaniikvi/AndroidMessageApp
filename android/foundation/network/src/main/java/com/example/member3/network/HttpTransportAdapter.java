package com.example.member3.network;

import com.example.androidmessageapp.foundation.contracts.*;
import org.json.JSONObject;

/** Shares HttpApi's authentication, refresh and cancellation pipeline with feature consumers. */
public final class HttpTransportAdapter implements HttpTransport {
    private final HttpApi api;
    public HttpTransportAdapter(HttpApi api) { this.api = java.util.Objects.requireNonNull(api); }

    @Override public Subscription execute(Request request, SessionPolicy policy, Callback<Response> callback) {
        java.util.Objects.requireNonNull(policy);
        JSONObject body;
        try { body = request.jsonBody == null ? null : new JSONObject(request.jsonBody); }
        catch (Exception invalid) { callback.onError(new ApiError("INVALID_REQUEST", 0, null)); return Subscription.NONE; }
        Api.Task task = api.requestResponse(request.method, request.path.substring("/api/v1/".length()), body,
                (data, error) -> {
                    if (error == null) callback.onSuccess((Response) data);
                    else callback.onError(error(error));
                });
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
