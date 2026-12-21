package com.example.androidmessageapp.feature.chat;

import com.example.androidmessageapp.feature.chat.data.*;
import com.example.androidmessageapp.feature.chat.model.*;
import com.example.androidmessageapp.feature.chat.data.remote.*;
import com.example.androidmessageapp.feature.chat.data.remote.RealtimePorts.*;
import com.example.androidmessageapp.core.contracts.RealtimeClient.ConnectionState;
import org.junit.*;
import java.time.*;
import java.util.*;
import static org.junit.Assert.*;

public class ChatRealtimeTest {
    private final FakeChatApi api = new FakeChatApi();
    private final ChatRepository repo = new ChatRepository(api, Runnable::run, Runnable::run, Clock.systemUTC());
    private final SessionScope scope = repo.activateSession(id());
    private final Wire wire = new Wire();
    private final Web web = new Web();
    private final MutableClock clock = new MutableClock();
    private final ChatRealtime rt = new ChatRealtime(repo, scope, api, web, wire, Runnable::run, clock);
    private final String room = id(), peer = id();
    private ChatRealtime.Surface surface;
    private ChatRepository.Conversation chat;
    @Before public void setup() {
        chat = repo.conversation(scope, room); surface = rt.open(room); rt.start(); wire.listener.connected();
    }
    @After public void cleanup() { rt.close(); repo.close(); }
    private void ready() { web.metadata.get(web.metadata.size()-1).ok(true); }
    private void emit(Payload payload, Instant at) { wire.listener.event(new Event(id(), room, at, payload)); }
    private void emit(Payload payload) { emit(payload, clock.instant()); }
    private void page(int index, String cursor, ChatMessage... messages) {
        api.history.get(index).succeed(new MessagePage(Arrays.asList(messages), cursor));
    }
    static class Completion implements ChatApi.Callback<Boolean> {
        int successes; final List<String> errors = new ArrayList<>();
        public void onSuccess(Boolean value) { assertTrue(value); successes++; }
        public void onFailure(ChatFailure error) { errors.add(error.code); }
    }
    @Test public void catchUpReplacesFailedInitialLoadIncludingCursor() {
        chat.refreshLatest(); api.history.get(0).fail("NETWORK_ERROR");
        assertNotNull(chat.snapshot().historyFailure);
        wire.listener.disconnected(new ChatFailure("OFFLINE")); wire.listener.connected(); ready();
        page(1, "older", message(3));
        assertNull(chat.snapshot().historyFailure); assertTrue(chat.snapshot().historyLoaded);
        assertEquals("older", chat.snapshot().olderCursor); assertEquals(2, api.history.size());
    }

    @Test public void catchUpDoesNotHideAnOlderPageFailure() {
        chat.refreshLatest(); page(0, "older", message(3));
        chat.loadOlder(); api.history.get(1).fail("TIMEOUT");
        ready(); page(2, null, message(3));
        assertEquals("TIMEOUT", chat.snapshot().historyFailure.code);
        assertEquals("older", chat.snapshot().olderCursor);
    }

