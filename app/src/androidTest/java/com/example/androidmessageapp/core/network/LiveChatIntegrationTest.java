package com.example.androidmessageapp.core.network;

import android.os.Handler;
import android.os.Looper;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.androidmessageapp.feature.chat.data.*;
import com.example.androidmessageapp.feature.chat.model.*;
import com.example.androidmessageapp.feature.chat.data.remote.ChatRealtime;
import io.socket.client.IO;
import java.io.*;
import java.net.URI;
import java.security.KeyStore;
import java.security.cert.CertificateFactory;
import java.time.Clock;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;
import javax.net.ssl.*;
import okhttp3.OkHttpClient;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

/** Real production graph on HTTPS + integrated backend. No demo repositories or provider data. */
@RunWith(AndroidJUnit4.class)
@LiveChatOnly
public class LiveChatIntegrationTest {
    private static final String BASE = "https://localhost:31443/api/v1/";
    private final ExecutorService io = Executors.newCachedThreadPool();
    private final Handler main = new Handler(Looper.getMainLooper());

    private static void until(String reason, BooleanSupplier condition) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
        while (!condition.getAsBoolean() && System.nanoTime() < deadline) Thread.sleep(50);
        assertTrue(reason, condition.getAsBoolean());
    }
    private static Object request(HttpApi api, String method, String path, JSONObject body, boolean auth) throws Exception {
        CompletableFuture<Object> result = new CompletableFuture<>();
        api.request(method, path, body, auth, (data, error) -> {
            if (error == null) result.complete(data);
            else result.completeExceptionally(new AssertionError(path + ": " + error.code));
        });
        return result.get(30, TimeUnit.SECONDS);
    }
    private static SessionStore store() {
        return new SessionStore(new SessionStore.Persistence() {
            public JSONObject read() { return null; }
            public void write(JSONObject value) { }
            public void clear() { }
        }, () -> Looper.myLooper() == Looper.getMainLooper(), command -> new Handler(Looper.getMainLooper()).post(command));
    }
    private static long count(ChatRepository.Conversation room, String clientId) {
        return room.snapshot().messages.stream().filter(row -> row.message != null
                && clientId.equals(row.message.clientMessageId)).count();
    }
    private static ChatApi.Callback<Boolean> ready(CompletableFuture<Boolean> result) {
        return new ChatApi.Callback<Boolean>() {
            public void onSuccess(Boolean value) { result.complete(value); }
            public void onFailure(ChatFailure failure) { result.completeExceptionally(new AssertionError(failure.code)); }
        };
    }
    private static <T> AttachmentCoordinator.Result<T> transfer(CompletableFuture<T> result) {
        return new AttachmentCoordinator.Result<T>() {
            public void onSuccess(T value) { result.complete(value); }
            public void onFailure(ChatFailure failure) { result.completeExceptionally(new AssertionError(failure.code)); }
        };
    }

    @Test public void twoAccountsSharedLeasesCatchupFilesAndLogout() throws Exception {
        String cert = InstrumentationRegistry.getArguments().getString("sessionTestCertificate");
        assertNotNull("Use npm run test:android:chat", cert);
        KeyStore trust = KeyStore.getInstance(KeyStore.getDefaultType()); trust.load(null);
        trust.setCertificateEntry("isolated-test", CertificateFactory.getInstance("X.509").generateCertificate(
                new ByteArrayInputStream(Base64.getDecoder().decode(cert))));
        TrustManagerFactory managers = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        managers.init(trust);
        SSLContext tls = SSLContext.getInstance("TLS"); tls.init(null, managers.getTrustManagers(), null);
        HttpApi.Connections connections = target -> {
            HttpsURLConnection connection = (HttpsURLConnection) target.toURL().openConnection();
            connection.setSSLSocketFactory(tls.getSocketFactory()); return connection;
        };
        // Test process only. Trust exactly the harness CA; retain platform hostname checks.
        OkHttpClient sockets = new OkHttpClient.Builder().sslSocketFactory(tls.getSocketFactory(),
                (X509TrustManager) managers.getTrustManagers()[0]).build();
        IO.setDefaultOkHttpCallFactory(sockets); IO.setDefaultOkHttpWebSocketFactory(sockets);
        SessionStore a = store(), b = store(); ChatSession alice = null, bob = null;
        try (HttpApi aa = new HttpApi(BASE, a, Runnable::run, connections);
             HttpApi bb = new HttpApi(BASE, b, Runnable::run, connections)) {
            JSONObject credentials = new JSONObject().put("email", UUID.randomUUID() + "@example.invalid")
                    .put("password", "Chat-test-only-password").put("displayName", "Synthetic Alice");
            a.save((JSONObject) request(aa, "POST", "auth/register", credentials, false));
            JSONObject second = new JSONObject(credentials.toString()).put("email", UUID.randomUUID() + "@example.invalid")
                    .put("displayName", "Synthetic Bob");
            JSONObject bobSession = (JSONObject) request(bb, "POST", "auth/register", second, false);
            b.save(bobSession);
            String roomId = ((JSONObject) request(aa, "POST", "conversations/direct",
                    new JSONObject().put("peerId", b.userId()), true)).getString("id");
            alice = ChatSession.open(a, aa, io, main::post, Clock.systemUTC());
            bob = ChatSession.open(b, bb, io, main::post, Clock.systemUTC());
            final ChatSession ga = alice, gb = bob;
            assertSame(alice, ChatSession.open(a, aa, io, main::post, Clock.systemUTC()));
            until("Both real sockets connected", () -> ga.realtime.isOnline() && gb.realtime.isOnline());
            CompletableFuture<Boolean> ar = new CompletableFuture<>(), br = new CompletableFuture<>();
            ChatRealtime.Surface first = alice.realtime.open(roomId, ready(ar));
            CompletableFuture<Void> contractReady = new CompletableFuture<>();
            com.example.androidmessageapp.core.contracts.Subscription other = alice.client.subscribe(roomId,
                    new com.example.androidmessageapp.core.contracts.Callback<Void>() {
                        public void onSuccess(Void ignored) { contractReady.complete(null); }
                        public void onError(com.example.androidmessageapp.core.contracts.ApiError error) {
                            contractReady.completeExceptionally(new AssertionError(error.code));
                        }
                    });
            ChatRealtime.Surface peer = bob.realtime.open(roomId, ready(br));
            assertTrue(ar.get(30, TimeUnit.SECONDS)); assertTrue(br.get(30, TimeUnit.SECONDS));
            contractReady.get(30, TimeUnit.SECONDS);
            ChatRepository.Conversation ac = alice.repository.conversation(alice.scope, roomId);
            ChatRepository.Conversation bc = bob.repository.conversation(bob.scope, roomId);
            String sent = ac.sendText("Synthetic first message", null);
            until("Alice sends, Bob receives exactly once", () -> count(ac, sent) == 1 && count(bc, sent) == 1);
            first.close();
            String reply = bc.sendText("Second surface still owns lease", null);
            until("Closing one surface preserves other lease", () -> count(ac, reply) == 1);

            // Harness blocks only Socket.IO traffic; real authenticated HTTP stays online.
            HttpsURLConnection outage = connections.open(URI.create("https://localhost:31443/__test/socket-outage"));
            try { assertEquals(204, outage.getResponseCode()); } finally { outage.disconnect(); }
            until("Real transport disconnect observed", () -> !ga.realtime.isOnline() && !gb.realtime.isOnline());
            String missed = bc.sendText("Catch up after real transport outage", null);
            until("HTTP send committed during outage", () -> count(bc, missed) == 1);
            until("Reconnect restores both sockets", () -> ga.realtime.isOnline() && gb.realtime.isOnline());
            until("Reconnect catches up missing message exactly once", () -> count(ac, missed) == 1);

            byte[] bytes = "Synthetic attachment bytes".getBytes(java.nio.charset.StandardCharsets.UTF_8);
            CompletableFuture<AttachmentModels.Metadata> uploaded = new CompletableFuture<>();
            alice.transfers.upload(new AttachmentModels.UploadRequest(ChatMessage.Purpose.CHAT, roomId,
                    "sample.txt", "text/plain", bytes.length), () -> new ByteArrayInputStream(bytes),
                    progress -> { }, transfer(uploaded)).start();
            AttachmentModels.Metadata metadata = uploaded.get(30, TimeUnit.SECONDS);
            String file = ac.sendFile(alice.files(), Collections.singletonList(metadata.id), "File", null);
            until("FILE received over production socket", () -> count(bc, file) == 1);
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            CompletableFuture<AttachmentModels.DownloadResult> downloaded = new CompletableFuture<>();
            bob.transfers.download(metadata.id, new AttachmentTransfer.Destination() {
                public OutputStream open() { return output; }
                public void discard() { output.reset(); }
            }, progress -> { }, transfer(downloaded)).start();
            assertEquals(metadata.id, downloaded.get(30, TimeUnit.SECONDS).metadata.id);
            assertArrayEquals(bytes, output.toByteArray());

            a.clear(); alice.disposal().toCompletableFuture().get(10, TimeUnit.SECONDS);
            assertFalse(alice.isActive()); assertFalse(ac.snapshot().active); assertFalse(alice.realtime.isOnline());
            assertThrows(IllegalStateException.class, () -> ac.sendText("stale", null));
            credentials.remove("displayName");
            a.save((JSONObject) request(aa, "POST", "auth/login", credentials, false));
            ChatSession replacement = ChatSession.open(a, aa, io, main::post, Clock.systemUTC());
            try {
                assertNotSame(alice, replacement); assertNotSame(alice.scope, replacement.scope);
                until("New session connects", replacement.realtime::isOnline);
                assertFalse(ac.snapshot().active);
                a.save(bobSession);
                replacement.disposal().toCompletableFuture().get(10, TimeUnit.SECONDS);
                assertFalse(replacement.isActive());
                ChatSession switched = ChatSession.open(a, aa, io, main::post, Clock.systemUTC());
                try {
                    assertEquals(b.userId(), switched.scope.userId);
                    assertNotSame(replacement.scope, switched.scope);
                    until("Account switch connects with new credentials", switched.realtime::isOnline);
                    assertFalse(ac.snapshot().active);
                } finally { switched.close(); }
            } finally { replacement.close(); }
            other.close(); peer.close();
        } finally {
            if (alice != null) alice.close(); if (bob != null) bob.close(); a.clear(); b.clear();
            IO.setDefaultOkHttpCallFactory(null); IO.setDefaultOkHttpWebSocketFactory(null);
            sockets.dispatcher().executorService().shutdownNow(); sockets.connectionPool().evictAll(); io.shutdownNow();
        }
    }
}
