package com.example.androidmessageapp.core.network;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.androidmessageapp.feature.identity.data.IdentityRepository;
import com.example.androidmessageapp.core.contracts.*;
import java.io.ByteArrayInputStream;
import java.security.KeyStore;
import java.security.cert.CertificateFactory;
import java.util.Base64;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.function.Consumer;
import javax.net.ssl.*;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

/** Opt-in real HTTPS/N1+N2 acceptance; launched by server's test:android:session harness. */
@RunWith(AndroidJUnit4.class)
@LiveBackendOnly
public class LiveSessionIntegrationTest {
    private static <T> Callback<T> callback(CompletableFuture<T> result) {
        return new Callback<T>() {
            public void onSuccess(T value) { result.complete(value); }
            public void onError(ApiError error) { result.completeExceptionally(new AssertionError(error.code)); }
        };
    }
    private static <T> T await(Consumer<CompletableFuture<T>> start) throws Exception {
        CompletableFuture<T> result = new CompletableFuture<>(); start.accept(result);
        return result.get(30, TimeUnit.SECONDS);
    }
    private static Api.Callback apiCallback(CompletableFuture<Object> result) {
        return (data, error) -> {
            if (error == null) result.complete(data);
            else result.completeExceptionally(new AssertionError(error.code));
        };
    }
    @Test public void loginRestoreRefreshRevocationAndLogout() throws Exception {
        String cert = InstrumentationRegistry.getArguments().getString("sessionTestCertificate");
        assertNotNull("Run npm run test:android:session with the isolated backend harness", cert);
        KeyStore trust = KeyStore.getInstance(KeyStore.getDefaultType()); trust.load(null);
        trust.setCertificateEntry("test-only", CertificateFactory.getInstance("X.509").generateCertificate(
                new ByteArrayInputStream(Base64.getDecoder().decode(cert))));
        TrustManagerFactory managers = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        managers.init(trust);
        SSLContext tls = SSLContext.getInstance("TLS"); tls.init(null, managers.getTrustManagers(), null);
        HttpApi.Connections connections = target -> {
            HttpsURLConnection connection = (HttpsURLConnection) target.toURL().openConnection();
            connection.setSSLSocketFactory(tls.getSocketFactory());
            // Platform hostname verification remains enabled; no global trust settings change.
            return connection;
        };
        String base = "https://localhost:31443/api/v1/";
        android.content.Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        SessionStore initial = new SessionStore(context); initial.clear();
        SessionStore restored = new SessionStore(context);
        try (HttpApi initialApi = new HttpApi(base, initial, Runnable::run, connections);
             HttpApi api = new HttpApi(base, restored, Runnable::run, connections)) {
            IdentityRepository identity = new IdentityRepository(initialApi, initial);
            IdentityRepository restoredIdentity = new IdentityRepository(api, restored);
            try {
                JSONObject credentials = new JSONObject().put("email", UUID.randomUUID() + "@example.invalid")
                        .put("password", "Integration-test-only").put("displayName", "Session test");
                await(result -> identity.authenticate("auth/register", credentials, apiCallback(result)));
                credentials.remove("displayName");
                String user = initial.userId(); assertNotNull(user);
                await(result -> identity.authenticate("auth/login", credentials, apiCallback(result)));
                String sid = initial.sessionId();
                restored.restore();
                assertEquals(user, restored.userId()); assertEquals(sid, restored.sessionId());
                SessionProviderAdapter provider = new SessionProviderAdapter(restored, api);
                HttpTransportAdapter transport = new HttpTransportAdapter(api);
                long epoch = restored.identityEpoch(); String token = restored.refreshToken();
                SessionProvider.SessionState refreshed = await(result -> provider.refreshOnce(callback(result)));
                assertTrue(refreshed.authenticated); assertEquals(user, refreshed.userId); assertEquals(sid, refreshed.sessionId);
                assertEquals(epoch, restored.identityEpoch()); assertNotEquals(token, restored.refreshToken());
                HttpTransport.Response me = await(result -> transport.execute(new HttpTransport.Request("GET", "/api/v1/me", null),
                        HttpTransport.SessionPolicy.AUTHENTICATED, callback(result)));
                assertEquals(200, me.statusCode);
                assertEquals(user, new JSONObject(me.body).getJSONObject("data").getString("id"));
                // Revoke on the real backend while the local store still contains credentials.
                await(result -> restoredIdentity.call("POST", "auth/logout", new JSONObject(), true, apiCallback(result)));
                CompletableFuture<ApiError> denied = new CompletableFuture<>();
                transport.execute(new HttpTransport.Request("GET", "/api/v1/me", null), HttpTransport.SessionPolicy.AUTHENTICATED,
                        new Callback<HttpTransport.Response>() {
                            public void onSuccess(HttpTransport.Response value) { denied.completeExceptionally(new AssertionError("Revoked request succeeded")); }
                            public void onError(ApiError error) { denied.complete(error); }
                        });
                assertEquals("SESSION_REVOKED", denied.get(30, TimeUnit.SECONDS).code);
                assertFalse(restored.snapshot().authenticated);
                await(result -> restoredIdentity.authenticate("auth/login", credentials, apiCallback(result)));
                String oldToken = provider.getAccessToken();
                provider.logout(); assertNull(provider.getAccessToken()); assertFalse(restored.snapshot().authenticated);
                SessionStore empty = new SessionStore(context); empty.restore(); assertFalse(empty.snapshot().authenticated);
                boolean revoked = false;
                for (int attempt = 0; attempt < 30 && !revoked; attempt++) {
                    HttpsURLConnection connection = connections.open(java.net.URI.create(base + "me"));
                    try {
                        connection.setConnectTimeout(5000); connection.setReadTimeout(5000);
                        connection.setRequestProperty("Authorization", "Bearer " + oldToken);
                        revoked = connection.getResponseCode() == 401;
                    } finally { connection.disconnect(); }
                    if (!revoked) Thread.sleep(100);
                }
                assertTrue("Logout must revoke the captured credential on backend", revoked);
                InstrumentationRegistry.getInstrumentation().waitForIdleSync();
                assertFalse(provider.observeSession().getValue().authenticated);
            } finally { identity.close(); restoredIdentity.close(); }
        } finally { initial.clear(); restored.clear(); }
    }
}