    @Test public void logicalLeaseWaitsForAckAndFreshAuthorization() {
        surface.close(); wire.defer = true;
        Completion result = new Completion(); rt.open(room, result);
        assertEquals(0, result.successes);
        wire.reply(0, true);
        assertEquals(0, result.successes);
        ready(); assertEquals(1, result.successes);
        ready(); assertEquals(1, result.successes);
    }
    @Test public void sharedAuthorizedLeaseCompletesImmediatelyWithoutAnotherSubscribe() {
        ready(); Completion result = new Completion();
        ChatRealtime.Surface lease = rt.open(room, result);
        assertEquals(1, result.successes);
        lease.close(); assertEquals(Collections.singletonList("conversation.subscribe"), wire.names);
        assertTrue(rt.isOnline());
    }
    @Test public void closingLeaseCancelsOnlyItsReadiness() {
        Completion first = new Completion(), second = new Completion();
        ChatRealtime.Surface a = rt.open(room, first); rt.open(room, second);
        a.close(); ready();
        assertEquals(0, first.successes); assertTrue(first.errors.isEmpty());
        assertEquals(1, second.successes); assertEquals(1, wire.names.size());
    }
    @Test public void reconnectKeepsUnfinishedReadinessButDoesNotReplayCompletion() {
        Completion result = new Completion(); rt.open(room, result);
        wire.listener.disconnected(new ChatFailure("OFFLINE")); wire.listener.connected();
        web.metadata.get(0).ok(true); assertEquals(0, result.successes);
        ready(); assertEquals(1, result.successes);
        wire.listener.disconnected(new ChatFailure("OFFLINE")); wire.listener.connected();
        ready(); assertEquals(1, result.successes); assertTrue(result.errors.isEmpty());
    }
    @Test public void authorizationFailureReportsOnceAndInvalidatesConversationFirst() {
        List<Boolean> activeAtError = new ArrayList<>(); Completion result = new Completion();
        rt.open(room, new ChatApi.Callback<Boolean>() {
            public void onSuccess(Boolean ignored) { fail("Unauthorized success"); }
            public void onFailure(ChatFailure error) {
                activeAtError.add(chat.snapshot().active); result.onFailure(error);
                assertThrows(IllegalStateException.class, () -> rt.open(room));
            }
        });
        web.metadata.get(0).callback.onFailure(new ChatFailure("ACCESS_DENIED"));
        web.metadata.get(0).ok(true);
        assertEquals(Collections.singletonList(false), activeAtError);
        assertEquals(Collections.singletonList("ACCESS_DENIED"), result.errors);
    }
    @Test public void explicitRejoinAfterRemoveAndReAddGetsFreshHandleOnlyAfterMetadata() {
        ready(); chat.acceptRemote(message(1)); chat.saveDraft("stale");
        emit(new Membership(scope.userId, Membership.Action.REMOVED));
        assertFalse(chat.snapshot().active);
        assertThrows(IllegalStateException.class, () -> rt.open(room));
        List<ChatRealtime.Surface> joined = new ArrayList<>(); List<String> errors = new ArrayList<>();
        rt.rejoin(room, new ChatApi.Callback<ChatRealtime.Surface>() {
            public void onSuccess(ChatRealtime.Surface value) { joined.add(value); }
            public void onFailure(ChatFailure error) { errors.add(error.code); }
        });
        assertEquals(2, web.metadata.size());
        assertEquals(0, joined.size());
        assertSame(chat, repo.conversation(scope, room)); // still fenced, not recreated
        web.metadata.get(1).ok(true);
        assertEquals(1, joined.size()); assertTrue(errors.isEmpty());
        ChatRepository.Conversation fresh = repo.conversation(scope, room);
        assertNotSame(chat, fresh);
        assertTrue(fresh.snapshot().active);
        assertEquals("", fresh.snapshot().draft);
        assertTrue(fresh.snapshot().messages.isEmpty());
        assertFalse(chat.snapshot().active);
        assertThrows(IllegalStateException.class, () -> chat.saveDraft("stale again"));
        assertEquals(3, web.metadata.size());
        assertEquals(2, wire.names.stream().filter("conversation.subscribe"::equals).count());
    }

