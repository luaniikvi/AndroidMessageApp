package com.example.androidmessageapp.core.network;

import androidx.arch.core.executor.ArchTaskExecutor;
import androidx.arch.core.executor.TaskExecutor;
import org.json.JSONObject;
import org.junit.*;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.Assert.*;

public class SessionStoreTest {
    static final String USER = UUID.randomUUID().toString(), SID = UUID.randomUUID().toString();
    static JSONObject session(String user, String sid, String rotation) throws Exception {
        String payload = new JSONObject().put("sub", user).put("sid", sid).toString();
        String token = "header." + Base64.getUrlEncoder().withoutPadding().encodeToString(payload.getBytes(StandardCharsets.UTF_8)) + "." + rotation;
        return new JSONObject().put("user", new JSONObject().put("id", user)).put("accessToken", token)
                .put("refreshToken", "refresh-" + rotation).put("accessExpiresAt", "2099-01-01T00:00:00Z")
                .put("refreshExpiresAt", "2099-02-01T00:00:00Z");
    }
    static class Memory implements SessionStore.Persistence {
        JSONObject stored;
        public JSONObject read() { return stored; }
        public void write(JSONObject value) throws Exception { stored = new JSONObject(value.toString()); }
        public void clear() throws Exception { stored = null; }
    }
    private final Memory memory = new Memory();
    private final SessionStore store = new SessionStore(memory);
    @Before public void mainExecutor() {
        ArchTaskExecutor.getInstance().setDelegate(new TaskExecutor() {
            public void executeOnDiskIO(Runnable r) { r.run(); }
            public void postToMainThread(Runnable r) { r.run(); }
            public boolean isMainThread() { return true; }
        });
    }
    @After public void resetExecutor() { ArchTaskExecutor.getInstance().setDelegate(null); }
    @Test public void restoreAfterOneWeekRetainsIdentityAndRefreshToken() throws Exception {
        long expired = System.currentTimeMillis() - 7 * 86400_000L;
        memory.stored = session(USER, SID, "saved")
                .put("accessExpiresAt", java.time.Instant.ofEpochMilli(expired).toString());
        store.restore();
        assertEquals(SID, store.sessionId()); assertEquals(expired, store.accessExpiresAtMillis());
        assertEquals("refresh-saved", store.refreshToken()); assertTrue(store.snapshot().authenticated);
    }
    @Test public void refreshRotatesCredentialsWithoutClosingScope() throws Exception {
        store.save(session(USER, SID, "one"));
        long epoch = store.identityEpoch(), generation = store.generation();
        AtomicInteger closed = new AtomicInteger(); store.addCleanup(closed::incrementAndGet);
        assertTrue(store.replaceRefresh(generation, epoch, session(USER, SID, "two")));
        assertEquals(epoch, store.identityEpoch()); assertEquals(0, closed.get());
        assertEquals(SID, store.observeState().getValue().sessionId);
        assertTrue(store.observeState().getValue().authenticated);
        assertNotEquals(generation, store.generation());
    }
    @Test public void sameUserNewSessionClosesScopeAndRejectsOldRefresh() throws Exception {
        store.save(session(USER, SID, "one"));
        long epoch = store.identityEpoch(), generation = store.generation();
        AtomicInteger closed = new AtomicInteger(); store.addCleanup(closed::incrementAndGet);
        String next = UUID.randomUUID().toString(); store.save(session(USER, next, "two"));
        assertEquals(1, closed.get()); assertNotEquals(epoch, store.identityEpoch());
        assertFalse(store.replaceRefresh(generation, epoch, session(USER, SID, "late")));
        store.revoke(SID); assertEquals(next, store.sessionId());
        store.revoke(next); assertNull(store.token()); assertEquals(2, closed.get());
    }
    @Test public void logoutAndAccountSwitchRejectLateLoginAndRefresh() throws Exception {
        store.save(session(USER, SID, "one"));
        long epoch = store.identityEpoch(), generation = store.generation();
        store.clear();
        assertFalse(store.replace(generation, session(USER, SID, "late")));
        assertFalse(store.replaceRefresh(generation, epoch, session(USER, SID, "late")));
        store.save(session(UUID.randomUUID().toString(), UUID.randomUUID().toString(), "two"));
        assertFalse(store.replace(generation, session(USER, SID, "late")));
        assertFalse(store.replaceRefresh(generation, epoch, session(USER, SID, "late")));
    }
    @Test public void restorePublishesBackendIdentityAndAdvancesGeneration() throws Exception {
        memory.stored = session(USER, SID, "saved");
        long pendingLogin = store.generation(); store.restore();
        assertEquals(USER, store.observeState().getValue().userId);
        assertEquals(SID, store.snapshot().sessionId);
        assertFalse(store.replace(pendingLogin, session(USER, UUID.randomUUID().toString(), "late")));
        store.clear(); assertFalse(store.observeState().getValue().authenticated);
        assertNull(memory.stored);
    }
    @Test public void invalidOrExpiredRestoreFailsClosed() throws Exception {
        memory.stored = session(USER, SID, "saved").put("refreshExpiresAt", "2000-01-01T00:00:00Z");
        store.restore(); assertNull(store.token()); assertNull(memory.stored);
        memory.stored = session(USER, SID, "saved").put("accessToken", "invalid");
        try { store.restore(); fail(); } catch (IllegalArgumentException expected) { }
        assertNull(memory.stored); assertFalse(store.snapshot().authenticated);
    }
    @Test public void refreshCannotReplaceIdentityEvenWithMatchingGeneration() throws Exception {
        store.save(session(USER, SID, "one"));
        long generation = store.generation(), epoch = store.identityEpoch();
        try { store.replaceRefresh(generation, epoch, session(USER, UUID.randomUUID().toString(), "bad")); fail(); }
        catch (IllegalArgumentException expected) { }
        assertEquals(SID, store.sessionId()); assertEquals(generation, store.generation());
    }
    @Test public void storageFailureDoesNotPublishUnpersistedLogin() throws Exception {
        SessionStore failing = new SessionStore(new Memory() {
            @Override public void write(JSONObject value) throws Exception { throw new java.io.IOException(); }
        });
        try { failing.save(session(USER, SID, "one")); fail(); } catch (java.io.IOException expected) { }
        assertFalse(failing.snapshot().authenticated); assertEquals(0, failing.generation());
    }
    @Test public void clearFailureIsReportedWhileScopesStillCloseAndStateIsFenced() throws Exception {
        SessionStore failingClear = new SessionStore(new Memory() {
            @Override public void clear() throws Exception { throw new java.io.IOException("disk full"); }
        });
        failingClear.save(session(USER, SID, "one"));
        long generation = failingClear.generation();
        AtomicInteger closed = new AtomicInteger();
        failingClear.addCleanup(() -> { throw new IllegalStateException("listener failed"); });
        failingClear.addCleanup(closed::incrementAndGet);
        try { failingClear.clear(); fail(); }
        catch (IllegalStateException expected) { assertTrue(expected.getCause() instanceof java.io.IOException); }
        assertEquals(1, closed.get());
        assertNull(failingClear.token()); assertFalse(failingClear.snapshot().authenticated);
        assertFalse(failingClear.replace(generation, session(USER, SID, "late")));
    }
    @Test public void throwingCleanupListenerDoesNotBlockRemainingScopes() throws Exception {
        store.save(session(USER, SID, "one"));
        AtomicInteger closed = new AtomicInteger();
        store.addCleanup(() -> { throw new IllegalStateException("listener failed"); });
        store.addCleanup(closed::incrementAndGet);
        store.clear();
        assertEquals(1, closed.get());
        assertFalse(store.snapshot().authenticated);
    }
    @Test public void fenceIsSynchronousClosesScopesAndSkipsDurableWipeAfterNewLogin() throws Exception {
        final AtomicInteger cleared = new AtomicInteger();
        SessionStore store = new SessionStore(new Memory() {
            @Override public void clear() { cleared.incrementAndGet(); stored = null; }
        });
        store.save(session(USER, SID, "one"));
        AtomicInteger closed = new AtomicInteger(); store.addCleanup(closed::incrementAndGet);
        long fence = store.fence();
        assertNull(store.token()); assertFalse(store.snapshot().authenticated);
        assertEquals(1, closed.get());
        assertEquals(0, cleared.get());
        String next = UUID.randomUUID().toString();
        store.save(session(USER, next, "next"));
        AtomicReference<RuntimeException> outcome = new AtomicReference<>(); AtomicInteger completed = new AtomicInteger();
        store.clearDurable(fence, value -> { completed.incrementAndGet(); outcome.set(value); });
        assertEquals(1, completed.get()); assertNull(outcome.get());
        assertEquals(0, cleared.get());
        assertEquals(next, store.sessionId()); assertNotNull(store.token());
    }
    @Test public void clearDurableWipesWhenGenerationMatchesAndReportsFailure() throws Exception {
        final AtomicInteger cleared = new AtomicInteger();
        SessionStore store = new SessionStore(new Memory() {
            @Override public void clear() throws Exception { cleared.incrementAndGet(); throw new java.io.IOException("disk full"); }
        });
        store.save(session(USER, SID, "one"));
        long fence = store.fence();
        AtomicReference<RuntimeException> outcome = new AtomicReference<>();
        store.clearDurable(fence, outcome::set);
        assertEquals(1, cleared.get());
        assertNotNull(outcome.get());
        assertTrue(outcome.get().getCause() instanceof java.io.IOException);
    }
    @Test public void fenceIfCurrentRefusesMismatchedSessionAndAcceptsCurrent() throws Exception {
        store.save(session(USER, SID, "one"));
        assertTrue(store.fenceIfCurrent(UUID.randomUUID().toString()) < 0);
        assertTrue(store.snapshot().authenticated);
        long fence = store.fenceIfCurrent(SID);
        assertTrue(fence >= 0);
        assertFalse(store.snapshot().authenticated);
        assertNull(store.token());
    }
}
