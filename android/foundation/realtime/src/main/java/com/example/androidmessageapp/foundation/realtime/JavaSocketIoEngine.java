package com.example.androidmessageapp.foundation.realtime;

import io.socket.client.AckWithTimeout;
import io.socket.client.IO;
import io.socket.client.Socket;
import io.socket.thread.EventThread;
import java.net.URI;
import java.util.Collections;
import java.util.function.Consumer;
import org.json.JSONObject;

/** Socket.IO's standard HTTPS and hostname verification remain enabled. No global IO defaults. */
final class JavaSocketIoEngine implements SocketIoConnection.Engine {
    private final Socket socket;

    JavaSocketIoEngine(URI namespace, String accessToken) {
        IO.Options options = IO.Options.builder()
                .setAuth(Collections.singletonMap("accessToken", accessToken))
                .setForceNew(true).setTimeout(10_000)
                .setReconnection(true).setReconnectionDelay(1_000)
                .setReconnectionDelayMax(30_000).setRandomizationFactor(0.5).build();
        socket = IO.socket(namespace, options);
    }

    @Override public void start(Events events) {
        socket.on(Socket.EVENT_CONNECT, args -> events.connected());
        socket.on(Socket.EVENT_DISCONNECT, args -> events.disconnected("DISCONNECTED"));
        socket.on(Socket.EVENT_CONNECT_ERROR, args -> events.disconnected(connectionError(args)));
        for (String name : new String[]{"message.created", "message.recalled", "message.reactionChanged",
                "message.pinChanged", "receipt.updated", "typing.changed", "presence.changed",
                "conversation.updated", "membership.changed", "poll.updated", "call.invited",
                "call.updated", "call.signal", "session.revoked"}) {
            socket.on(name, args -> events.event(name, args.length == 1 ? args[0] : null));
        }
        socket.connect();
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
