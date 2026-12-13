package com.example.androidmessageapp.foundation.realtime;

import static org.junit.Assert.*;
import com.example.androidmessageapp.foundation.contracts.Subscription;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import org.json.JSONObject;
import org.junit.Test;

public class SocketIoConnectionTest {
    private static JSONObject body(String id) throws Exception { return new JSONObject().put("requestId", id); }
    private static JSONObject ok(String id) throws Exception {
        return body(id).put("ok", true).put("data", new JSONObject().put("subscribed", true));
    }

    @Test public void productionRequiresHttpsOrigin() {
        for (String uri : new String[]{"http://localhost", "https://user:secret@host", "https://host/api/v1",
                "https://host?token=x", "https://host/#fragment", "file:///v1"}) {
            assertThrows(IllegalArgumentException.class, () -> SocketIoConnection.namespace(URI.create(uri)));
        }
        assertEquals("https://host:9443/v1", SocketIoConnection.namespace(URI.create("https://host:9443/")).toString());
    }

    @Test public void nativeEngineRejectsDisconnectedCommandWithoutBuffering() throws Exception {
        JavaSocketIoEngine engine = new JavaSocketIoEngine(URI.create("https://localhost:1/v1"), "test-token");
        BlockingQueue<String> failures = new LinkedBlockingQueue<>();
        AtomicInteger replies = new AtomicInteger();
        try {
            // Deliberately do not start: this exercises the real library event thread without
            // contacting a server. A disconnected emit must fail instead of entering its buffer.
            engine.emit("call.signal", body("a"), args -> replies.incrementAndGet(), failures::add);
            assertEquals("DISCONNECTED", failures.poll(2, TimeUnit.SECONDS));
            assertEquals(0, replies.get());
        } finally { engine.close(); }
    }

    @Test public void nativeDisconnectReasonsReachCoordinatorAsValidatedCodes() {
        assertEquals("SERVER_DISCONNECT", JavaSocketIoEngine.disconnectCode(new Object[]{"io server disconnect"}));
        assertEquals("TRANSPORT_FAILURE", JavaSocketIoEngine.disconnectCode(new Object[]{"transport close"}));
        assertEquals("TRANSPORT_FAILURE", JavaSocketIoEngine.disconnectCode(new Object[]{"ping timeout"}));
        assertEquals("DISCONNECTED", JavaSocketIoEngine.disconnectCode(new Object[]{"io client disconnect"}));
        assertEquals("DISCONNECTED", JavaSocketIoEngine.disconnectCode(new Object[]{"private reason"}));
        assertEquals("DISCONNECTED", JavaSocketIoEngine.disconnectCode(null));
    }

    @Test public void nativeHandshakeErrorsExposeOnlyValidatedCode() throws Exception {
        JSONObject error = new JSONObject().put("message", "private")
                .put("data", new JSONObject().put("code", "TOKEN_EXPIRED"));
        assertEquals("TOKEN_EXPIRED", JavaSocketIoEngine.connectionError(new Object[]{error}));
        error.getJSONObject("data").put("code", "private token value");
        assertEquals("TRANSPORT_FAILURE", JavaSocketIoEngine.connectionError(new Object[]{error}));
        assertEquals("TRANSPORT_FAILURE", JavaSocketIoEngine.connectionError(new Object[]{new Exception("private")}));
        assertEquals("TRANSPORT_FAILURE", JavaSocketIoEngine.connectionError(null));
    }

    @Test public void closeSuppressesCallbacksAlreadyQueuedOnWorker() throws Exception {
        FakeEngine engine = new FakeEngine();
        CountDownLatch entered = new CountDownLatch(1), release = new CountDownLatch(1);
        AtomicInteger events = new AtomicInteger();
        SocketIoConnection connection = new SocketIoConnection(engine, new SocketIoConnection.Listener() {
            public void connected() {
                entered.countDown();
                try { assertTrue(release.await(2, TimeUnit.SECONDS)); }
                catch (InterruptedException failure) { throw new AssertionError(failure); }
            }
            public void disconnected(String code) { events.incrementAndGet(); }
            public void event(JSONObject value) { events.incrementAndGet(); }
        }, 1000);
        try {
            assertTrue(entered.await(2, TimeUnit.SECONDS));
            Result result = new Result();
            connection.command("typing.set", body("a"), result);
            engine.events.disconnected("SESSION_REVOKED");
            connection.close();
            release.countDown();
            assertTrue(engine.closed.await(2, TimeUnit.SECONDS));
            assertEquals(0, result.calls.get());
            assertEquals(0, events.get());
            assertTrue(engine.acks.isEmpty());
        } finally { release.countDown(); connection.close(); }
    }

