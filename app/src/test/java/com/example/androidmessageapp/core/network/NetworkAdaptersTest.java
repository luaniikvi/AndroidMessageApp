package com.example.androidmessageapp.core.network;

import com.example.androidmessageapp.core.contracts.*;
import androidx.arch.core.executor.ArchTaskExecutor;
import androidx.arch.core.executor.TaskExecutor;
import org.json.JSONObject;
import org.junit.*;
import java.io.*;
import java.net.*;
import java.security.Principal;
import java.security.cert.Certificate;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import javax.net.ssl.HttpsURLConnection;
import static org.junit.Assert.*;

/** Runs the real HttpApi/SingleFlight/parser using scripted HTTPS connections, never a fake Api. */
public class NetworkAdaptersTest {
    final SessionStore store = new SessionStore(new SessionStoreTest.Memory());
    final BlockingQueue<Runnable> deliveries = new LinkedBlockingQueue<>();
    final List<HttpApi> clients = new ArrayList<>();
    final String user = SessionStoreTest.USER, sid = SessionStoreTest.SID;
    @Before public void setup() throws Exception {
        ArchTaskExecutor.getInstance().setDelegate(new TaskExecutor() {
            public void executeOnDiskIO(Runnable r) { r.run(); }
            public void postToMainThread(Runnable r) { r.run(); }
            public boolean isMainThread() { return true; }
        });
        store.save(SessionStoreTest.session(user, sid, "old"));
    }
    @After public void cleanup() {
        clients.forEach(HttpApi::close); ArchTaskExecutor.getInstance().setDelegate(null);
    }
    HttpApi client(HttpApi.Connections factory) { return client(store, factory); }
    HttpApi client(SessionStore sessions, HttpApi.Connections factory) {
        HttpApi api = new HttpApi("https://example.test/api/v1/", sessions, deliveries::add, factory);
        clients.add(api); return api;
    }
    void deliver() throws Exception { Runnable r = deliveries.poll(5, TimeUnit.SECONDS); assertNotNull("delivery timeout", r); r.run(); }
    static void await(CountDownLatch latch) throws IOException {
        try { if (!latch.await(5, TimeUnit.SECONDS)) throw new IOException("barrier timeout"); }
        catch (InterruptedException e) { Thread.currentThread().interrupt(); throw new IOException(e); }
    }
    static String envelope(Object data) throws Exception { return new JSONObject().put("requestId", "test-request").put("data", data).toString(); }
    static Wire ok(Object data) throws Exception { return new Wire(200, envelope(data)); }
    /** `Connections.open` declares only IOException, so an empty 200 envelope needs its own
     * helper instead of the general-purpose `ok(null)`. */
    static Wire okEmpty() { return new Wire(200, "{\"requestId\":\"test-request\",\"data\":null}"); }
    static Wire expired() { return new Wire(401, "{\"requestId\":\"expired\",\"error\":{\"code\":\"TOKEN_EXPIRED\"}}"); }
    static class Result<T> implements Callback<T> {
        T value; ApiError error; int calls;
        public void onSuccess(T v) { value = v; calls++; }
        public void onError(ApiError e) { error = e; calls++; }
    }
    static HttpTransport.Request get(String path) { return new HttpTransport.Request("GET", "/api/v1/" + path, null); }
    @Test public void unblockAndUnfriendSendExplicitJsonOnDelete() throws Exception {
        for (String path : new String[]{"blocks/", "friends/"}) {
            ByteArrayOutputStream sent = new ByteArrayOutputStream();
            Wire wire = new Wire(200, "{\"requestId\":\"test-request\",\"data\":null}") {
                @Override public OutputStream getOutputStream() { return sent; }
            };
            HttpApi api = client(uri -> wire);
            api.request("DELETE", path + UUID.randomUUID(), null, true, (data, error) -> {
                assertNull(error);
                assertNull(data);
            });
            deliver();
            assertEquals("DELETE", wire.getRequestMethod());
            assertEquals("application/json; charset=utf-8", wire.getRequestProperty("Content-Type"));
            assertEquals("{}", sent.toString("UTF-8"));
        }
    }
    @Test public void boundTransportRejectsOldScopeBeforeCapturingNewCredentials() throws Exception {
        AtomicInteger requests = new AtomicInteger();
        HttpApi api = client(uri -> { requests.incrementAndGet(); return new Wire(200, "{\"requestId\":\"ok\",\"data\":{}}"); });
        HttpTransportAdapter bound = new HttpTransportAdapter(api).forCurrentSession();
        long epoch = store.identityEpoch();
        assertTrue(store.replaceRefresh(store.generation(), epoch, SessionStoreTest.session(user, sid, "renewed")));
        Result<HttpTransport.Response> refreshed = new Result<>();
        bound.execute(get("me"), HttpTransport.SessionPolicy.AUTHENTICATED, refreshed);
        deliver(); assertNotNull(refreshed.value); assertEquals(1, requests.get());
        store.clear(); store.save(SessionStoreTest.session(user, sid, "new-login"));
        Result<HttpTransport.Response> stale = new Result<>();
        bound.forCurrentSession().execute(get("me"), HttpTransport.SessionPolicy.AUTHENTICATED, stale);
        assertEquals("SESSION_REVOKED", stale.error.code); assertEquals(1, requests.get());
        Result<HttpTransport.Response> current = new Result<>();
        new HttpTransportAdapter(api).forCurrentSession().execute(get("me"), HttpTransport.SessionPolicy.AUTHENTICATED, current);
        deliver(); assertNotNull(current.value); assertEquals(2, requests.get());
    }
    @Test public void preservesEnvelopeStatusHeadersAndBearer() throws Exception {
        Wire wire = new Wire(201, envelope(new JSONObject().put("id", "created")));
        wire.headers.put("Retry-After", List.of("3"));
        HttpApi api = client(uri -> { assertEquals("/api/v1/conversations", uri.getPath()); return wire; });
        Result<HttpTransport.Response> result = new Result<>();
        new HttpTransportAdapter(api).execute(get("conversations"), HttpTransport.SessionPolicy.AUTHENTICATED, result);
        deliver(); assertNull(result.error); assertEquals(201, result.value.statusCode);
        assertEquals("test-request", new JSONObject(result.value.body).getString("requestId"));
        assertEquals("3", result.value.headers.get("Retry-After"));
        assertEquals("Bearer " + store.token(), wire.getRequestProperty("Authorization")); assertTrue(wire.disconnected);
    }
    @Test public void preservesHttpErrorAndDistinguishesOffline() throws Exception {
        Wire wire = new Wire(429, "{\"requestId\":\"rate\",\"error\":{\"code\":\"RATE_LIMITED\",\"fields\":null}}");
        wire.headers.put("Retry-After", List.of("9"));
        Result<HttpTransport.Response> result = new Result<>();
        new HttpTransportAdapter(client(uri -> wire)).execute(get("me"), HttpTransport.SessionPolicy.AUTHENTICATED, result);
        deliver(); assertEquals(429, result.value.statusCode); assertEquals("9", result.value.headers.get("Retry-After"));
        AtomicReference<TransportError> transport = new AtomicReference<>();
        new HttpTransportAdapter(client(uri -> { throw new IOException(); })).executeTyped(get("me"), HttpTransport.SessionPolicy.AUTHENTICATED,
                new HttpTransport.TransportCallback() {
                    public void onSuccess(HttpTransport.Response r) { fail(); }
                    public void onApiError(ApiError e) { fail(); }
                    public void onTransportError(TransportError e) { transport.set(e); }
                });
        deliver(); assertEquals("OFFLINE", transport.get().code);
    }
    @Test public void coldStartSharesRefreshWithSocketAndNeverTransmitsWeekOldToken() throws Exception {
        store.save(SessionStoreTest.session(user, sid, "old").put("accessExpiresAt",
                java.time.Instant.now().minusSeconds(7 * 86400).toString()));
        String old = store.token();
        CountDownLatch started = new CountDownLatch(1), release = new CountDownLatch(1);
        AtomicInteger refreshes = new AtomicInteger(), stale = new AtomicInteger();
        HttpApi api = client(uri -> {
            if (uri.getPath().endsWith("auth/refresh")) {
                refreshes.incrementAndGet(); started.countDown(); await(release);
                try { return ok(SessionStoreTest.session(user, sid, "fresh")); }
                catch (Exception e) { throw new IOException(e); }
            }
            return new Wire(200, "{\"requestId\":\"test-request\",\"data\":null}") {
                @Override public int getResponseCode() {
                    if (("Bearer " + old).equals(getRequestProperty("Authorization"))) stale.incrementAndGet();
                    return 200;
                }
            };
        });
        AtomicInteger completed = new AtomicInteger();
        Api.Callback result = (data, error) -> { assertNull(error); completed.incrementAndGet(); };
        api.request("GET", "me", null, true, result); await(started);
        api.refreshOnce(result);
        api.request("GET", "me", null, true, result); release.countDown();
        deliver(); deliver(); deliver();
        assertEquals(3, completed.get()); assertEquals(0, stale.get()); assertEquals(1, refreshes.get());
        assertEquals("refresh-fresh", store.refreshToken()); assertEquals(sid, store.sessionId());
    }

