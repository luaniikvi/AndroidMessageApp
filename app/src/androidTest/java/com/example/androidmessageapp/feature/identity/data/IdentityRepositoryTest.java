package com.example.androidmessageapp.feature.identity.data;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.androidmessageapp.core.network.*;
import org.json.JSONObject;
import org.junit.*;
import org.junit.runner.RunWith;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.Assert.*;

/** Real encrypted session persistence; queues expose the storage/main delivery race deterministically. */
@RunWith(AndroidJUnit4.class)
public class IdentityRepositoryTest {
    static final String USER = "11111111-1111-4111-8111-111111111111";
    static final String SID = "22222222-2222-4222-8222-222222222222";
    static final String OTHER = "33333333-3333-4333-8333-333333333333";
    SessionStore sessions;
    IdentityRepository repository;
    final QueueExecutor storage = new QueueExecutor();
    final Queue<Runnable> main = new ArrayDeque<>();
    Api.Callback network;
    Object result;
    ApiFailure failure;
    int callbacks;

    @Before public void setup() {
        sessions = new SessionStore(InstrumentationRegistry.getInstrumentation().getTargetContext());
        sessions.clear();
        Api api = (method, path, body, authenticated, callback) -> { network = callback; return () -> { }; };
        repository = new IdentityRepository(api, sessions, storage, main::add);
    }
    @After public void cleanup() { repository.close(); sessions.clear(); }
    static JSONObject session(String user, String sid) throws Exception {
        String claims = new JSONObject().put("sub", user).put("sid", sid).toString();
        return new JSONObject().put("user", new JSONObject().put("id", user).put("displayName", "Test user")
                .put("bio", JSONObject.NULL).put("avatarAttachmentId", JSONObject.NULL))
                .put("accessToken", "header." + Base64.getUrlEncoder().withoutPadding()
                        .encodeToString(claims.getBytes(StandardCharsets.UTF_8)) + ".test-signature")
                .put("refreshToken", "synthetic-refresh")
                .put("accessExpiresAt", "2099-01-01T00:00:00Z").put("refreshExpiresAt", "2099-02-01T00:00:00Z");
    }
    Api.Task start() {
        return repository.authenticate("auth/login", new JSONObject(), (data, error) -> {
            callbacks++; result = data; failure = error;
        });
    }
    void persist() throws Exception { network.complete(session(USER, SID), null); storage.runNext(); }
    void deliver() { assertFalse(main.isEmpty()); main.remove().run(); }
    void revoked() { assertEquals(1, callbacks); assertNull(result); assertEquals("SESSION_REVOKED", failure.code); }