    @Test public void correlatedAckDeliversExactlyOnce() throws Exception {
        try (Harness h = new Harness(1000)) {
            Result result = new Result();
            h.connection.command("conversation.subscribe", body("a"), result);
            Consumer<Object[]> ack = h.engine.next();
            ack.accept(new Object[]{ok("a")});
            result.await();
            ack.accept(new Object[]{ok("a")});
            h.drain();
            assertEquals(1, result.calls.get());
            assertNull(result.error);
            assertTrue(((JSONObject) result.data).getBoolean("subscribed"));
        }
    }

    @Test public void malformedAndForeignAcksFailExplicitly() throws Exception {
        List<Object[]> cases = new ArrayList<>();
        cases.add(new Object[]{ok("other")});
        cases.add(new Object[]{body("a").put("ok", "true").put("data", JSONObject.NULL)});
        cases.add(new Object[]{body("a").put("ok", true)});
        cases.add(new Object[]{body("a").put("ok", false).put("error", new JSONObject().put("code", "secret payload"))});
        cases.add(new Object[]{"raw secret"});
        cases.add(new Object[]{});
        cases.add(new Object[]{ok("a"), ok("a")});
        for (Object[] invalid : cases) {
            try (Harness h = new Harness(1000)) {
                Result result = new Result();
                h.connection.command("typing.set", body("a"), result);
                h.engine.next().accept(invalid);
                result.await();
                assertEquals("INVALID_RESPONSE", result.error);
                assertNull(result.data);
            }
        }
    }

    @Test public void errorCodeDoesNotRetryCommand() throws Exception {
        try (Harness h = new Harness(1000)) {
            Result result = new Result();
            h.connection.command("call.signal", body("a"), result);
            h.engine.next().accept(new Object[]{body("a").put("ok", false)
                    .put("error", new JSONObject().put("code", "TOKEN_EXPIRED").put("message", "private"))});
            result.await();
            h.drain();
            assertEquals("TOKEN_EXPIRED", result.error);
            assertEquals(0, h.engine.acks.size());
        }
    }

    @Test public void timeoutAndLateAckDeliverOnce() throws Exception {
        try (Harness h = new Harness(30)) {
            Result result = new Result();
            h.connection.command("typing.set", body("a"), result);
            Consumer<Object[]> ack = h.engine.next();
            result.await();
            assertEquals("ACK_TIMEOUT", result.error);
            ack.accept(new Object[]{ok("a")});
            h.drain();
            assertEquals(1, result.calls.get());
        }
    }

    @Test public void cancellationSuppressesAckAndAllowsRequestIdReuse() throws Exception {
        try (Harness h = new Harness(1000)) {
            Result cancelled = new Result();
            Subscription wait = h.connection.command("typing.set", body("a"), cancelled);
            Consumer<Object[]> stale = h.engine.next();
            wait.close(); wait.close();
            Result current = new Result();
            h.connection.command("typing.set", body("a"), current);
            Consumer<Object[]> ack = h.engine.next();
            stale.accept(new Object[]{ok("a")});
            ack.accept(new Object[]{ok("a")});
            current.await();
            h.drain();
            assertEquals(0, cancelled.calls.get());
            assertEquals(1, current.calls.get());
        }
    }

    @Test public void disconnectFailsPendingAndReconnectAllowsNewCommands() throws Exception {
        try (Harness h = new Harness(1000)) {
            Result first = new Result();
            h.connection.command("conversation.subscribe", body("a"), first);
            Consumer<Object[]> stale = h.engine.next();
            h.engine.events.disconnected("raw private error");
            first.await();
            assertEquals("DISCONNECTED", first.error);
            h.engine.events.connected();
            Result second = new Result();
            h.connection.command("conversation.subscribe", body("a"), second);
            Consumer<Object[]> ack = h.engine.next();
            stale.accept(new Object[]{ok("a")});
            ack.accept(new Object[]{ok("a")});
            second.await();
            assertNull(second.error);
            assertEquals(1, first.calls.get());
        }
    }

