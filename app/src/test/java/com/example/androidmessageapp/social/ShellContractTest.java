package com.example.androidmessageapp.social;

import com.example.androidmessageapp.foundation.contracts.*;
import com.example.androidmessageapp.shell.ShellNavigator;
import org.json.JSONObject;
import org.junit.Test;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.Assert.*;

public final class ShellContractTest {
    private static final String ID = "00000000-0000-4000-8000-000000000001";

    @Test public void identityRoutesMatchTheSharedContract() {
        assertNull(Route.of(Route.Name.Auth, null).id);
        assertNull(Route.of(Route.Name.People, null).id);
        assertNull(Route.of(Route.Name.Settings, null).id);
        assertEquals(ID, Route.of(Route.Name.Profile, ID).id);
        assertThrows(IllegalArgumentException.class, () -> Route.of(Route.Name.Profile, null));
        assertThrows(IllegalArgumentException.class, () -> Route.of(Route.Name.Profile, "1-1-1-1-1"));
        assertThrows(IllegalArgumentException.class, () -> Route.of(Route.Name.Auth, ID));
        assertThrows(IllegalArgumentException.class, () -> new Route(Route.Name.Settings, null, "AUDIO"));
    }

    @Test public void missingEntriesHaveAnExplicitFallbackForEveryRoute() {
        List<Route> opened = new ArrayList<>();
        ShellNavigator navigator = new ShellNavigator(opened::add, Runnable::run);
        navigator.sessionChanged(true);
        for (Route.Name name : Route.Name.values()) {
            String id = name == Route.Name.Auth || name == Route.Name.People || name == Route.Name.Settings
                    || name == Route.Name.Conversations || name == Route.Name.CallHistory ? null : ID;
            navigator.open(new Route(name, id, name == Route.Name.StartCall ? "AUDIO" : null));
        }
        assertEquals(Route.Name.values().length, opened.size());
        assertTrue(opened.stream().anyMatch(route -> route.name == Route.Name.Chat));
    }

    @Test public void registeredEntriesCannotBeSilentlyReplaced() {
        AtomicInteger opened = new AtomicInteger();
        ShellNavigator navigator = new ShellNavigator(route -> fail("Unexpected placeholder"), Runnable::run);
        navigator.sessionChanged(true);
        navigator.register(Route.Name.Conversations, route -> opened.incrementAndGet());
        assertThrows(IllegalStateException.class,
                () -> navigator.register(Route.Name.Conversations, route -> fail("Replaced entry")));
        navigator.open(Route.of(Route.Name.Conversations, null));
        assertEquals(1, opened.get());
    }

    @Test public void guestNavigationUsesAuthAndNeverRunsTheProtectedEntry() {
        List<Route> opened = new ArrayList<>();
        ShellNavigator navigator = new ShellNavigator(opened::add, Runnable::run);
        navigator.register(Route.Name.Chat, route -> fail("Unauthenticated chat"));
        navigator.open(Route.of(Route.Name.Chat, ID));
        assertEquals(1, opened.size());
        assertEquals(Route.Name.Auth, opened.get(0).name);
        assertNull(opened.get(0).id);
    }

    @Test public void queuedNavigationCannotCrossAccounts() {
        List<Runnable> pending = new ArrayList<>();
        AtomicInteger opened = new AtomicInteger();
        ShellNavigator navigator = new ShellNavigator(route -> opened.incrementAndGet(), pending::add);
        navigator.sessionChanged(true);
        navigator.open(Route.of(Route.Name.Chat, ID));
        navigator.sessionChanged(false);
        navigator.sessionChanged(true);
        pending.remove(0).run();
        assertEquals(0, opened.get());
    }

    @Test public void pickerSuppressesDuplicateAndOldSessionResults() {
        ShellNavigator navigator = new ShellNavigator(route -> { }, Runnable::run);
        AtomicReference<Navigator.PickResult> result = new AtomicReference<>();
        AtomicInteger completions = new AtomicInteger();
        List<String> selected = new ArrayList<>();
        navigator.sessionChanged(true);
        navigator.picker((request, callback) -> result.set(callback));
        navigator.pickConversation(ID, value -> { completions.incrementAndGet(); selected.add(value); });
        navigator.sessionChanged(false);
        result.get().complete(ID);
        result.get().complete(ID);
        assertEquals(1, completions.get());
        assertNull(selected.get(0));
    }

    @Test public void cancelledQueuedPickerNeverRegistersCallback() {
        List<Runnable> queued = new ArrayList<>();
        java.util.concurrent.atomic.AtomicBoolean cancelled = new java.util.concurrent.atomic.AtomicBoolean();
        ShellNavigator navigator = new ShellNavigator(route -> fail("unexpected route"), queued::add);
        navigator.sessionChanged(true);
        navigator.picker((id, callback) -> fail("cancelled picker registered"));
        navigator.pickConversation(ID, value -> fail("cancelled result"), cancelled::get);
        cancelled.set(true);
        queued.remove(0).run();
        navigator.close();
    }

