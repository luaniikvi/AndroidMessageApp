package com.example.androidmessageapp.core.network;

import androidx.arch.core.executor.ArchTaskExecutor;
import androidx.arch.core.executor.TaskExecutor;
import com.example.androidmessageapp.feature.chat.data.ChatSession;
import com.example.androidmessageapp.feature.chat.data.SessionScope;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import static org.junit.Assert.*;

/** Real graph and SessionStore; connection starts are queued, never real provider traffic. */
public class ChatSessionTest {
    private final String user = id(), sid = id(), room = id();
    private final List<Runnable> io = new ArrayList<>();
    private SessionStore store;
    private HttpApi api;
    private ChatSession graph;

    @Before public void before() throws Exception {
        ArchTaskExecutor.getInstance().setDelegate(new TaskExecutor() {
            public void executeOnDiskIO(Runnable action) { action.run(); }
            public void postToMainThread(Runnable action) { action.run(); }
            public boolean isMainThread() { return true; }
        });
        store = emptyStore();
        store.save(session(user, sid, "initial"));
        api = new HttpApi("https://chat.example:9443/api/v1/", store);
    }
    @After public void after() throws Exception {
        if (graph != null) {
            graph.close(); graph.disposal().toCompletableFuture().get(3, TimeUnit.SECONDS);
        }
        store.clear(); api.close();
        ArchTaskExecutor.getInstance().setDelegate(null);
    }
    private ChatSession open() {
        return ChatSession.open(store, api, io::add, Runnable::run, Clock.systemUTC());
    }

    @Test public void repeatedOpenSharesGraphRepositoryAndSingleConnectionStart() {
        graph = open();
        assertSame(graph, open());
        assertEquals(1, io.size());
        assertSame(graph.repository.conversation(graph.scope, room),
                open().repository.conversation(open().scope, room));
        graph.realtime.open(room);
        graph.realtime.open(room);
        assertEquals(1, io.size());
    }

    @Test public void refreshKeepsGraphAndActivation() throws Exception {
        graph = open(); SessionScope scope = graph.scope;
        assertTrue(store.replaceRefresh(store.generation(), store.identityEpoch(), session(user, sid, "rotated")));
        assertSame(graph, open()); assertSame(scope, graph.scope); assertTrue(graph.isActive());
        assertEquals(1, io.size());
    }

    @Test public void logoutInvalidatesRowsAndQueuedConnectionBeforeItStarts() {
        graph = open();
        com.example.androidmessageapp.feature.chat.data.ChatRepository.Conversation chat =
                graph.repository.conversation(graph.scope, room);
        graph.realtime.open(room);
        store.clear();
        assertFalse(graph.isActive()); assertFalse(chat.snapshot().active);
        for (Runnable action : new ArrayList<>(io)) action.run();
        assertFalse(graph.realtime.isOnline());
        assertThrows(IllegalStateException.class, this::open);
        assertThrows(IllegalStateException.class, () -> graph.realtime.open(room));
    }

    @Test public void accountReplacementClosesOldGraphAndNeverReusesScope() throws Exception {
        graph = open(); ChatSession old = graph;
        store.save(session(id(), id(), "replacement"));
        assertFalse(old.isActive());
        graph = open();
        assertNotSame(old, graph); assertNotSame(old.scope, graph.scope);
        assertEquals(store.userId(), graph.scope.userId);
        old.close(); assertSame(graph, open());
    }

    @Test public void sameUserNewSessionStillReplacesGraph() throws Exception {
        graph = open(); ChatSession old = graph;
        store.save(session(user, id(), "new-login"));
        assertFalse(old.isActive()); graph = open(); assertNotSame(old, graph);
    }

    @Test public void explicitDisposeAllowsRetryWithoutLoggingOut() {
        graph = open(); ChatSession old = graph;
        graph.close(); graph.close();
        assertTrue(store.snapshot().authenticated);
        graph = open(); assertNotSame(old, graph); assertTrue(graph.isActive());
    }

    @Test public void rejectedStartCleansGraphSoRetryCanOpen() {
        assertThrows(RejectedExecutionException.class, () -> ChatSession.open(store, api,
                action -> { throw new RejectedExecutionException(); }, Runnable::run, Clock.systemUTC()));
        graph = open(); assertTrue(graph.isActive()); assertEquals(1, io.size());
    }

    @Test public void differentHttpClientCannotReuseExistingGraph() {
        graph = open();
        try (HttpApi other = new HttpApi("https://other.example/api/v1/", store)) {
            assertThrows(IllegalStateException.class, () -> ChatSession.open(store, other,
                    io::add, Runnable::run, Clock.systemUTC()));
        }
        assertSame(graph, open()); assertEquals(1, io.size());
    }

    @Test public void socketOriginComesFromHttpAndMismatchedStoreIsRejected() {
        assertEquals("https://chat.example:9443", api.sessionOrigin(store).toString());
        assertThrows(IllegalArgumentException.class, () -> ChatSession.open(emptyStore(), api,
                io::add, Runnable::run, Clock.systemUTC()));
        assertTrue(io.isEmpty());
    }

    @Test public void logoutNeverWaitsForCoordinatorLockWhileHoldingStore() throws Exception {
        graph = open();
        CountDownLatch held = new CountDownLatch(1), release = new CountDownLatch(1);
        ExecutorService threads = Executors.newFixedThreadPool(2);
        java.util.concurrent.Future<?> owner = threads.submit(() -> {
            synchronized (graph.realtime) {
                held.countDown();
                try { assertTrue(release.await(3, TimeUnit.SECONDS)); }
                catch (InterruptedException error) { throw new AssertionError(error); }
            }
        });
        try {
            assertTrue(held.await(2, TimeUnit.SECONDS));
            threads.submit(store::clear).get(2, TimeUnit.SECONDS);
            assertFalse(graph.isActive());
            assertFalse(graph.repository.isActive(graph.scope));
            assertThrows(IllegalStateException.class,
                    () -> graph.repository.conversation(graph.scope, room));
        } finally { release.countDown(); threads.shutdown(); }
        owner.get(2, TimeUnit.SECONDS);
        graph.disposal().toCompletableFuture().get(2, TimeUnit.SECONDS);
    }

    @Test public void queuedContractStateCannotPublishAfterLogout() {
        List<Runnable> main = new ArrayList<>();
        graph = ChatSession.open(store, api, io::add, main::add, Clock.systemUTC());
        assertFalse(main.isEmpty());
        store.clear();
        for (Runnable action : new ArrayList<>(main)) action.run();
        assertEquals(com.example.androidmessageapp.core.contracts.RealtimeClient.ConnectionState.DISCONNECTED,
                graph.client.connectionState().getValue());
    }

    private static SessionStore emptyStore() {
        return new SessionStore(new SessionStore.Persistence() {
            public JSONObject read() { return null; }
            public void write(JSONObject value) { }
            public void clear() { }
        });
    }
    private static String id() { return UUID.randomUUID().toString(); }
    private static JSONObject session(String user, String sid, String rotation) throws Exception {
        String payload = new JSONObject().put("sub", user).put("sid", sid).toString();
        String token = "header." + Base64.getUrlEncoder().withoutPadding()
                .encodeToString(payload.getBytes(StandardCharsets.UTF_8)) + "." + rotation;
        return new JSONObject().put("user", new JSONObject().put("id", user))
                .put("accessToken", token).put("refreshToken", "test-refresh")
                .put("accessExpiresAt", "2099-01-01T00:00:00Z")
                .put("refreshExpiresAt", "2099-02-01T00:00:00Z");
    }
}
