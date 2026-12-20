package com.example.androidmessageapp.feature.chat.data.remote;

import com.example.androidmessageapp.feature.chat.data.*;
import com.example.androidmessageapp.core.realtime.SocketIoConnection;
import java.util.*;
import org.json.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class SessionChatSocketTest {
    static final String USER = "00000000-0000-4000-8000-000000000001";
    static final String ROOM = "00000000-0000-4000-8000-000000000010";
    static final String SID = "00000000-0000-4000-8000-000000000099";
    final SessionScope scope = new SessionScope(USER, 1);
    final Credentials credentials = new Credentials();
    final List<Wire> wires = new ArrayList<>();
    final Listener listener = new Listener();
    final Retries scheduler = new Retries();
    final SessionChatSocket socket = new SessionChatSocket(credentials, scope, (token, events) -> {
        Wire wire = new Wire(token, events); wires.add(wire); return wire;
    }, scheduler);
    static class Credentials implements SessionChatSocket.Credentials {
        boolean active = true; String token = "first"; Runnable cleanup;
        int refreshes, revoked, removed, cancelled;
        long expiry = Long.MAX_VALUE;
        public long expiresAtMillis() { return expiry; }
        ChatApi.Callback<Boolean> completion;
        public String sessionId() { return SID; }
        public boolean active() { return active; }
        public String token() { return token; }
        public Subscription cleanup(Runnable close) { cleanup = close; return () -> removed++; }
        public Subscription refresh(ChatApi.Callback<Boolean> callback) {
            refreshes++; completion = callback; return () -> cancelled++;
        }
        public void revoke() { revoked++; logout(); }
        void logout() { active = false; cleanup.run(); }
        void refreshed() { token = "second"; completion.onSuccess(true); }
    }
    static class Listener implements RealtimePorts.Listener {
        int connected, events; List<String> failures = new ArrayList<>();
        public void connected() { connected++; }
        public void disconnected(ChatFailure failure) { failures.add(failure.code); }
        public void event(RealtimePorts.Event event) { events++; }
    }
    static class Retries implements SessionChatSocket.Scheduler {
        static class Task implements Subscription {
            final long delay; final Runnable runnable; boolean cancelled;
            Task(long delay, Runnable runnable) { this.delay = delay; this.runnable = runnable; }
            public void close() { cancelled = true; }
            void run() { if (!cancelled) runnable.run(); }
        }
        final List<Task> tasks = new ArrayList<>();
        boolean closed;
        public Subscription schedule(long delay, Runnable runnable) {
            Task task = new Task(delay, runnable); tasks.add(task); return task;
        }
        public void close() { closed = true; }
    }
    static class Wire implements SessionChatSocket.Wire {
        final String token; final SocketIoConnection.Listener events;
        boolean closed; int commands, cancels; String command; JSONObject body; SocketIoConnection.Reply reply;
        Wire(String token, SocketIoConnection.Listener events) { this.token = token; this.events = events; }
        public Subscription command(String name, JSONObject body, SocketIoConnection.Reply reply) {
            this.command = name; this.body = body; this.reply = reply; commands++; return () -> cancels++;
        }
        public void close() { closed = true; }
        void ack() throws Exception { reply.complete(new JSONObject().put("conversationId", ROOM), null); }
    }
    static class Result implements ChatApi.Callback<Boolean> {
        int calls; String error; Boolean value;
        public void onSuccess(Boolean value) { calls++; this.value = value; }
        public void onFailure(ChatFailure failure) { calls++; error = failure.code; }
    }
    Wire connect() { socket.connect(scope, listener); Wire wire = wires.get(0); wire.events.connected(); return wire; }
    Subscription subscribe(Result result) { return socket.command("conversation.subscribe", "request", ROOM, null, null, result); }
    JSONObject revoked(String sid) throws Exception {
        return new JSONObject().put("version", 1).put("eventId", ROOM).put("type", "session.revoked")
                .put("conversationId", JSONObject.NULL).put("occurredAt", "2026-12-11T00:00:00Z")
                .put("data", new JSONObject().put("sessionId", sid));
    }

    @Test public void renewsTwoMinutesEarlyAndKeepsTheSameWire() throws Exception {
        credentials.expiry = System.currentTimeMillis() + 900_000L;
        Wire wire = connect();
        Retries.Task due = scheduler.tasks.get(0);
        assertTrue(due.delay > 775_000L && due.delay <= 780_000L);
        due.run();
        assertEquals(1, credentials.refreshes);
        credentials.refreshed();
        assertEquals("auth.refresh", wire.command);
        assertEquals("second", wire.body.getString("accessToken"));
        assertFalse(wire.body.has("refreshToken"));
        wire.reply.complete(new JSONObject().put("expiresAt", java.time.Instant.ofEpochMilli(credentials.expiry).toString()), null);
        assertTrue(listener.failures.isEmpty());
        assertEquals(1, listener.connected); assertEquals(1, wires.size());
        assertFalse(wire.closed); assertEquals(2, scheduler.tasks.size());
        Result result = new Result(); subscribe(result); wire.ack(); assertTrue(result.value);
    }

    @Test public void weekOldAccessIsRefreshedBeforeFirstHandshake() {
        credentials.expiry = System.currentTimeMillis() - 7 * 86400_000L;
        socket.connect(scope, listener);
        assertTrue(wires.isEmpty()); assertEquals(1, credentials.refreshes);
        credentials.expiry = System.currentTimeMillis() + 900_000L;
        credentials.refreshed();
        assertEquals("second", wires.get(0).token);
        wires.get(0).events.connected(); assertTrue(listener.failures.isEmpty());
    }

    @Test public void httpRotationUsesExistingCredentialWithoutAnotherRefresh() throws Exception {
        Wire wire = connect(); credentials.token = "rotated";
        socket.foreground(); socket.foreground();
        assertEquals(0, credentials.refreshes); assertEquals(1, wire.commands);
        assertEquals("rotated", wire.body.getString("accessToken"));
        wire.reply.complete(null, "ACK_TIMEOUT");
        assertTrue(wire.closed); assertEquals("rotated", wires.get(1).token);
        assertEquals(0, credentials.refreshes);
    }

    @Test public void offlineRenewalRetriesWithoutClosingHealthyWireAndLogoutFencesCallback() {
        credentials.expiry = System.currentTimeMillis() + 900_000L;
        Wire wire = connect(); scheduler.tasks.get(0).run();
        credentials.completion.onFailure(new ChatFailure("OFFLINE"));
        assertTrue(listener.failures.isEmpty()); assertFalse(wire.closed);
        assertEquals(15_000L, scheduler.tasks.get(1).delay);
        scheduler.tasks.get(1).run(); assertEquals(2, credentials.refreshes);
        credentials.logout(); credentials.refreshed();
        assertTrue(wire.closed); assertEquals(0, wire.commands); assertEquals(1, wires.size());
    }

    @Test public void backgroundExpiryWaitsUntilResume() {
        Networks networks = new Networks();
        SessionChatSocket owned = networked(networks);
        credentials.expiry = System.currentTimeMillis() + 900_000L;
        owned.connect(scope, listener); Wire wire = wires.get(0); wire.events.connected();
        networks.visible = false; scheduler.tasks.get(0).run();
        wire.events.disconnected("SERVER_DISCONNECT");
        assertEquals(0, credentials.refreshes);
        networks.visible = true; owned.foreground(); owned.foreground();
        assertEquals(1, credentials.refreshes);
        credentials.refreshed(); assertEquals("second", wires.get(1).token);
    }

    @Test public void oneCoordinatorOwnsSingleConnectionAndScope() {
        Wire wire = connect();
        assertEquals("first", wire.token); assertEquals(1, listener.connected);
        assertThrows(IllegalStateException.class, () -> socket.connect(scope, listener));
        assertThrows(IllegalStateException.class, () -> socket.connect(new SessionScope(USER, 1), listener));
        assertEquals(1, wires.size());
        socket.close(); socket.close(); assertTrue(wire.closed); assertEquals(1, credentials.removed);
    }
    @Test public void logoutClosesConnectionAndRejectsLateCallbacks() throws Exception {
        Wire wire = connect(); Result result = new Result(); subscribe(result);
        credentials.logout(); wire.ack(); wire.events.connected(); wire.events.event(revoked(SID));
        assertTrue(wire.closed); assertEquals(0, result.calls); assertEquals(1, listener.connected);
        assertEquals(0, listener.events); assertEquals(0, credentials.revoked);
        Result denied = new Result(); subscribe(denied); assertEquals("SESSION_REVOKED", denied.error);
        assertEquals(1, wire.commands);
    }
    @Test public void refreshReplacesWireWithoutReplayingCommandsOrChangingScope() throws Exception {
        Wire first = connect(); Result pending = new Result(); subscribe(pending);
        first.events.disconnected("TOKEN_EXPIRED"); first.events.disconnected("TOKEN_EXPIRED");
        assertEquals(1, credentials.refreshes); assertTrue(first.closed);
        first.ack(); first.events.connected(); assertEquals(0, pending.calls); assertEquals(1, listener.connected);
        Result blocked = new Result(); subscribe(blocked); assertEquals("DISCONNECTED", blocked.error);
        credentials.refreshed(); assertEquals(2, wires.size()); Wire second = wires.get(1);
        assertEquals("second", second.token); assertEquals(0, second.commands);
        second.events.connected(); assertEquals(2, listener.connected);
        first.events.disconnected("SESSION_REVOKED"); assertEquals(0, credentials.revoked);
        Result result = new Result(); subscribe(result); second.ack(); assertEquals(Boolean.TRUE, result.value);
        socket.close();
    }
    @Test public void lateRefreshAfterAccountReplacementCannotConnect() {
        Wire wire = connect(); wire.events.disconnected("TOKEN_EXPIRED");
        credentials.logout(); credentials.refreshed(); assertEquals(1, wires.size());
        assertEquals(1, credentials.cancelled);
    }
    @Test public void onlyExpiryRefreshesAndFailedRefreshIsExplicit() {
        Wire wire = connect(); wire.events.disconnected("TRANSPORT_FAILURE");
        assertEquals(0, credentials.refreshes); assertFalse(wire.closed);
        wire.events.connected(); assertEquals(2, listener.connected);
        wire.events.disconnected("TOKEN_EXPIRED");
        credentials.completion.onFailure(new ChatFailure("AUTH_REQUIRED"));
        assertEquals(1, credentials.revoked); assertTrue(wire.closed);
        assertTrue(listener.failures.contains("AUTH_REQUIRED"));
    }
    @Test public void consecutiveExpiredHandshakeStopsRefreshLoop() {
        connect().events.disconnected("TOKEN_EXPIRED"); credentials.refreshed();
        wires.get(1).events.disconnected("TOKEN_EXPIRED");
        assertEquals(1, credentials.refreshes); assertEquals(1, credentials.revoked);
        assertTrue(wires.get(1).closed);
    }
    @Test public void ackCorrelationCancellationAndDuplicateDelivery() throws Exception {
        Wire wire = connect(); Result cancelled = new Result(); Subscription handle = subscribe(cancelled);
        handle.close(); wire.ack(); assertEquals(0, cancelled.calls); assertEquals(1, wire.cancels);
        Result invalid = new Result(); subscribe(invalid);
        wire.reply.complete(new JSONObject().put("conversationId", USER), null);
        wire.ack(); assertEquals("INVALID_RESPONSE", invalid.error); assertEquals(1, invalid.calls);
        Result good = new Result(); subscribe(good); wire.ack(); wire.ack();
        assertEquals(1, good.calls); assertEquals(Boolean.TRUE, good.value); socket.close();
    }
    @Test public void commandExpiryIsNotReplayed() {
        Wire wire = connect(); Result result = new Result(); subscribe(result);
        wire.reply.complete(null, "TOKEN_EXPIRED"); assertEquals("TOKEN_EXPIRED", result.error);
        assertEquals(1, credentials.refreshes); credentials.refreshed();
        assertEquals(0, wires.get(1).commands); socket.close();
    }
    @Test public void closeDuringExpiryNotificationDoesNotStartRefresh() {
        RealtimePorts.Listener closing = new Listener() {
            public void disconnected(ChatFailure failure) { socket.close(); }
        };
        socket.connect(scope, closing);
        wires.get(0).events.disconnected("TOKEN_EXPIRED");
        assertEquals(0, credentials.refreshes); assertTrue(wires.get(0).closed);
    }
    @Test public void serverExpiryDisconnectReauthenticatesTwiceWithoutHttpAssist() {
        Wire first = connect();
        first.events.disconnected("SERVER_DISCONNECT");
        assertEquals(1, credentials.refreshes); assertTrue(first.closed);
        credentials.refreshed(); assertEquals(2, wires.size());
        Wire second = wires.get(1); second.events.connected();
        second.events.disconnected("SERVER_DISCONNECT");
        assertEquals(2, credentials.refreshes); assertTrue(second.closed);
        credentials.refreshed(); assertEquals(3, wires.size());
        wires.get(2).events.connected();
        assertEquals(3, listener.connected); assertEquals(0, credentials.revoked);
        assertFalse(scheduler.closed); assertTrue(scheduler.tasks.isEmpty());
    }
    @Test public void transientRefreshFailureRetriesWithBackoffThenRecovers() {
        Wire wire = connect(); wire.events.disconnected("TOKEN_EXPIRED");
        credentials.completion.onFailure(new ChatFailure("NETWORK_ERROR"));
        assertEquals(1, scheduler.tasks.size()); assertEquals(1000L, scheduler.tasks.get(0).delay);
        assertEquals("NETWORK_ERROR", listener.failures.get(listener.failures.size() - 1));
        assertEquals(0, credentials.revoked);
        scheduler.tasks.get(0).run();
        assertEquals(2, credentials.refreshes); credentials.refreshed();
        assertEquals(2, wires.size()); wires.get(1).events.connected();
        assertEquals(2, listener.connected); assertFalse(scheduler.closed);
    }
    @Test public void logoutCancelsPendingReauthenticationRetry() {
        Wire wire = connect(); wire.events.disconnected("TOKEN_EXPIRED");
        credentials.completion.onFailure(new ChatFailure("OFFLINE"));
        assertEquals(1, scheduler.tasks.size());
        credentials.logout();
        assertTrue(scheduler.tasks.get(0).cancelled); assertTrue(scheduler.closed);
        scheduler.tasks.get(0).run();
        assertEquals(1, credentials.refreshes); assertEquals(1, wires.size());
        assertEquals(1, listener.connected);
    }
    @Test public void longOutageCapsDelayAndRecoversWithoutRestart() {
        connect().events.disconnected("TOKEN_EXPIRED");
        for (int i = 0; i < 12; i++) {
            credentials.completion.onFailure(new ChatFailure("NETWORK_ERROR"));
            assertFalse(scheduler.closed);
            assertEquals(Math.min(30000L, 1000L << i), scheduler.tasks.get(i).delay);
            scheduler.tasks.get(i).run();
        }
        credentials.refreshed();
        wires.get(1).events.connected();
        assertEquals(2, listener.connected);
        assertEquals(0, credentials.revoked);
        socket.close();
    }
    @Test public void restoredNetworkRetriesRefreshOnceWithoutReusingExpiredToken() {
        Networks networks = new Networks();
        SessionChatSocket client = networked(networks);
        client.connect(scope, listener);
        wires.get(0).events.connected();
        wires.get(0).events.disconnected("TOKEN_EXPIRED");
        networks.reachable(true);
        assertEquals(1, wires.size());
        networks.reachable(false);
        credentials.completion.onFailure(new ChatFailure("OFFLINE"));
        networks.reachable(true);
        networks.reachable(true);
        scheduler.tasks.get(0).run();
        assertEquals(2, credentials.refreshes);
        assertEquals(1, wires.size());
        credentials.refreshed();
        assertEquals("second", wires.get(1).token);
        client.close();
    }
    @Test public void capabilityChangeDoesNotCancelRecoveryOfDisconnectedWire() {
        Networks networks = new Networks();
        SessionChatSocket client = networked(networks);
        client.connect(scope, listener);
        wires.get(0).events.connected();
        wires.get(0).events.disconnected("TRANSPORT_FAILURE");
        networks.reachable(true);
        scheduler.tasks.get(0).run();
        assertEquals(2, wires.size());
        client.close();
    }
    @Test public void foregroundReopensOnlyDroppedWireAndDoesNotStackAttempts() {
        Wire first = connect();
        socket.foreground();
        assertEquals(1, wires.size());
        first.events.disconnected("TRANSPORT_FAILURE");
        first.events.disconnected("TRANSPORT_FAILURE");
        assertEquals(1, scheduler.tasks.size());
        socket.foreground();
        socket.foreground();
        scheduler.tasks.get(0).run();
        assertEquals(2, wires.size());
        assertTrue(first.closed);
        wires.get(1).events.connected();
        assertEquals(2, listener.connected);
        socket.close();
    }
    @Test public void transportFailureRecoversWithoutProcessRestart() throws Exception {
        Wire wire = connect(); Result pending = new Result(); subscribe(pending);
        wire.events.disconnected("TRANSPORT_FAILURE");
        assertEquals("TRANSPORT_FAILURE", listener.failures.get(0));
        assertEquals(1, scheduler.tasks.size());
        int before = wires.size();
        scheduler.tasks.get(0).run();
        assertEquals(before + 1, wires.size());
        Wire rebuilt = wires.get(wires.size() - 1);
        assertFalse("Recovery must keep the session", scheduler.closed);
        assertTrue(wire.closed);
        rebuilt.events.connected();
        assertEquals(2, listener.connected);
        assertEquals("TRANSPORT_FAILURE", listener.failures.get(0));
        // The recovered transport takes commands again instead of answering DISCONNECTED.
        Result result = new Result(); subscribe(result); rebuilt.ack();
        assertEquals(Boolean.TRUE, result.value);
    }
    @Test public void selfHealingTransportCancelsRecoveryAndKeepsStreakLow() {
        Wire wire = connect(); wire.events.disconnected("TRANSPORT_FAILURE");
        assertEquals(1, scheduler.tasks.size());
        assertEquals(4_000L, scheduler.tasks.get(0).delay);
        wire.events.connected();
        assertTrue(scheduler.tasks.get(0).cancelled);
        assertEquals(1, wires.size());
        // A later drop still recovers on the first rung: the streak was cleared by the reconnect.
        wire.events.disconnected("TRANSPORT_FAILURE");
        assertEquals(2, scheduler.tasks.size());
        assertEquals(4_000L, scheduler.tasks.get(1).delay);
    }
    @Test public void recoveryBackoffIsCappedAndNeverEndsTheSession() {
        connect();
        for (int attempt = 0; attempt < 8; attempt++) {
            wires.get(wires.size() - 1).events.disconnected("TRANSPORT_FAILURE");
            Retries.Task task = scheduler.tasks.get(scheduler.tasks.size() - 1);
            assertFalse(task.cancelled);
            assertEquals(Math.min(30_000L, 4_000L << Math.min(attempt, 3)), task.delay);
            task.run();
        }
        assertEquals(9, wires.size());
        assertFalse("recovery must never end the session", scheduler.closed);
        assertFalse(listener.failures.contains("AUTH_REQUIRED"));
        socket.close();
        assertTrue(scheduler.closed);
    }
    @Test public void malformedFrameDropsOnlyThatWireAndRebuilds() throws Exception {
        Wire wire = connect(); wire.events.event(revoked(USER));
        assertEquals("INVALID_RESPONSE", listener.failures.get(0));
        assertTrue("the untrusted wire must be dropped", wire.closed);
        assertFalse("the session must stay recoverable", scheduler.closed);
        assertEquals(1, scheduler.tasks.size());
        scheduler.tasks.get(0).run();
        assertEquals(2, wires.size());
        wires.get(1).events.connected(); assertEquals(2, listener.connected);
        assertEquals(0, credentials.revoked);
    }
    @Test public void closeCancelsPendingTransportRecovery() {
        connect().events.disconnected("TRANSPORT_FAILURE");
        assertEquals(1, scheduler.tasks.size());
        socket.close();
        assertTrue(scheduler.tasks.get(0).cancelled);
        int before = wires.size();
        scheduler.tasks.get(0).run();
        assertEquals(before, wires.size());
    }
    static class Networks implements SessionChatSocket.Networks {
        boolean visible = true;
        public boolean foreground() { return visible; }
        java.util.function.Consumer<Boolean> listener;
        boolean closed;
        public void watch(java.util.function.Consumer<Boolean> listener) { this.listener = listener; }
        public void close() { closed = true; listener = null; }
        void reachable(boolean value) { if (listener != null) listener.accept(value); }
    }

    private SessionChatSocket networked(Networks networks) {
        return new SessionChatSocket(credentials, scope, (token, events) -> {
            Wire wire = new Wire(token, events); wires.add(wire); return wire;
        }, scheduler, networks);
    }

    @Test public void losingTheNetworkIsReportedImmediatelyInsteadOfWaitingForPingTimeout() {
        Networks networks = new Networks();
        SessionChatSocket socket = networked(networks);
        socket.connect(scope, listener);
        wires.get(0).events.connected();
        assertEquals(1, listener.connected);
        networks.reachable(false);
        // A lost radio cannot deliver the server ping, so ping timeout left the UI "online".
        assertEquals("OFFLINE", listener.failures.get(0));
        assertFalse("the wire is advisory-reported, not destroyed", wires.get(0).closed);
        assertEquals(1, scheduler.tasks.size());
        socket.close();
        assertTrue(networks.closed);
    }
    @Test public void restoringTheNetworkReopensWithoutWaitingForTheWatchdog() {
        Networks networks = new Networks();
        SessionChatSocket socket = networked(networks);
        socket.connect(scope, listener);
        wires.get(0).events.connected();
        networks.reachable(false);
        int before = wires.size();
        networks.reachable(true);
        assertTrue(scheduler.tasks.get(0).cancelled);
        assertEquals(before, wires.size());
        assertFalse("the live wire is reused", wires.get(0).closed);
        socket.close();
    }
    @Test public void restoringTheNetworkRebuildsWhenTheWireIsGone() {
        Networks networks = new Networks();
        SessionChatSocket socket = networked(networks);
        socket.connect(scope, listener);
        wires.get(0).events.connected();
        wires.get(0).events.disconnected("INVALID_RESPONSE");
        assertTrue(wires.get(0).closed);
        int before = wires.size();
        networks.reachable(true);
        assertEquals(before + 1, wires.size());
        wires.get(wires.size() - 1).events.connected();
        assertEquals(2, listener.connected);
        socket.close();
    }

    @Test public void restoringTheNetworkClearsTheAdvisoryOfflineBanner() {
        Networks networks = new Networks();
        SessionChatSocket socket = networked(networks);
        socket.connect(scope, listener);
        wires.get(0).events.connected();
        assertEquals(1, listener.connected);
        networks.reachable(false);
        assertEquals("OFFLINE", listener.failures.get(0));
        networks.reachable(true);
        // The wire was never lost; a retracted reachability drop must clear the banner instead of
        // leaving the conversation pinned "offline" until the next real transport event.
        assertEquals(2, listener.connected);
        assertEquals(1, wires.size());
        assertFalse(wires.get(0).closed);
        socket.close();
    }
    @Test public void reachabilityWatchdogConfirmsTheSurvivingWireInsteadOfRebuildingIt() {
        Networks networks = new Networks();
        SessionChatSocket socket = networked(networks);
        socket.connect(scope, listener);
        wires.get(0).events.connected();
        networks.reachable(false);
        scheduler.tasks.get(0).run();
        assertEquals("a connected transport must not be rebuilt for an advisory drop", 1, wires.size());
        assertFalse(wires.get(0).closed);
        assertEquals(2, listener.connected);
        socket.close();
    }

    @Test public void malformedCandidateSizeIncludesEncodedMetadata() {
        CallSignal ice = new CallSignal(USER, ROOM, SID, CallSignal.Type.ICE, null,
                new CallSignal.Candidate("a".repeat(4096), null, null));
        assertThrows(IllegalArgumentException.class, () -> SessionChatSocket.body("call.signal", "r", null, null, ice));
        socket.close();
    }
    @Test public void commandRevokesStoreEvenWhenConsumerClosesAdapter() {
        Wire wire = connect();
        subscribe(new Result() { public void onFailure(ChatFailure failure) { super.onFailure(failure); socket.close(); } });
        wire.reply.complete(null, "SESSION_REVOKED"); assertEquals(1, credentials.revoked);
    }
    @Test public void revocationEventClearsSessionAndForeignSidFailsClosed() throws Exception {
        Wire wire = connect(); wire.events.event(revoked(USER));
        assertEquals(0, listener.events); assertEquals(0, credentials.revoked);
        assertTrue(wire.closed); assertEquals("INVALID_RESPONSE", listener.failures.get(0));
    }
    @Test public void matchingRevocationClearsStoreWithoutSurface() throws Exception {
        Wire wire = connect(); wire.events.event(revoked(SID));
        assertEquals(1, listener.events); assertEquals(1, credentials.revoked); assertTrue(wire.closed);
    }
    @Test public void serializesStrictRoomAndSignalCommands() throws Exception {
        JSONObject typing = SessionChatSocket.body("typing.set", "r", ROOM, false, null);
        assertFalse(typing.getBoolean("isTyping")); assertEquals(ROOM, typing.getString("conversationId"));
        assertThrows(IllegalArgumentException.class, () -> SessionChatSocket.body("typing.set", "r", ROOM, null, null));
        assertThrows(IllegalArgumentException.class, () -> SessionChatSocket.body("conversation.subscribe", "r", ROOM, true, null));
        CallSignal offer = new CallSignal(USER, ROOM, SID, CallSignal.Type.OFFER, "sdp", null);
        JSONObject signal = SessionChatSocket.body("call.signal", "r", null, null, offer);
        assertEquals("sdp", signal.getString("sdp")); assertEquals(USER, signal.getString("signalId"));
        assertFalse(signal.has("conversationId"));
        CallSignal ice = new CallSignal(USER, ROOM, SID, CallSignal.Type.ICE, null, new CallSignal.Candidate("ice", null, 0));
        assertTrue(SessionChatSocket.body("call.signal", "r", null, null, ice).getJSONObject("candidate").isNull("sdpMid"));
        assertThrows(IllegalArgumentException.class, () -> SessionChatSocket.body("call.signal", "r", ROOM, null, offer));
        assertThrows(IllegalArgumentException.class, () -> SessionChatSocket.body("unknown", "r", ROOM, null, null));
        assertThrows(IllegalArgumentException.class, () -> SessionChatSocket.body("typing.set", "", ROOM, true, null));
        socket.close();
    }
}