    @Test public void duplicateRequestDoesNotReplaceFirstWaiter() throws Exception {
        try (Harness h = new Harness(1000)) {
            Result first = new Result(), duplicate = new Result();
            h.connection.command("typing.set", body("a"), first);
            Consumer<Object[]> ack = h.engine.next();
            h.connection.command("typing.set", body("a"), duplicate);
            duplicate.await();
            assertEquals("DUPLICATE_REQUEST", duplicate.error);
            ack.accept(new Object[]{ok("a")}); first.await();
            assertNull(first.error);
        }
    }

    @Test public void closeSuppressesPendingAndEngineEvents() throws Exception {
        Harness h = new Harness(1000);
        Result result = new Result();
        h.connection.command("typing.set", body("a"), result);
        Consumer<Object[]> ack = h.engine.next();
        h.close();
        ack.accept(new Object[]{ok("a")});
        h.engine.events.connected();
        h.engine.events.disconnected("SESSION_REVOKED");
        h.connection.command("typing.set", body("b"), result);
        assertEquals(0, result.calls.get());
        assertEquals(1, h.connected.get());
        assertEquals(0, h.errors.size());
    }

    @Test public void eventEnvelopeMustMatchTransportName() throws Exception {
        try (Harness h = new Harness(1000)) {
            JSONObject event = new JSONObject().put("eventId", "00000000-0000-4000-8000-000000000001")
                    .put("version", 1).put("type", "session.revoked").put("occurredAt", "2026-12-11T00:00:00Z")
                    .put("conversationId", JSONObject.NULL).put("data", new JSONObject());
            h.engine.events.event("session.revoked", event);
            assertEquals("session.revoked", h.events.poll(2, TimeUnit.SECONDS).getString("type"));
            h.engine.events.event("message.created", event);
            assertEquals("INVALID_RESPONSE", h.errors.poll(2, TimeUnit.SECONDS));
            assertTrue(h.events.isEmpty());
        }
    }

    private static final class Result implements SocketIoConnection.Reply {
        final CountDownLatch done = new CountDownLatch(1);
        final AtomicInteger calls = new AtomicInteger();
        volatile Object data;
        volatile String error;
        public void complete(Object data, String error) {
            this.data = data; this.error = error; calls.incrementAndGet(); done.countDown();
        }
        void await() throws Exception { assertTrue("reply timed out", done.await(2, TimeUnit.SECONDS)); }
    }
    private static final class FakeEngine implements SocketIoConnection.Engine {
        volatile Events events;
        final BlockingQueue<Consumer<Object[]>> acks = new LinkedBlockingQueue<>();
        final CountDownLatch closed = new CountDownLatch(1);
        public void start(Events events) { this.events = events; events.connected(); }
        public void emit(String name, JSONObject body, Consumer<Object[]> ack, Consumer<String> failure) { acks.add(ack); }
        public void close() { closed.countDown(); }
        Consumer<Object[]> next() throws Exception {
            Consumer<Object[]> ack = acks.poll(2, TimeUnit.SECONDS); assertNotNull("command not sent", ack); return ack;
        }
    }
    private static final class Harness implements AutoCloseable {
        final FakeEngine engine = new FakeEngine();
        final AtomicInteger connected = new AtomicInteger();
        final BlockingQueue<String> errors = new LinkedBlockingQueue<>();
        final BlockingQueue<JSONObject> events = new LinkedBlockingQueue<>();
        final SocketIoConnection connection;
        Harness(long timeout) throws Exception {
            CountDownLatch ready = new CountDownLatch(1);
            connection = new SocketIoConnection(engine, new SocketIoConnection.Listener() {
                public void connected() { connected.incrementAndGet(); ready.countDown(); }
                public void disconnected(String code) { errors.add(code); }
                public void event(JSONObject event) { events.add(event); }
            }, timeout);
            assertTrue(ready.await(2, TimeUnit.SECONDS));
        }
        void drain() throws Exception {
            Result barrier = new Result();
            connection.command("typing.set", body("barrier"), barrier);
            engine.next().accept(new Object[]{ok("barrier")}); barrier.await();
        }
        public void close() throws Exception {
            connection.close(); connection.close();
            assertTrue("engine not closed", engine.closed.await(2, TimeUnit.SECONDS));
        }
    }
}
