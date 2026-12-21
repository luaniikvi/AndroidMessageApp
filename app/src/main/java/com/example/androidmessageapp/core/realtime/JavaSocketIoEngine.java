package com.example.androidmessageapp.core.realtime;

import com.example.androidmessageapp.BuildConfig;
import com.example.androidmessageapp.core.network.ConnectionDiagnostics;
import io.socket.client.AckWithTimeout;
import io.socket.client.IO;
import io.socket.client.Socket;
import io.socket.thread.EventThread;
import java.net.URI;
import java.util.HashMap;
import java.util.function.Consumer;
import org.json.JSONObject;

/** Socket.IO's standard HTTPS and hostname verification remain enabled. */
final class JavaSocketIoEngine implements SocketIoConnection.Engine {
    private final Socket socket;
    private final HashMap<String, String> auth = new HashMap<>();

    JavaSocketIoEngine(URI namespace, String accessToken) {
        auth.put("accessToken", accessToken);
        IO.Options options = IO.Options.builder()
                .setAuth(auth)
                .setForceNew(true).setTimeout(10_000)
                .setReconnection(true).setReconnectionDelay(1_000)
                .setReconnectionDelayMax(30_000).setRandomizationFactor(0.5).build();
        // The local instrumentation server uses an ephemeral certificate. Its tests
        // supply both verified factories via IO defaults before opening the socket.
        boolean localHarness = BuildConfig.DEBUG && "localhost".equals(namespace.getHost())
                && namespace.getPort() == 31443;
        if (!localHarness) {
            options.callFactory = ConnectionDiagnostics.enabled() ? DiagnosticTransport.POLLING : DiagnosticTransport.WEBSOCKET;
            options.webSocketFactory = (request, listener) -> DiagnosticTransport.WEBSOCKET
                    .newWebSocket(request, new DiagnosticTransport(listener));
        }
        socket = IO.socket(namespace, options);
    }

    @Override public void start(Events events) {
        socket.on(Socket.EVENT_CONNECT, args -> events.connected());
        socket.on(Socket.EVENT_DISCONNECT, args -> {
            ConnectionDiagnostics.log("socket.io disconnect cause=" + disconnectReason(args));
            events.disconnected(disconnectCode(args));
        });
        socket.on(Socket.EVENT_CONNECT_ERROR, args -> {
            String code = connectionError(args);
            Object detail = args.length == 0 ? null : args[0];
            ConnectionDiagnostics.log("socket.io connect_error " + (detail instanceof Throwable
                    ? "cause=" + ConnectionDiagnostics.cause((Throwable) detail)
                    : "server=" + ConnectionDiagnostics.serverCode(code)));
            events.disconnected(code);
        });
        for (String name : new String[]{"message.created", "message.recalled", "message.reactionChanged",
                "message.pinChanged", "receipt.updated", "typing.changed", "presence.changed",
                "conversation.updated", "membership.changed", "poll.updated", "call.invited",
                "call.updated", "call.signal", "session.revoked"}) {
            socket.on(name, args -> events.event(name, args.length == 1 ? args[0] : null));
        }
        socket.connect();
    }

    static String disconnectReason(Object[] args) {
        if (args == null || args.length == 0 || !(args[0] instanceof String)) return "UNKNOWN";
        switch ((String) args[0]) {
            case "io server disconnect": return "SERVER_DISCONNECT";
            case "io client disconnect": return "CLIENT_DISCONNECT";
            case "transport close": return "TRANSPORT_CLOSE";
            case "transport error": return "TRANSPORT_ERROR";
            case "ping timeout": return "PING_TIMEOUT";
            case "parse error": return "PARSE_ERROR";
            case "forced close": return "FORCED_CLOSE";
            default: return "UNKNOWN";
        }
    }

    /** The library destroys the socket on a server DISCONNECT and never reconnects it, so the
     * server-initiated reason must reach the session coordinator to drive a bounded reauth. */
    static String disconnectCode(Object[] args) {
        if (args == null || args.length != 1 || !(args[0] instanceof String))
            return "DISCONNECTED";
        String reason = (String) args[0];
        if ("io server disconnect".equals(reason)) return "SERVER_DISCONNECT";
        if ("transport close".equals(reason) || "transport error".equals(reason)
                || "ping timeout".equals(reason) || "parse error".equals(reason)
                || "forced close".equals(reason)) return "TRANSPORT_FAILURE";
        return "DISCONNECTED";
    }

    static String connectionError(Object[] args) {
        if (args != null && args.length == 1 && args[0] instanceof JSONObject) {
            JSONObject data = ((JSONObject) args[0]).optJSONObject("data");
            Object value = data == null ? null : data.opt("code");
            if (value instanceof String && ((String) value).matches("[A-Z][A-Z0-9_]{0,63}"))
                return (String) value;
        }
        return "TRANSPORT_FAILURE";
    }

    @Override public void emit(String name, JSONObject body, Consumer<Object[]> ack, Consumer<String> failure) {
        // Check and emit on Socket.IO's own event thread. Otherwise it can buffer a typing/call
        // command between our online check and its disconnect, then replay it after reconnect.
        EventThread.exec(() -> {
            if (!socket.connected()) { failure.accept("DISCONNECTED"); return; }
            // Socket.IO reuses this map for subsequent handshakes on its event thread.
            if ("auth.refresh".equals(name)) auth.put("accessToken", body.optString("accessToken"));
            socket.emit(name, body, new AckWithTimeout(10_000) {
                public void onSuccess(Object... values) { ack.accept(values); }
                // The outer connection owns callback timeouts. This native timeout also removes
                // the library's ACK entry when the peer never replies, bounding retained state.
                public void onTimeout() { }
            });
        });
    }

    @Override public void close() { socket.off(); socket.disconnect(); }
}