    @Test public void transientAcquireFailureReportsOnceAndRetainsOtherSurface() {
        Completion result = new Completion(); rt.open(room, result);
        web.metadata.get(0).callback.onFailure(new ChatFailure("TIMEOUT"));
        assertEquals(Collections.singletonList("TIMEOUT"), result.errors);
        rt.retrySync(); ready(); assertEquals(0, result.successes);
        assertTrue(chat.snapshot().active); assertTrue(rt.isOnline());
    }
    @Test public void subscribeAckFailureCompletesPendingLeaseOnce() {
        surface.close(); wire.defer = true; Completion result = new Completion();
        rt.open(room, result);
        wire.replies.get(0).onFailure(new ChatFailure("TIMEOUT"));
        wire.reply(0, true);
        assertEquals(Collections.singletonList("TIMEOUT"), result.errors);
        assertEquals(0, result.successes); assertEquals(1, web.metadata.size());
    }
    @Test public void removalBeforeAuthorizationFailsPendingLeaseAndFencesLateMetadata() {
        Completion result = new Completion(); rt.open(room, result);
        emit(new Membership(scope.userId, Membership.Action.REMOVED)); ready();
        assertEquals(Collections.singletonList("ACCESS_DENIED"), result.errors);
        assertEquals(0, result.successes); assertTrue(api.history.isEmpty());
        assertFalse(chat.snapshot().active);
    }
    @Test public void readinessCanCloseLastSurfaceWithoutStartingCatchup() {
        surface.close(); ChatRealtime.Surface[] holder = new ChatRealtime.Surface[1];
        holder[0] = rt.open(room, new ChatApi.Callback<Boolean>() {
            public void onSuccess(Boolean ignored) { holder[0].close(); }
            public void onFailure(ChatFailure error) { fail(error.code); }
        });
        ready(); assertTrue(api.history.isEmpty());
        assertEquals(Arrays.asList("conversation.subscribe", "conversation.unsubscribe",
                "conversation.subscribe", "conversation.unsubscribe"), wire.names);
    }
    @Test public void readinessConsumerExceptionDoesNotBlockOtherLease() {
        rt.open(room, new ChatApi.Callback<Boolean>() {
            public void onSuccess(Boolean ignored) { throw new IllegalStateException(); }
            public void onFailure(ChatFailure error) { throw new IllegalStateException(); }
        });
        Completion result = new Completion(); rt.open(room, result);
        ready(); assertEquals(1, result.successes); assertEquals(1, api.history.size());
    }
    @Test public void readinessCanCloseSessionBeforeCatchupStarts() {
        rt.open(room, new ChatApi.Callback<Boolean>() {
            public void onSuccess(Boolean ignored) { rt.close(); }
            public void onFailure(ChatFailure error) { fail(error.code); }
        });
        ready(); assertTrue(wire.closed); assertTrue(api.history.isEmpty());
    }
    @Test public void closedOrReplacedSessionSuppressesReadiness() {
        Completion result = new Completion(); rt.open(room, result);
        repo.activateSession(id()); ready(); rt.close();
        assertEquals(0, result.successes); assertTrue(result.errors.isEmpty());
    }
    @Test public void typingContractWaitsForAckAndCancellationSuppressesReply() {
        ready(); wire.defer = true; Completion first = new Completion();
        surface.typing(true, first); assertEquals(0, first.successes);
        wire.reply(0, true); assertEquals(1, first.successes);
        Completion cancelled = new Completion();
        surface.typing(false, cancelled).close(); wire.reply(1, true);
        assertEquals(0, cancelled.successes); assertTrue(cancelled.errors.isEmpty());
        assertEquals(2, wire.names.stream().filter("typing.set"::equals).count());
    }
    @Test public void typingContractRejectsBeforeAuthorizationAndPropagatesAckFailure() {
        Completion offline = new Completion(); surface.typing(true, offline);
        assertEquals(Collections.singletonList("OFFLINE"), offline.errors);
        assertEquals(1, wire.names.size()); ready();
        wire.ackFailure = "RATE_LIMITED"; Completion limited = new Completion();
        surface.typing(true, limited);
        assertEquals(Collections.singletonList("RATE_LIMITED"), limited.errors);
        wire.listener.disconnected(new ChatFailure("OFFLINE")); wire.listener.connected();
        assertEquals(1, wire.names.stream().filter("typing.set"::equals).count());
    }
    @Test public void reconnectResubscribesAndWalksOpaquePagesBackToKnownFrontier() {
        ChatMessage old = message(1); chat.acceptRemote(old); ready(); page(0, null, old);
        wire.listener.disconnected(new ChatFailure("OFFLINE")); wire.listener.connected(); ready();
        ChatMessage latest = message(5), middle = message(3);
        page(1, "opaque-a", latest); assertEquals("opaque-a", api.history.get(2).cursor);
        page(2, "opaque-b", middle); page(3, null, old);
        assertEquals(3, chat.snapshot().messages.size());
        assertEquals(2, wire.names.stream().filter("conversation.subscribe"::equals).count());
    }
    @Test public void observersSeeCurrentConnectionAndDistinctChangesWithoutNewSocket() {
        List<ConnectionState> states = new ArrayList<>();
        Subscription observer = rt.addConnectionListener(states::add);
        assertEquals(Collections.singletonList(ConnectionState.CONNECTED), states);
        wire.listener.disconnected(new ChatFailure("OFFLINE"));
        wire.listener.disconnected(new ChatFailure("OFFLINE"));
        wire.listener.connected();
        assertEquals(Arrays.asList(ConnectionState.CONNECTED, ConnectionState.DISCONNECTED,
                ConnectionState.CONNECTED), states);
        assertEquals(2, wire.names.size());
        observer.close(); rt.close();
        assertEquals(3, states.size());
        assertEquals(ConnectionState.DISCONNECTED, rt.connectionState());
    }
    @Test public void observesConnectingAndCloseBeforeNetworkStarts() {
        Wire fresh = new Wire();
        ChatRealtime other = new ChatRealtime(repo, scope, api, web, fresh, Runnable::run, clock);
        List<ConnectionState> states = new ArrayList<>();
        other.addConnectionListener(value -> {
            states.add(value);
            if (value == ConnectionState.CONNECTING) other.close();
        });
        other.start();
        assertEquals(Arrays.asList(ConnectionState.DISCONNECTED, ConnectionState.CONNECTING,
                ConnectionState.DISCONNECTED), states);
        assertNull(fresh.listener);
    }
    @Test public void observerClosingOnConnectDoesNotSubscribeClosedRooms() {
        Wire fresh = new Wire(); Web metadata = new Web();
        ChatRealtime other = new ChatRealtime(repo, scope, api, metadata, fresh, Runnable::run, clock);
        other.open(id());
        other.addConnectionListener(value -> { if (value == ConnectionState.CONNECTED) other.close(); });
        other.start(); fresh.listener.connected();
        assertTrue(fresh.closed); assertTrue(fresh.names.isEmpty()); assertTrue(metadata.metadata.isEmpty());
        assertEquals(ConnectionState.DISCONNECTED, other.connectionState());
    }
    @Test public void throwingObserverCannotInterruptCatchupOrClose() {
        List<ConnectionState> states = new ArrayList<>();
        rt.addConnectionListener(value -> { throw new IllegalStateException("consumer"); });
        rt.addConnectionListener(states::add);
        wire.listener.disconnected(new ChatFailure("OFFLINE")); wire.listener.connected();
        assertEquals(2, web.metadata.size());
        rt.close();
        assertTrue(wire.closed);
        assertEquals(Arrays.asList(ConnectionState.CONNECTED, ConnectionState.DISCONNECTED,
                ConnectionState.CONNECTED, ConnectionState.DISCONNECTED), states);
    }
    @Test public void observerOpeningRoomOnReconnectDoesNotAcquireTwice() {
        String anotherRoom = id();
        wire.listener.disconnected(new ChatFailure("OFFLINE"));
        rt.addConnectionListener(value -> { if (value == ConnectionState.CONNECTED) rt.open(anotherRoom); });
        wire.listener.connected();
        assertEquals(1, wire.rooms.stream().filter(anotherRoom::equals).count());
    }
    @Test public void closeDisconnectsObserversAndFencesLateCallbacks() {
        List<ConnectionState> states = new ArrayList<>();
        rt.addConnectionListener(states::add); rt.close();
        wire.listener.connected(); wire.listener.disconnected(new ChatFailure("OFFLINE"));
        assertEquals(Arrays.asList(ConnectionState.CONNECTED, ConnectionState.DISCONNECTED), states);
        assertThrows(IllegalStateException.class, () -> rt.addConnectionListener(value -> { }));
    }
    @Test public void badEventConsumerDoesNotLoseMessageOrOtherConsumers() {
        List<Event> received = new ArrayList<>();
        rt.addEventListener(value -> { throw new IllegalArgumentException("consumer"); });
        rt.addEventListener(received::add);
        ChatMessage message = message(1);
        Event event = new Event(id(), room, clock.instant(), new Message(message));
        wire.listener.event(event); wire.listener.event(event);
        assertEquals(Collections.singletonList(event), received);
        assertEquals(message.id, chat.snapshot().messages.get(0).message.id);
    }
    @Test public void contractConsumersShareValidatedEnvelopeDedupAndSessionFence() throws Exception {
        List<Event> received = new ArrayList<>();
        rt.addEventListener(received::add);
        org.json.JSONObject source = ChatEventJsonTest.envelope("conversation.updated", room,
                new org.json.JSONObject().put("conversationId", room));
        Event event = ChatEventJson.decode(source, id());
        wire.listener.event(event); wire.listener.event(event);
        assertEquals(1, received.size());
        assertEquals(source.toString(), received.get(0).envelope().toJson().toString());
        rt.close(); wire.listener.event(ChatEventJson.decode(source, id()));
        assertEquals(1, received.size());
    }
    @Test public void duplicateAndReorderedMessagesConvergeByRevision() {
        ChatMessage m = message(2);
        ChatMessage recalled = new ChatMessage(m.id,m.clientMessageId,room,peer,2,ChatMessage.Type.TEXT,
                null,Collections.emptyList(),null,null,false,true,Collections.emptyList(),false,
                new ChatMessage.ReceiptCounts(1,0,0),m.createdAt,2);
        Event event = new Event(id(),room,clock.instant(),new Message(recalled));
        wire.listener.event(event); wire.listener.event(event); emit(new Message(m));
        assertEquals(1,chat.snapshot().messages.size()); assertTrue(chat.snapshot().messages.get(0).message.recalled);
    }
    @Test public void receiptsTakeMaxAndRefreshOnlyVisibleProjection() {
        ready(); ChatMessage m=message(1); page(0,null,m);
        assertEquals(1,web.receiptRequests.size());
        surface.visibleMessages(Collections.singleton(m.id)); assertEquals(2,web.receiptRequests.size());
        emit(new Receipt(room,peer,1,1)); emit(new Receipt(room,peer,1,0));
        assertEquals(1,surface.receipt(peer).read); assertEquals(2,web.messages.size());
        assertEquals(m.id,web.messageIds.get(0));
    }
    @Test public void twoSurfacesShareRoomAndCloseIndependently() {
        ChatRealtime.Surface bubble=rt.open(room);
        assertEquals(1,wire.names.size());
        surface.close(); assertFalse(wire.names.contains("conversation.unsubscribe"));
        bubble.close(); assertEquals("conversation.unsubscribe",wire.names.get(1));
        assertEquals(room,wire.rooms.get(1));
        assertTrue(web.metadata.get(0).closed);
    }
    @Test public void closingBeforeSubscribeAckReleasesServerLeaseAfterAck() {
        wire.listener.disconnected(new ChatFailure("OFFLINE"));
        wire.defer = true; wire.listener.connected();
        surface.close();
        assertEquals(2, wire.names.size());
        wire.reply(0, true);
        assertEquals("conversation.unsubscribe", wire.names.get(2));
        assertEquals(1, web.metadata.size()); // Only the cancelled pre-disconnect request.
        wire.reply(1, true);
    }
    @Test public void reopeningDuringUnsubscribeWaitsBeforeAcquiringNewLease() {
        wire.defer = true;
        surface.close();
        ChatRealtime.Surface replacement = rt.open(room);
        assertEquals(Arrays.asList("conversation.subscribe", "conversation.unsubscribe"), wire.names);
        wire.reply(0, true);
        assertEquals("conversation.subscribe", wire.names.get(2));
        wire.reply(1, true);
        assertEquals(2, web.metadata.size());
        replacement.close();
        assertEquals("conversation.unsubscribe", wire.names.get(3));
    }
    @Test public void reopeningBeforeSubscribeAckSharesPendingLease() {
        wire.listener.disconnected(new ChatFailure("OFFLINE"));
        wire.defer = true; wire.listener.connected(); surface.close();
        ChatRealtime.Surface replacement = rt.open(room);
        assertEquals(2, wire.names.size());
        wire.reply(0, true);
        assertEquals(2, wire.names.size()); assertEquals(2, web.metadata.size());
        replacement.close(); assertEquals("conversation.unsubscribe", wire.names.get(2));
    }
    @Test public void retryCannotOverlapPendingRoomMutation() {
        wire.listener.disconnected(new ChatFailure("OFFLINE")); wire.defer = true;
        wire.listener.connected(); rt.retrySync(); assertEquals(2, wire.names.size());
        wire.reply(0, true); rt.retrySync(); assertEquals(3, wire.names.size());
        surface.close(); rt.retrySync(); assertEquals(3, wire.names.size());
        wire.reply(1, true); assertEquals("conversation.unsubscribe", wire.names.get(3));
    }
    @Test public void failedSubscribeStillReleasesPossibleServerLeaseWhenClosed() {
        wire.listener.disconnected(new ChatFailure("OFFLINE")); wire.defer = true;
        wire.listener.connected(); surface.close();
        wire.replies.get(0).onFailure(new ChatFailure("TIMEOUT"));
        assertEquals("conversation.unsubscribe", wire.names.get(2));
        wire.reply(1, true); assertEquals(1, web.metadata.size());
    }
    @Test public void failedUnsubscribeRequiresFreshAcquireWhenReopened() {
        wire.defer = true; surface.close();
        wire.replies.get(0).onFailure(new ChatFailure("TIMEOUT"));
        ChatRealtime.Surface replacement = rt.open(room);
        assertEquals("conversation.subscribe", wire.names.get(2));
        wire.reply(1, true); assertEquals(2, web.metadata.size());
        replacement.close(); assertEquals("conversation.unsubscribe", wire.names.get(3));
    }
    @Test public void disconnectDropsClosedRoomAndFencesOldLeaseAck() {
        wire.defer = true; surface.close(); wire.listener.disconnected(new ChatFailure("OFFLINE"));
        wire.listener.connected(); wire.reply(0, true);
        assertEquals(2, wire.names.size());
        ChatRealtime.Surface replacement = rt.open(room);
        assertEquals("conversation.subscribe", wire.names.get(2));
        replacement.close(); rt.close(); wire.reply(1, true);
        assertEquals(3, wire.names.size());
    }
    @Test public void releasingRoomDoesNotProcessMessageOrSendReceipt() {
        wire.defer = true; surface.close(); emit(new Message(message(1)));
        assertTrue(chat.snapshot().messages.isEmpty()); assertTrue(web.receiptRequests.isEmpty());
    }
    @Test public void sharedPendingLeaseIsReleasedOnlyAfterLastSurfaceCloses() {
        wire.listener.disconnected(new ChatFailure("OFFLINE")); wire.defer = true;
        wire.listener.connected(); ChatRealtime.Surface bubble = rt.open(room);
        surface.close(); wire.reply(0, true);
        assertEquals(2, wire.names.size()); assertEquals(2, web.metadata.size());
        bubble.close(); assertEquals("conversation.unsubscribe", wire.names.get(2));
        wire.reply(1, true); wire.reply(0, true); assertEquals(3, wire.names.size());
    }
    @Test public void closingReopenedSurfaceBeforeReleaseAckDoesNotAcquireAgain() {
        wire.defer = true; surface.close();
        ChatRealtime.Surface replacement = rt.open(room); replacement.close(); wire.reply(0, true);
        assertEquals(2, wire.names.size()); assertEquals(1, web.metadata.size());
    }
    @Test public void explicitRetryCleansUncertainReleaseWithoutAnOpenSurface() {
        wire.defer = true; surface.close();
        wire.replies.get(0).onFailure(new ChatFailure("TIMEOUT")); rt.retrySync();
        assertEquals("conversation.subscribe", wire.names.get(2)); wire.reply(1, true);
        assertEquals("conversation.unsubscribe", wire.names.get(3)); wire.reply(2, true);
        rt.retrySync(); assertEquals(4, wire.names.size());
    }
    @Test public void typingExpiresIgnoresOlderStopAndResetsOffline() {
        emit(new Typing(peer,true,clock.instant().plusSeconds(5)));
        emit(new Typing(peer,false,clock.instant()),clock.instant().minusSeconds(1));
        assertTrue(surface.typingUsers().contains(peer));
        clock.now=clock.now.plusSeconds(6); assertTrue(surface.typingUsers().isEmpty());
        emit(new Typing(peer,true,clock.instant().plusSeconds(5)));
        wire.listener.disconnected(new ChatFailure("OFFLINE")); assertTrue(surface.typingUsers().isEmpty());
    }
    @Test public void presenceRespectsTimestampPrivacyAndDisconnect() {
        emit(new Presence(peer,Presence.State.ONLINE,null));
        emit(new Presence(peer,Presence.State.OFFLINE,clock.instant()),clock.instant().minusSeconds(2));
        assertEquals(Presence.State.ONLINE,rt.activity(peer).state);
        clock.now=clock.now.plusSeconds(1);
        emit(new Presence(peer,Presence.State.UNKNOWN,clock.instant())); assertNull(rt.activity(peer).lastSeenAt);
        wire.listener.disconnected(new ChatFailure("OFFLINE")); assertNull(rt.activity(peer));
    }
    @Test public void membershipRemovalClearsDraftCancelsHttpAndRejectsLateEvents() {
        ready(); chat.saveDraft("private draft"); ChatMessage m=message(1);
        emit(new Membership(scope.userId,Membership.Action.REMOVED));
        page(0,null,m); emit(new Message(m));
        assertFalse(chat.snapshot().active); assertEquals("",chat.snapshot().draft);
        assertTrue(api.history.get(0).cancelled); assertTrue(chat.snapshot().messages.isEmpty());
    }
    @Test public void sessionRevocationClosesSocketAndCancelsAllCallbacks() {
        ready(); chat.saveDraft("private"); emit(new SessionRevoked());
        page(0,null,message(1)); assertTrue(wire.closed); assertFalse(repo.isActive(scope));
        assertTrue(chat.snapshot().messages.isEmpty());
    }
    @Test public void replacedAccountRejectsOldSocketAndHttp() {
        ready(); repo.activateSession(id()); page(0,null,message(1)); emit(new Message(message(2)));
        assertFalse(rt.isOnline()); assertTrue(chat.snapshot().messages.isEmpty());
    }
    @Test public void subscribeDeniedRevokesCachedConversation() {
        // First successful subscription already happened; test a reconnect ACK failure.
        chat.saveDraft("private"); wire.listener.disconnected(new ChatFailure("OFFLINE"));
        wire.ackFailure="ACCESS_DENIED"; wire.listener.connected();
        assertFalse(chat.snapshot().active); assertEquals("",chat.snapshot().draft);
    }
    @Test public void reconnectIgnoresPriorEpochHttpEvenIfCancellationRaces() {
        ready(); wire.listener.disconnected(new ChatFailure("OFFLINE")); wire.listener.connected();
        page(0,null,message(1)); assertTrue(chat.snapshot().messages.isEmpty());
        ready(); page(1,null,message(2)); assertEquals(1,chat.snapshot().messages.size());
    }
    @Test public void reconnectRepairsGapBelowHighestOutOfOrderSocketMessage() {
        ChatMessage old=message(1), latest=message(5), missing=message(3);
        chat.acceptRemote(old); chat.acceptRemote(latest);
        wire.listener.disconnected(new ChatFailure("OFFLINE")); wire.listener.connected(); ready();
        page(0,"gap",latest); page(1,null,old,missing);
        assertEquals(3,chat.snapshot().messages.size());
    }
    @Test public void callSignalForwardsExactPayloadAndNoAutomaticReplay() {
        CallSignal signal=new CallSignal(id(),id(),id(),CallSignal.Type.OFFER,"sdp",null);
        List<Boolean> result=new ArrayList<>(); rt.sendCallSignal(signal,new ChatApi.Callback<Boolean>() {
            public void onSuccess(Boolean value) { result.add(value); }
            public void onFailure(ChatFailure error) { fail(error.code); }
        });
        assertSame(signal,wire.signal); assertEquals(Collections.singletonList(true),result);
        wire.listener.disconnected(new ChatFailure("OFFLINE")); wire.listener.connected();
        assertEquals(1,wire.names.stream().filter("call.signal"::equals).count());
    }
    @Test public void listenerClosesAndDeduplicatesIncomingCalls() {
        List<Event> calls=new ArrayList<>(); Subscription listener=rt.addEventListener(calls::add);
        Event e=new Event(id(),null,clock.instant(),new IncomingSignal(peer,
                new CallSignal(id(),id(),id(),CallSignal.Type.ICE,null,new CallSignal.Candidate("ice",null,null))));
        wire.listener.event(e); wire.listener.event(e); assertEquals(1,calls.size());
        listener.close(); emit(new CallChanged(id(),1,true)); assertEquals(1,calls.size());
    }
    @Test public void signalRejectsInvalidUnionAndUtf8Oversize() {
        assertThrows(IllegalArgumentException.class,()->new CallSignal(id(),id(),id(),CallSignal.Type.ICE,"sdp",null));
        assertThrows(IllegalArgumentException.class,()->new CallSignal(id(),id(),id(),CallSignal.Type.OFFER,"界".repeat(22000),null));
        assertThrows(IllegalArgumentException.class,()->new CallSignal.Candidate("a".repeat(4097),null,null));
    }
    @Test public void receiptCountsAdvanceWithoutChangingContentRevisionAndNeverRegress() {
        ChatMessage m=message(1); chat.acceptRemote(m);
        surface.visibleMessages(Collections.singleton(m.id));
        emit(new Receipt(room,peer,1,1));
        ChatMessage read=m.advanceReceipts(new ChatMessage.ReceiptCounts(1,1,1));
        web.messages.get(0).ok(read); chat.acceptRemote(m);
        assertEquals(1,chat.snapshot().messages.get(0).message.receiptCounts.readCount);
        assertEquals(1,chat.snapshot().messages.get(0).message.revision);
    }
    @Test public void hiddenSurfaceDoesNotSendReadAndLateVisibleFetchCannotRestoreRevokedData() {
        ready(); ChatMessage m=message(1); page(0,null,m);
        surface.visibleMessages(Collections.singleton(m.id));
        surface.visibleMessages(Collections.emptyList());
        assertEquals(2,web.receiptRequests.size()); // delivered + one visible read
        emit(new Receipt(room,peer,1,1)); assertTrue(web.messages.isEmpty());
        surface.visibleMessages(Collections.singleton(m.id)); emit(new Receipt(room,peer,1,1));
        emit(new Membership(scope.userId,Membership.Action.REMOVED));
        web.messages.get(0).ok(m); assertFalse(chat.snapshot().active);
    }
    @Test public void explicitRetryRecoversTransientAckFailureAndStaleAckIsIgnored() {
        wire.listener.disconnected(new ChatFailure("OFFLINE")); wire.ackFailure="TIMEOUT";
        wire.listener.connected(); assertEquals("TIMEOUT",rt.failure().code);
        wire.ackFailure=null; rt.retrySync(); ready(); page(0,null,message(1));
        assertEquals(1,chat.snapshot().messages.size());
    }
    private ChatMessage[] range(int start, int count) {
        ChatMessage[] rows = new ChatMessage[count];
        for (int i = 0; i < count; i++) rows[i] = message(start + i);
        return rows;
    }
    @Test public void coldOpenOnlyFetchesNewestPageEvenWithMoreHistory() {
        ready();
        page(0, "still-older", range(400, ChatRepository.PAGE_SIZE));
        assertEquals(1, api.history.size());
        assertEquals(30, chat.snapshot().messages.size());
        assertEquals(400, chat.oldestLiveSequence());
        assertNull(surface.syncFailure());
    }
    @Test public void reconnectStopsAtKnownMessagePreservingOpaqueCursor() {
        ChatMessage boundary = message(30);
        chat.acceptRemote(boundary);
        wire.listener.disconnected(new ChatFailure("OFFLINE"));
        wire.listener.connected();
        ready();
        page(0, " +/cursor=a== ", range(61, 30));
        assertEquals(" +/cursor=a== ", api.history.get(1).cursor);
        page(1, "more", range(31, 30));
        page(2, "unneeded", boundary);
        assertEquals(3, api.history.size());
        assertEquals(61, chat.snapshot().messages.size());
        assertNull(surface.syncFailure());
    }
    @Test public void oversizedCatchupDoesNotCommitAPartialPage() {
        ready();
        page(0, null, range(1, ChatRepository.PAGE_SIZE + 1));
        assertEquals("INVALID_RESPONSE", surface.syncFailure().code);
        assertTrue(chat.snapshot().messages.isEmpty());
    }
    @Test public void emptyCatchupWithCursorCannotLoop() {
        ready();
        page(0, "loop");
        assertEquals("INVALID_RESPONSE", surface.syncFailure().code);
        assertEquals(1, api.history.size());
    }
    @Test public void unorderedCatchupRejectsWholePage() {
        ready();
        page(0, null, message(2), message(4), message(3));
        assertEquals("INVALID_RESPONSE", surface.syncFailure().code);
        assertTrue(chat.snapshot().messages.isEmpty());
    }
    @Test public void overlappingOlderPageCannotChangeAlreadyCommittedRows() {
        ChatMessage boundary = message(1), duplicate = message(5);
        chat.acceptRemote(boundary);
        wire.listener.disconnected(new ChatFailure("OFFLINE"));
        wire.listener.connected();
        ready();
        page(0, "older", duplicate, message(6));
        page(1, "another", message(4), duplicate);
        assertEquals("INVALID_RESPONSE", surface.syncFailure().code);
        assertEquals(3, chat.snapshot().messages.size());
        assertEquals(2, api.history.size());
    }
    @Test public void invalidCatchupCursorStopsWithTypedFailure() {
        chat.acceptRemote(message(1)); wire.listener.disconnected(new ChatFailure("OFFLINE")); wire.listener.connected(); ready(); page(0,"repeat",message(5)); page(1,"repeat",message(3));
        assertEquals("INVALID_RESPONSE",rt.failure().code); assertEquals(2,api.history.size());
    }
    @Test public void syncFailureClearsAsSoonAsTheRoomResubscribes() {
        // Reproduces "Mất kết nối" while messages keep arriving: a failed catch-up used to keep
        // reporting offline because the failure was global and never cleared.
        Completion result = new Completion(); rt.open(room, result);
        web.metadata.get(0).callback.onFailure(new ChatFailure("TIMEOUT"));
        assertEquals("TIMEOUT", surface.syncFailure().code);
        wire.listener.disconnected(new ChatFailure("OFFLINE")); wire.listener.connected(); ready();
        assertNull(surface.syncFailure());
    }
    @Test public void roomFailureIsNotReportedToOtherConversations() {
        ready();
        String other = id();
        ChatRealtime.Surface second = rt.open(other);
        try {
            // The second room's catch-up fails; the first room keeps flowing messages.
            web.metadata.get(web.metadata.size() - 1).callback.onFailure(new ChatFailure("TIMEOUT"));
            assertNotNull(second.syncFailure());
            assertNull("another room's failure must not paint this conversation offline",
                    surface.syncFailure());
        } finally { second.close(); }
    }
    @Test public void retrySyncDropsThePreviousFailureBeforeTheOutcomeIsKnown() {
        web.metadata.get(0).callback.onFailure(new ChatFailure("TIMEOUT"));
        assertNotNull(surface.syncFailure());
        rt.retrySync();
        assertNull("retry must not keep the stale banner", surface.syncFailure());
        ready();
        assertNull(surface.syncFailure());
    }
    @Test public void surfaceOpenedIntoEstablishedRoomIsAlreadyInSync() {
        ready();
        assertNull(surface.syncFailure());
        String other = id();
        ChatRealtime.Surface second = rt.open(other);
        assertNull("a new surface owns no failure of its own", second.syncFailure());
        second.close();
    }
    @Test public void failedBackgroundReceiptDoesNotPaintTheRoomOffline() {
        // Reproduces the "Mất kết nối - đang chờ đồng bộ" banner: a receipt request that timed out
        // or was rate-limited is background reconciliation, not evidence the room stopped syncing.
        ready(); ChatMessage m = message(1); page(0, null, m);
        assertEquals(1, web.receiptRequests.size());
        web.receiptRequests.get(0).callback.onFailure(new ChatFailure("RATE_LIMITED", clock.instant().plusSeconds(30)));
        assertNull(surface.syncFailure());
        assertTrue(rt.isOnline());
        assertTrue(chat.snapshot().active);
    }
    @Test public void failedBackgroundMessageFetchKeepsTheRoomSynchronized() {
        ready(); ChatMessage m = message(1); page(0, null, m);
        surface.visibleMessages(Collections.singleton(m.id));
        emit(new Receipt(room, peer, 1, 1));
        assertFalse("receipt must reconcile the visible row", web.messages.isEmpty());
        web.messages.get(0).callback.onFailure(new ChatFailure("RATE_LIMITED", clock.instant().plusSeconds(30)));
        assertNull(surface.syncFailure());
        assertTrue(rt.isOnline());
    }
    static String id() { return UUID.randomUUID().toString(); }
    private ChatMessage message(long seq) {
        return new ChatMessage(id(),id(),room,peer,seq,ChatMessage.Type.TEXT,"text",
                Collections.emptyList(),null,null,false,false,Collections.emptyList(),false,
                new ChatMessage.ReceiptCounts(1,0,0),clock.instant(),1);
    }
    static class MutableClock extends Clock {
        Instant now=Instant.parse("2026-12-09T00:00:00Z");
        public Instant instant() { return now; }
        public ZoneId getZone() { return ZoneOffset.UTC; }
        public Clock withZone(ZoneId zone) { return this; }
    }
    static class Call<T> implements Subscription {
        final ChatApi.Callback<T> callback; boolean closed;
        Call(ChatApi.Callback<T> callback) { this.callback=callback; }
        void ok(T value) { callback.onSuccess(value); }
        public void close() { closed=true; }
    }
    static class Wire implements Socket {
        Listener listener; boolean closed; String ackFailure; CallSignal signal;
        boolean defer;
        List<ChatApi.Callback<Boolean>> replies = new ArrayList<>();
        void reply(int index, boolean value) { replies.get(index).onSuccess(value); }
        List<String> names=new ArrayList<>(),rooms=new ArrayList<>();
        public Subscription connect(SessionScope scope,Listener listener) { this.listener=listener; return ()->closed=true; }
        public Subscription command(String name,String requestId,String room,Boolean typing,CallSignal signal,ChatApi.Callback<Boolean> cb) {
            names.add(name); rooms.add(room); if (signal!=null) this.signal=signal;
            if (defer) { replies.add(cb); return () -> { }; }
            if (ackFailure!=null) cb.onFailure(new ChatFailure(ackFailure)); else cb.onSuccess(true);
            return ()->{ };
        }
    }
    static class Web implements Http {
        List<Call<Boolean>> metadata=new ArrayList<>();
        List<Call<ChatMessage>> messages=new ArrayList<>(); List<String> messageIds=new ArrayList<>();
        List<Call<Receipt>> receiptRequests=new ArrayList<>();
        public Subscription conversation(SessionScope scope,String id,ChatApi.Callback<Boolean> cb) {
            Call<Boolean> call=new Call<>(cb); metadata.add(call); return call;
        }
        public Subscription message(SessionScope scope,String id,ChatApi.Callback<ChatMessage> cb) {
            Call<ChatMessage> call=new Call<>(cb); messages.add(call); messageIds.add(id); return call;
        }
        public Subscription receipts(SessionScope scope,String id,long delivered,long read,ChatApi.Callback<Receipt> cb) {
            assertTrue(read<=delivered); Call<Receipt> call=new Call<>(cb); receiptRequests.add(call); return call;
        }
    }
}
