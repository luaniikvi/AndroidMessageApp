package com.example.androidmessageapp.foundation.contracts;

/** N3 supplies asynchronous HTTP, Bearer auth, HTTPS and single-flight TOKEN_EXPIRED refresh. */
public interface HttpTransport {
    enum SessionPolicy { AUTHENTICATED }
    Subscription execute(Request request, SessionPolicy policy, Callback<Response> callback);
    /** Additive typed boundary; existing transport implementations remain source-compatible. */
    default Subscription executeTyped(Request request, SessionPolicy policy, TransportCallback callback) {
        java.util.Objects.requireNonNull(callback, "callback");
        return execute(request, policy, new Callback<Response>() {
            @Override public void onSuccess(Response response) { callback.onSuccess(response); }
            @Override public void onError(ApiError error) {
                if (error.httpStatus == 0) callback.onTransportError(TransportError.fromApiError(error));
                else callback.onApiError(error);
            }
        });
    }
    interface TransportCallback {
        void onSuccess(Response response);
        void onApiError(ApiError error);
        void onTransportError(TransportError error);
    }

    final class Request {
        public final String method;
        public final String path;
        public final String jsonBody;
        public Request(String method, String path, String jsonBody) {
            if (!path.startsWith("/api/v1/")) throw new IllegalArgumentException("API path");
            this.method = method; this.path = path; this.jsonBody = jsonBody;
        }
    }
    final class Response {
        public final int statusCode;
        public final String body;
        public final java.util.Map<String, String> headers;
        public Response(int statusCode, String body) { this(statusCode, body, java.util.Collections.emptyMap()); }
        public Response(int statusCode, String body, java.util.Map<String, String> headers) { this.statusCode = statusCode; this.body = body; this.headers = java.util.Collections.unmodifiableMap(new java.util.HashMap<>(headers)); }
    }
}
