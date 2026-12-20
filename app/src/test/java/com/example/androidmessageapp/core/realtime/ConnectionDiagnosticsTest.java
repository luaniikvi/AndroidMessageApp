package com.example.androidmessageapp.core.realtime;

import com.example.androidmessageapp.core.network.ConnectionDiagnostics;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import okhttp3.Protocol;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.WebSocket;
import okhttp3.WebSocketListener;
import org.junit.After;
import org.junit.Test;
import static org.junit.Assert.*;

public class ConnectionDiagnosticsTest {
    @After public void reset() { ConnectionDiagnostics.setLogger(null); }

    @Test public void separatesTimeoutDnsAndServerDisconnect() {
        assertEquals("TIMEOUT", ConnectionDiagnostics.cause(new SocketTimeoutException("private")));
        Throwable handshake = new javax.net.ssl.SSLHandshakeException("private");
        assertEquals("TLS_HANDSHAKE", ConnectionDiagnostics.cause(handshake));
        handshake.initCause(new java.security.cert.CertificateExpiredException("private"));
        assertEquals("TLS_CERT_EXPIRED", ConnectionDiagnostics.cause(handshake));
        assertEquals("DNS", ConnectionDiagnostics.cause(new Exception(new UnknownHostException("private"))));
        assertEquals("PING_TIMEOUT", JavaSocketIoEngine.disconnectReason(new Object[]{"ping timeout"}));
        assertEquals("SERVER_DISCONNECT", JavaSocketIoEngine.disconnectReason(new Object[]{"io server disconnect"}));
        assertEquals("UNKNOWN", JavaSocketIoEngine.disconnectReason(new Object[]{"private"}));
        assertEquals("OTHER", ConnectionDiagnostics.serverCode("PRIVATE_TOKEN"));
        assertEquals("RATE_LIMITED", ConnectionDiagnostics.serverCode("RATE_LIMITED"));
    }

    @Test public void forwardsOriginalCallbacksButLogsOnlyCodesAndCategories() {
        List<String> logs = new ArrayList<>(), forwarded = new ArrayList<>();
        ConnectionDiagnostics.setLogger(logs::add);
        DiagnosticTransport listener = new DiagnosticTransport(new WebSocketListener() {
            @Override public void onClosing(WebSocket socket, int code, String reason) { forwarded.add(reason); }
            @Override public void onFailure(WebSocket socket, Throwable error, Response response) {
                forwarded.add(error.getMessage());
            }
        });
        Response response = new Response.Builder().protocol(Protocol.HTTP_1_1).code(503)
                .request(new Request.Builder().url("https://example.test/?token=private").build())
                .message("private").build();
        List<Integer> closes = new ArrayList<>();
        WebSocket socket = (WebSocket) java.lang.reflect.Proxy.newProxyInstance(WebSocket.class.getClassLoader(),
                new Class<?>[]{WebSocket.class}, (proxy, method, args) -> {
                    assertEquals("close", method.getName()); closes.add((Integer) args[0]); return true;
                });
        listener.onClosing(socket, 1011, "private reason");
        assertEquals(Arrays.asList(1000), closes);
        listener.onFailure(null, new UnknownHostException("private host"), null);
        listener.onFailure(null, new java.io.IOException("private response"), response);
        assertEquals(Arrays.asList("private reason", "private host", "private response"), forwarded);
        assertEquals(Arrays.asList("websocket peer_close code=1011", "websocket failure cause=DNS",
                "websocket failure cause=IO_ERROR http=503"), logs);
    }
}