    @Test public void successfulLoginSurvivesRefreshAndRestores() throws Exception {
        start(); persist();
        long epoch = sessions.identityEpoch();
        assertTrue(sessions.replaceRefresh(sessions.generation(), epoch, session(USER, SID)));
        deliver(); assertEquals(1, callbacks); assertNotNull(result); assertNull(failure);
        SessionStore restored = new SessionStore(InstrumentationRegistry.getInstrumentation().getTargetContext());
        restored.restore(); assertEquals(USER, restored.userId()); assertEquals(SID, restored.sessionId());
    }
    @Test public void logoutAfterPersistenceRejectsQueuedSuccess() throws Exception {
        start(); persist(); sessions.clear(); deliver(); revoked(); assertNull(sessions.userId());
    }
    @Test public void accountSwitchAfterPersistenceRejectsQueuedSuccess() throws Exception {
        start(); persist(); sessions.save(session(OTHER, OTHER)); deliver(); revoked(); assertEquals(OTHER, sessions.userId());
    }
    @Test public void newSessionForSameUserRejectsQueuedSuccess() throws Exception {
        start(); persist(); sessions.save(session(USER, OTHER)); deliver(); revoked(); assertEquals(OTHER, sessions.sessionId());
    }
    @Test public void revocationAfterPersistenceRejectsQueuedSuccess() throws Exception {
        start(); persist(); sessions.revoke(SID); deliver(); revoked(); assertNull(sessions.userId());
    }
    @Test public void logoutBeforePersistenceCannotReinstallSession() throws Exception {
        start(); network.complete(session(USER, SID), null); sessions.clear(); storage.runNext(); deliver(); revoked();
        assertNull(sessions.token());
    }
    @Test public void cancellationSuppressesQueuedDelivery() throws Exception {
        Api.Task task = start(); persist(); task.cancel(); deliver(); assertEquals(0, callbacks);
    }
    @Test public void closeSuppressesQueuedDelivery() throws Exception {
        start(); persist(); repository.close(); deliver(); assertEquals(0, callbacks);
    }
    @Test public void malformedResponseNeverReturnsSessionPayload() throws Exception {
        start(); network.complete(new JSONObject(), null); storage.runNext(); deliver();
        assertEquals(1, callbacks); assertNull(result); assertEquals("INVALID_RESPONSE", failure.code); assertNull(sessions.token());
    }
    @Test public void oldLoginErrorCannotReachNewAccount() throws Exception {
        start(); network.complete(null, new ApiFailure("INVALID_CREDENTIALS"));
        sessions.save(session(OTHER, OTHER)); deliver(); revoked();
    }
    /**
     * Regression for the two reported messages. A rejected password and a duplicate
     * email both arrive as ordinary failures on the same identity, and the UI maps
     * them from the code and the server message. They must not be rewritten into
     * SESSION_REVOKED, which is what displayed "Phiên không còn hợp lệ" on the login
     * form and "Trạng thái đã thay đổi" on the register form.
     */
    @Test public void rejectedPasswordKeepsItsOwnCodeAndMessage() throws Exception {
        start();
        network.complete(null, new ApiFailure("AUTH_REQUIRED", 401, null, null, "Thông tin đăng nhập không đúng"));
        deliver();
        assertEquals(1, callbacks); assertNull(result);
        assertEquals("AUTH_REQUIRED", failure.code);
        assertEquals(401, failure.status);
        assertEquals("Thông tin đăng nhập không đúng", failure.message);
    }
    @Test public void duplicateEmailKeepsItsOwnCodeAndMessage() throws Exception {
        start();
        network.complete(null, new ApiFailure("ALREADY_EXISTS", 409, null, null, "Email đã được sử dụng"));
        deliver();
        assertEquals(1, callbacks); assertNull(result);
        assertEquals("ALREADY_EXISTS", failure.code);
        assertEquals(409, failure.status);
        assertEquals("Email đã được sử dụng", failure.message);
    }
    @Test public void cancelledOrClosedRepositoryIgnoresLateNetworkCallback() throws Exception {
        Api.Task task = start(); task.cancel(); network.complete(session(USER, SID), null);
        assertTrue(storage.queue.isEmpty()); assertTrue(main.isEmpty());
        start(); repository.close(); network.complete(session(USER, SID), null);
        assertTrue(storage.queue.isEmpty()); assertTrue(main.isEmpty()); assertNull(sessions.token());
    }
    static class QueueExecutor extends AbstractExecutorService {
        final Queue<Runnable> queue = new ArrayDeque<>();
        boolean stopped;
        void runNext() { assertFalse(queue.isEmpty()); queue.remove().run(); }
        public void execute(Runnable r) { if (stopped) throw new RejectedExecutionException(); queue.add(r); }
        public void shutdown() { stopped = true; }
        public List<Runnable> shutdownNow() { stopped = true; List<Runnable> pending = new ArrayList<>(queue); queue.clear(); return pending; }
        public boolean isShutdown() { return stopped; }
        public boolean isTerminated() { return stopped && queue.isEmpty(); }
        public boolean awaitTermination(long timeout, TimeUnit unit) { return isTerminated(); }
    }
}