    @Test public void missingPickerCancelsWithoutOpeningAnUntrackedSelector() {
        AtomicInteger callbacks = new AtomicInteger();
        ShellNavigator navigator = new ShellNavigator(route -> fail("Untracked selector"), Runnable::run);
        navigator.sessionChanged(true);
        navigator.pickConversation(ID, value -> { assertNull(value); callbacks.incrementAndGet(); });
        assertEquals(1, callbacks.get());
        navigator.close();
        assertThrows(IllegalStateException.class, () -> navigator.register(Route.Name.Auth, route -> { }));
    }

    @Test public void typedEventKeepsAnImmutableSnapshot() throws Exception {
        JSONObject source = event();
        V1Event typed = V1Event.parse(source);
        source.getJSONObject("data").put("conversationId", "changed");
        typed.data().put("conversationId", "changed-again");
        assertEquals(ID, typed.data().getString("conversationId"));
        assertEquals(ID, typed.eventId);
        assertEquals("conversation.updated", typed.type);
        assertEquals(1, typed.version);
        assertEquals(ID, typed.conversationId);
    }

    @Test public void typedEventRejectsMalformedEnvelopeAndAllowsSessionEvents() throws Exception {
        JSONObject malformed = event().put("version", "1");
        assertThrows(IllegalArgumentException.class, () -> V1Event.parse(malformed));
        JSONObject missingConversation = event(); missingConversation.remove("conversationId");
        assertThrows(IllegalArgumentException.class, () -> V1Event.parse(missingConversation));
        JSONObject invalidTime = event().put("occurredAt", "yesterday");
        assertThrows(IllegalArgumentException.class, () -> V1Event.parse(invalidTime));
        JSONObject session = event().put("type", "session.revoked").put("conversationId", JSONObject.NULL);
        assertNull(V1Event.parse(session).conversationId);
    }

    @Test public void transportAndHttpErrorsStayDistinct() {
        TransportError transport = new TransportError("TIMEOUT", 500);
        ApiError compatible = transport.asApiError();
        assertEquals(0, compatible.httpStatus);
        assertEquals("TIMEOUT", TransportError.fromApiError(compatible).code);
        assertEquals(500, TransportError.fromApiError(compatible).retryAfterMillis);
        assertThrows(IllegalArgumentException.class,
                () -> TransportError.fromApiError(new ApiError("ACCESS_DENIED", 403, null)));
    }

    @Test public void legacyRealtimeImplementationCanDeliverTypedEvents() throws Exception {
        AtomicReference<RealtimeClient.Listener> legacy = new AtomicReference<>();
        AtomicInteger closed = new AtomicInteger();
        RealtimeClient realtime = new RealtimeClient() {
            public androidx.lifecycle.LiveData<ConnectionState> connectionState() { return null; }
            public Subscription addEventListener(Listener listener) { legacy.set(listener); return closed::incrementAndGet; }
            public Subscription subscribe(String id, Callback<Void> callback) { return Subscription.NONE; }
            public Subscription unsubscribe(String id, Callback<Void> callback) { return Subscription.NONE; }
            public Subscription typing(String id, boolean value, Callback<Void> callback) { return Subscription.NONE; }
            public Subscription sendCallSignal(JSONObject signal, Callback<Void> callback) { return Subscription.NONE; }
        };
        AtomicInteger delivered = new AtomicInteger();
        Subscription subscription = realtime.addTypedEventListener(value -> delivered.incrementAndGet());
        legacy.get().onEvent(new JSONObject());
        legacy.get().onEvent(event());
        assertEquals(1, delivered.get());
        subscription.close();
        assertEquals(1, closed.get());
    }

    @Test public void legacyHttpImplementationPreservesTypedErrorChannels() {
        AtomicReference<Callback<HttpTransport.Response>> legacy = new AtomicReference<>();
        HttpTransport transport = (request, policy, callback) -> { legacy.set(callback); return Subscription.NONE; };
        List<String> events = new ArrayList<>();
        transport.executeTyped(new HttpTransport.Request("GET", "/api/v1/conversations", null),
                HttpTransport.SessionPolicy.AUTHENTICATED, new HttpTransport.TransportCallback() {
                    public void onSuccess(HttpTransport.Response value) { events.add("success"); }
                    public void onApiError(ApiError error) { events.add("http:" + error.httpStatus); }
                    public void onTransportError(TransportError error) { events.add("transport:" + error.code); }
                });
        legacy.get().onError(new ApiError("ACCESS_DENIED", 403, null));
        legacy.get().onError(new ApiError("TIMEOUT", 0, null));
        assertEquals(java.util.Arrays.asList("http:403", "transport:TIMEOUT"), events);
    }

    private static JSONObject event() throws Exception {
        return new JSONObject().put("eventId", ID).put("version", 1).put("type", "conversation.updated")
                .put("occurredAt", "2026-12-07T08:30:00Z").put("conversationId", ID)
                .put("data", new JSONObject().put("conversationId", ID));
    }
}