    @Test public void concurrentExpiredRequestsShareOneRefresh() throws Exception {
        CountDownLatch firstAttempts = new CountDownLatch(4), release = new CountDownLatch(1);
        AtomicInteger refreshes = new AtomicInteger(), retries = new AtomicInteger();
        String old = store.token();
        HttpApi api = client(uri -> {
            if (uri.getPath().endsWith("auth/refresh")) {
                refreshes.incrementAndGet(); await(release);
                try { return ok(SessionStoreTest.session(user, sid, "renewed")); } catch (Exception e) { throw new IOException(e); }
            }
            return new Wire(200, "") {
                @Override public int getResponseCode() throws IOException {
                    if (getRequestProperty("Authorization").equals("Bearer " + old)) { firstAttempts.countDown(); return 401; }
                    retries.incrementAndGet(); return 200;
                }
                @Override public InputStream getErrorStream() { return new ByteArrayInputStream(expired().bytes); }
                @Override public InputStream getInputStream() { return new ByteArrayInputStream("{\"requestId\":\"retry\",\"data\":null}".getBytes(java.nio.charset.StandardCharsets.UTF_8)); }
            };
        });
        List<Result<HttpTransport.Response>> results = new ArrayList<>();
        for (int i = 0; i < 4; i++) { Result<HttpTransport.Response> r = new Result<>(); results.add(r); new HttpTransportAdapter(api).execute(get("me"), HttpTransport.SessionPolicy.AUTHENTICATED, r); }
        await(firstAttempts); release.countDown();
        for (int i = 0; i < 4; i++) deliver();
        assertEquals(1, refreshes.get()); assertEquals(4, retries.get());
        for (Result<?> result : results) { assertNull(result.error); assertEquals(1, result.calls); }
        assertEquals(sid, store.sessionId());
    }
    @Test public void lateResponsesNeverReachOldSessionAfterLogoutSwitchOrRevoke() throws Exception {
        for (int mode = 0; mode < 3; mode++) {
            store.save(SessionStoreTest.session(user, sid, "old"));
            Result<HttpTransport.Response> result = new Result<>();
            new HttpTransportAdapter(client(uri -> { try { return ok(new JSONObject()); } catch (Exception e) { throw new IOException(e); } }))
                    .execute(get("me"), HttpTransport.SessionPolicy.AUTHENTICATED, result);
            Runnable pending = deliveries.poll(5, TimeUnit.SECONDS); assertNotNull(pending);
            if (mode == 0) store.clear();
            else if (mode == 1) store.save(SessionStoreTest.session(UUID.randomUUID().toString(), UUID.randomUUID().toString(), "next"));
            else store.revoke(sid);
            pending.run(); assertNull(result.value); assertEquals("SESSION_REVOKED", result.error.code);
        }
    }
    @Test public void refreshDeliveryAfterLogoutCannotReturnToken() throws Exception {
        HttpApi api = client(uri -> { try { return ok(SessionStoreTest.session(user, sid, "new")); } catch (Exception e) { throw new IOException(e); } });
        Result<SessionProvider.SessionState> result = new Result<>();
        new SessionProviderAdapter(store, api).refreshOnce(result);
        Runnable pending = deliveries.poll(5, TimeUnit.SECONDS); assertNotNull(pending);
        store.clear(); pending.run(); assertNull(result.value); assertEquals("SESSION_REVOKED", result.error.code);
    }
    @Test public void pendingRefreshCannotRestoreLoggedOutOrSwitchedIdentity() throws Exception {
        for (boolean switchAccount : new boolean[]{false, true}) {
            store.save(SessionStoreTest.session(user, sid, "old"));
            CountDownLatch started = new CountDownLatch(1), release = new CountDownLatch(1);
            HttpApi api = client(uri -> { started.countDown(); await(release); try { return ok(SessionStoreTest.session(user, sid, "new")); } catch (Exception e) { throw new IOException(e); } });
            Result<SessionProvider.SessionState> result = new Result<>();
            new SessionProviderAdapter(store, api).refreshOnce(result); await(started);
            store.clear();
            String next = UUID.randomUUID().toString();
            if (switchAccount) store.save(SessionStoreTest.session(next, UUID.randomUUID().toString(), "next"));
            release.countDown(); deliver();
            assertEquals("SESSION_REVOKED", result.error.code); assertEquals(switchAccount ? next : null, store.userId());
        }
    }
    @Test public void cancellationAndCloseSuppressQueuedDelivery() throws Exception {
        HttpApi api = client(uri -> { try { return ok(null); } catch (Exception e) { throw new IOException(e); } });
        Result<HttpTransport.Response> result = new Result<>();
        Subscription subscription = new HttpTransportAdapter(api).execute(get("me"), HttpTransport.SessionPolicy.AUTHENTICATED, result);
        Runnable pending = deliveries.poll(5, TimeUnit.SECONDS); assertNotNull(pending); subscription.close(); subscription.close(); pending.run(); assertEquals(0, result.calls);
        new HttpTransportAdapter(api).execute(get("me"), HttpTransport.SessionPolicy.AUTHENTICATED, result);
        pending = deliveries.poll(5, TimeUnit.SECONDS); assertNotNull(pending); api.close(); pending.run(); assertEquals(0, result.calls);
    }
    @Test public void rejectsEscapingPathsAndCleartextBase() throws Exception {
        try { new HttpApi("http://example.test/api/v1/", store); fail(); } catch (IllegalArgumentException expected) { }
        HttpApi api = client(uri -> { throw new AssertionError("must not open connection"); });
        for (String path : List.of("../me", "%2e%2e/me", "%2fme", "//evil.test/api/v1/me", "me#fragment")) {
            Result<HttpTransport.Response> result = new Result<>();
            new HttpTransportAdapter(api).execute(get(path), HttpTransport.SessionPolicy.AUTHENTICATED, result);
            deliver(); assertEquals(path, "INVALID_REQUEST", result.error.code);
        }
    }
    @Test public void restoredStateAndRevocationUseSameStore() throws Exception {
        SessionStoreTest.Memory memory = new SessionStoreTest.Memory(); memory.stored = SessionStoreTest.session(user, sid, "restored");
        SessionStore restored = new SessionStore(memory); restored.restore();
        SessionProviderAdapter provider = new SessionProviderAdapter(restored, client(restored, uri -> expired()));
        assertEquals(sid, provider.observeSession().getValue().sessionId); assertEquals(restored.token(), provider.getAccessToken());
        provider.revoke(UUID.randomUUID().toString()); assertTrue(restored.snapshot().authenticated);
        provider.revoke(sid); assertFalse(provider.observeSession().getValue().authenticated);
    }
    @Test public void unauthorizedResponseClosesScopeButCannotClearNewAccount() throws Exception {
        AtomicInteger cleaned = new AtomicInteger(); store.addCleanup(cleaned::incrementAndGet);
        Wire denied = new Wire(401, "{\"requestId\":\"revoke\",\"error\":{\"code\":\"SESSION_REVOKED\",\"fields\":null}}");
        Result<HttpTransport.Response> result = new Result<>();
        new HttpTransportAdapter(client(uri -> denied)).execute(get("me"), HttpTransport.SessionPolicy.AUTHENTICATED, result);
        deliver(); assertEquals("SESSION_REVOKED", result.error.code); assertNull(store.token()); assertEquals(1, cleaned.get());
        store.save(SessionStoreTest.session(user, sid, "old"));
        CountDownLatch started = new CountDownLatch(1), release = new CountDownLatch(1);
        new HttpTransportAdapter(client(uri -> { started.countDown(); await(release); return denied; }))
                .execute(get("me"), HttpTransport.SessionPolicy.AUTHENTICATED, new Result<>());
        await(started); String next = UUID.randomUUID().toString();
        store.save(SessionStoreTest.session(next, UUID.randomUUID().toString(), "next"));
        release.countDown(); deliver(); assertEquals(next, store.userId());
    }
    @Test public void newAccountRefreshNeverJoinsOldFlight() throws Exception {
        CountDownLatch oldStarted = new CountDownLatch(1), release = new CountDownLatch(1);
        AtomicInteger attempts = new AtomicInteger();
        String nextUser = UUID.randomUUID().toString(), nextSid = UUID.randomUUID().toString();
        HttpApi api = client(uri -> {
            int attempt = attempts.incrementAndGet();
            if (attempt == 1) { oldStarted.countDown(); await(release); }
            try { return ok(SessionStoreTest.session(attempt == 1 ? user : nextUser, attempt == 1 ? sid : nextSid, "renewed")); }
            catch (Exception e) { throw new IOException(e); }
        });
        SessionProviderAdapter provider = new SessionProviderAdapter(store, api);
        Result<SessionProvider.SessionState> old = new Result<>(), next = new Result<>();
        provider.refreshOnce(old); await(oldStarted);
        store.save(SessionStoreTest.session(nextUser, nextSid, "next")); provider.refreshOnce(next);
        release.countDown(); deliver(); deliver();
        assertEquals("SESSION_REVOKED", old.error.code); assertNull(next.error); assertEquals(nextSid, next.value.sessionId); assertEquals(2, attempts.get());
    }
    @Test public void logoutClearsImmediatelyAndUsesCapturedOldCredential() throws Exception {
        CountDownLatch started = new CountDownLatch(1), release = new CountDownLatch(1);
        Wire wire = ok(null); String oldToken = store.token();
        HttpApi api = client(uri -> { assertTrue(uri.getPath().endsWith("auth/logout")); started.countDown(); await(release); return wire; });
        new SessionProviderAdapter(store, api).logout();
        assertFalse(store.snapshot().authenticated); assertNull(store.token());
        await(started); release.countDown(); deliver();
        assertEquals("Bearer " + oldToken, wire.getRequestProperty("Authorization"));
    }
    @Test public void queuedStateCannotOverwriteNewMainThreadSession() throws Exception {
        AtomicBoolean main = new AtomicBoolean(false);
        BlockingQueue<Runnable> queue = new LinkedBlockingQueue<>();
        SessionStore sessions = new SessionStore(new SessionStoreTest.Memory(), main::get, queue::add);
        sessions.save(SessionStoreTest.session(user, sid, "background"));
        main.set(true); sessions.clear();
        Runnable old = queue.poll(); assertNotNull(old); old.run();
        assertFalse(sessions.observeState().getValue().authenticated);
        AtomicBoolean cleanedBeforePublish = new AtomicBoolean();
        sessions.save(SessionStoreTest.session(user, sid, "old"));
        sessions.addCleanup(() -> cleanedBeforePublish.set(true));
        androidx.lifecycle.Observer<SessionProvider.SessionState> observer = state -> {
            if (state.authenticated && !sid.equals(state.sessionId)) assertTrue(cleanedBeforePublish.get());
        };
        sessions.observeState().observeForever(observer);
        try { sessions.save(SessionStoreTest.session(user, UUID.randomUUID().toString(), "next")); }
        finally { sessions.observeState().removeObserver(observer); }
    }
    @Test public void queuedLogoutClearsOffMainAndReportsPersistenceFailure() throws Exception {
        AtomicInteger clears = new AtomicInteger();
        SessionStore failing = new SessionStore(new SessionStoreTest.Memory() {
            @Override public void clear() throws Exception { clears.incrementAndGet(); throw new java.io.IOException("disk full"); }
        });
        failing.save(SessionStoreTest.session(user, sid, "old"));
        Wire wire = ok(null);
        HttpApi api = client(failing, uri -> wire);
        BlockingQueue<Runnable> queue = new LinkedBlockingQueue<>();
        SessionProviderAdapter provider = new SessionProviderAdapter(failing, api, queue::add, () -> true);
        AtomicReference<RuntimeException> outcome = new AtomicReference<>();
        provider.logout(outcome::set);
        assertEquals(0, clears.get());
        queue.poll(5, TimeUnit.SECONDS).run();
        assertFalse(failing.snapshot().authenticated);
        assertNull(failing.token());
        assertNotNull(outcome.get());
        assertTrue(outcome.get().getCause() instanceof java.io.IOException);
    }
    @Test public void queuedLogoutNeverWipesNewerLogin() throws Exception {
        BlockingQueue<Runnable> queue = new LinkedBlockingQueue<>();
        Wire wire = ok(null);
        HttpApi api = client(uri -> wire);
        SessionProviderAdapter provider = new SessionProviderAdapter(store, api, queue::add, () -> true);
        provider.logout();
        String nextSid = UUID.randomUUID().toString();
        store.save(SessionStoreTest.session(user, nextSid, "next"));
        queue.poll(5, TimeUnit.SECONDS).run();
        assertEquals(nextSid, store.sessionId());
        assertNotNull(store.token());
        assertTrue(store.snapshot().authenticated);
    }
    @Test public void logoutFencesSynchronouslyWhileDurableClearIsQueued() throws Exception {
        AtomicInteger cleaned = new AtomicInteger();
        store.addCleanup(cleaned::incrementAndGet);
        HttpApi api = client(uri -> okEmpty());
        BlockingQueue<Runnable> queue = new LinkedBlockingQueue<>();
        SessionProviderAdapter provider = new SessionProviderAdapter(store, api, queue::add, () -> true);
        AtomicReference<RuntimeException> outcome = new AtomicReference<>();
        AtomicInteger completed = new AtomicInteger();
        provider.logout(failure -> { completed.incrementAndGet(); outcome.set(failure); });
        assertNull(store.token());
        assertFalse(store.snapshot().authenticated);
        assertEquals(1, cleaned.get());
        assertEquals(0, completed.get());
        queue.poll(5, TimeUnit.SECONDS).run();
        assertEquals(1, completed.get());
        assertNull(outcome.get());
    }
    @Test public void logoutExecutorRejectionKeepsFenceAndNeverClearsOnCaller() throws Exception {
        AtomicInteger clears = new AtomicInteger();
        SessionStore sessions = new SessionStore(new SessionStoreTest.Memory() {
            @Override public void clear() { clears.incrementAndGet(); stored = null; }
        });
        sessions.save(SessionStoreTest.session(user, sid, "old"));
        HttpApi api = client(sessions, uri -> okEmpty());
        Executor rejecting = command -> { throw new RejectedExecutionException("busy"); };
        SessionProviderAdapter provider = new SessionProviderAdapter(sessions, api, rejecting, () -> true);
        AtomicReference<RuntimeException> outcome = new AtomicReference<>();
        AtomicInteger completed = new AtomicInteger();
        provider.logout(failure -> { completed.incrementAndGet(); outcome.set(failure); });
        assertNull(sessions.token());
        assertFalse(sessions.snapshot().authenticated);
        assertEquals(1, completed.get());
        assertNotNull(outcome.get());
        assertEquals(0, clears.get());
    }
    @Test public void logoutFailureListenerReceivesPersistenceFailureWithoutCompletion() throws Exception {
        SessionStore sessions = new SessionStore(new SessionStoreTest.Memory() {
            @Override public void clear() throws Exception { throw new java.io.IOException("disk full"); }
        });
        sessions.save(SessionStoreTest.session(user, sid, "old"));
        HttpApi api = client(sessions, uri -> okEmpty());
        BlockingQueue<Runnable> queue = new LinkedBlockingQueue<>();
        SessionProviderAdapter provider = new SessionProviderAdapter(sessions, api, queue::add, () -> true);
        AtomicReference<RuntimeException> reported = new AtomicReference<>();
        provider.onLogoutFailure(reported::set);
        provider.logout();
        queue.poll(5, TimeUnit.SECONDS).run();
        assertNotNull(reported.get());
        assertTrue(reported.get().getCause() instanceof java.io.IOException);
    }
    static class Wire extends HttpsURLConnection {
        final int status; final byte[] bytes; boolean disconnected;
        final Map<String, List<String>> headers = new HashMap<>();
        Wire(int status, String body) { super(url()); this.status = status; bytes = body.getBytes(java.nio.charset.StandardCharsets.UTF_8); }
        static URL url() { try { return new URL("https://example.test"); } catch (Exception e) { throw new AssertionError(e); } }
        public int getResponseCode() throws IOException { return status; }
        public String getContentType() { return "application/json"; }
        public Map<String, List<String>> getHeaderFields() { return headers; }
        public String getHeaderField(String key) { List<String> values = headers.get(key); return values == null ? null : values.get(0); }
        public InputStream getInputStream() { return new ByteArrayInputStream(bytes); }
        public InputStream getErrorStream() { return new ByteArrayInputStream(bytes); }
        public OutputStream getOutputStream() { return new ByteArrayOutputStream(); }
        public void disconnect() { disconnected = true; }
        public void connect() { }
        public boolean usingProxy() { return false; }
        public String getCipherSuite() { return "test"; }
        public Certificate[] getLocalCertificates() { return null; }
        public Certificate[] getServerCertificates() { return new Certificate[0]; }
    }
}
