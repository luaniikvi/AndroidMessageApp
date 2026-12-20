package com.example.androidmessageapp.core.realtime;

import com.example.androidmessageapp.core.network.ConnectionDiagnostics;
import java.io.IOException;
import java.util.concurrent.TimeUnit;
import okhttp3.OkHttpClient;
import okhttp3.Response;
import okhttp3.WebSocket;
import okhttp3.WebSocketListener;
import okio.ByteString;

/** Match Engine.IO's default timeout. Complete peer closes even when logging is disabled. */
final class DiagnosticTransport extends WebSocketListener {
    static final OkHttpClient WEBSOCKET = new OkHttpClient.Builder()
            .readTimeout(1, TimeUnit.MINUTES).build();
    static final OkHttpClient POLLING = WEBSOCKET.newBuilder()
            .addInterceptor(chain -> {
                try {
                    Response response = chain.proceed(chain.request());
                    if (!response.isSuccessful()) ConnectionDiagnostics.log("polling http=" + response.code());
                    return response;
                } catch (IOException error) {
                    if (!chain.call().isCanceled())
                        ConnectionDiagnostics.log("polling cause=" + ConnectionDiagnostics.cause(error));
                    throw error;
                }
            }).build();

    private final WebSocketListener delegate;
    DiagnosticTransport(WebSocketListener delegate) { this.delegate = delegate; }

    @Override public void onOpen(WebSocket socket, Response response) { delegate.onOpen(socket, response); }
    @Override public void onMessage(WebSocket socket, String text) { delegate.onMessage(socket, text); }
    @Override public void onMessage(WebSocket socket, ByteString bytes) { delegate.onMessage(socket, bytes); }
    @Override public void onClosing(WebSocket socket, int code, String reason) {
        ConnectionDiagnostics.log("websocket peer_close code=" + code);
        delegate.onClosing(socket, code, reason);
        // Engine.IO 2.1.0 observes only onClosed. OkHttp needs our close frame first,
        // otherwise the session can remain apparently connected until ping timeout.
        socket.close(1000, null);
    }
    @Override public void onClosed(WebSocket socket, int code, String reason) {
        delegate.onClosed(socket, code, reason);
    }
    @Override public void onFailure(WebSocket socket, Throwable error, Response response) {
        ConnectionDiagnostics.log("websocket failure cause=" + ConnectionDiagnostics.cause(error)
                + (response == null ? "" : " http=" + response.code()));
        delegate.onFailure(socket, error, response);
    }
}
