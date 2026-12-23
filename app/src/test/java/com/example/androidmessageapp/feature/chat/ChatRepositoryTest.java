package com.example.androidmessageapp.feature.chat;

import com.example.androidmessageapp.feature.chat.data.ChatFailure;
import com.example.androidmessageapp.feature.chat.data.ChatActions;
import com.example.androidmessageapp.feature.chat.data.ChatRepository;
import com.example.androidmessageapp.feature.chat.data.SessionScope;
import com.example.androidmessageapp.feature.chat.data.Subscription;
import com.example.androidmessageapp.feature.chat.model.ChatMessage;
import com.example.androidmessageapp.feature.chat.model.ChatSnapshot;
import com.example.androidmessageapp.feature.chat.model.MessagePage;
import com.example.androidmessageapp.feature.chat.model.MessageRow;
import com.example.androidmessageapp.feature.chat.model.SendTextRequest;
import org.junit.Before;
import org.junit.Test;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Queue;
import java.util.UUID;
import java.util.concurrent.Executor;
import static org.junit.Assert.*;

public class ChatRepositoryTest {
    private static final String USER = id(1);
    private static final String OTHER = id(2);
    private static final String CHAT = id(3);
    private static final String CHAT_TWO = id(4);
    private static final Instant NOW = Instant.parse("2026-12-09T00:00:00Z");
    private final FakeChatApi api = new FakeChatApi();
    private ChatRepository repository;
    private SessionScope session;
    private ChatRepository.Conversation conversation;

    @Before
    public void setUp() {
        repository = new ChatRepository(api, Runnable::run, Runnable::run,
                Clock.fixed(NOW, ZoneOffset.UTC));
        session = repository.activateSession(USER);
        conversation = repository.conversation(session, CHAT);
    }

    @Test
    public void timeoutAfterCommitRetriesExactPayloadAndConvergesWithRemote() {
        conversation.saveDraft("hello");
        String clientId = conversation.sendText("hello", id(80));
        FakeChatApi.Call<ChatMessage> first = api.sends.get(0);
        ChatMessage saved = api.commit(first, true);
        assertEquals(MessageRow.SendState.FAILED, row().sendState);
        assertTrue(conversation.retry(clientId));
        FakeChatApi.Call<ChatMessage> retry = api.sends.get(1);
        assertSame(first.request, retry.request);
        assertEquals(clientId, retry.request.clientMessageId);
        conversation.acceptRemote(saved);
        assertTrue(retry.cancelled);
        api.commit(retry, false); // deliberately deliver the HTTP callback after cancellation
        first.fail("SERVICE_UNAVAILABLE");
        assertEquals(1, api.savedCount());
        assertEquals(1, conversation.snapshot().messages.size());
        assertEquals(MessageRow.SendState.SENT, row().sendState);
        assertEquals(0, row().message.receiptCounts.deliveredCount);
        assertEquals("", conversation.snapshot().draft);
        assertFalse(conversation.retry(clientId));
    }

    @Test
    public void responseThenDuplicateEventAndOlderRevisionKeepOneStableRow() {
        String clientId = conversation.sendText("hello", null);
        String stableKey = row().stableKey;
        ChatMessage saved = api.commit(api.sends.get(0), false);
        conversation.acceptRemote(saved);
        conversation.acceptRemote(saved);
        assertEquals(stableKey, row().stableKey);
        assertEquals(1, conversation.snapshot().messages.size());
        ChatMessage recall = recalled(saved, 3);
        conversation.acceptRemote(recall);
        conversation.acceptRemote(saved);
        assertEquals(3, row().message.revision);
        assertTrue(row().message.recalled);
        assertNull(row().message.text);
        assertFalse(conversation.retry(clientId));
    }

    @Test
    public void repeatedNewSendHasNewKeyEvenWithSameText() {
        String first = conversation.sendText("hello", null);
        String second = conversation.sendText("hello", null);
        assertNotEquals(first, second);
        assertEquals(2, conversation.snapshot().messages.size());
    }

    @Test
    public void retryWaitsForResponseAndRejectsBusinessErrors() {
        String clientId = conversation.sendText("hello", null);
        assertFalse(conversation.retry(clientId));
        api.sends.get(0).fail("IDEMPOTENCY_CONFLICT");
        assertFalse(conversation.retry(clientId));
        assertEquals("IDEMPOTENCY_CONFLICT", row().failure.code);
        assertEquals(1, api.sends.size());
        assertFalse(new ChatFailure("ACCESS_DENIED").canRetryAt(NOW));
        assertFalse(new ChatFailure("VALIDATION_ERROR").canRetryAt(NOW));
        assertFalse(new ChatFailure("TOKEN_EXPIRED").canRetryAt(NOW));
    }

    @Test
    public void discardOnlyRemovesTerminalFailureAndKeepsTheSendOtherwise() {
        // A terminal rejection can be discarded: the row leaves the outbox for good.
        String terminalId = conversation.sendText("rejected", null);
        api.sends.get(0).fail("VALIDATION_ERROR");
        assertFalse(conversation.retry(terminalId));
        assertEquals(MessageRow.SendState.FAILED, row().sendState);
        assertTrue(conversation.discard(terminalId));
        assertEquals(0, conversation.snapshot().messages.size());

        // An uncertain send (no response yet) must never be discarded.
        String uncertainId = conversation.sendText("uncertain", null);
        assertEquals(1, conversation.snapshot().messages.size());
        assertFalse(conversation.discard(uncertainId));

        // A retryable failure also stays until the user retries or it is truly terminal.
        api.sends.get(1).fail("NETWORK_ERROR");
        assertFalse(conversation.discard(uncertainId));
        assertEquals(1, conversation.snapshot().messages.size());
    }

    @Test
    public void rateLimitHonorsRetryAfterAndDoesNotGuessWhenMissing() {
        String clientId = conversation.sendText("hello", null);
        api.sends.get(0).callback.onFailure(new ChatFailure("RATE_LIMITED", NOW.plusSeconds(30)));
        assertFalse(conversation.retry(clientId));
        assertFalse(new ChatFailure("RATE_LIMITED").canRetryAt(NOW));
        assertTrue(new ChatFailure("RATE_LIMITED", NOW).canRetryAt(NOW));
    }

    @Test
    public void syncApiCompletionDoesNotLeaveRequestInFlight() {
        api.synchronousSend = true;
        String clientId = conversation.sendText("hello", null);
        assertEquals(MessageRow.SendState.SENT, row().sendState);
        assertTrue(api.sends.get(0).cancelled);
        assertFalse(conversation.retry(clientId));
    }

    @Test
    public void historyMergesOverlappingPagesAndConcurrentNewMessagesBySeq() {
        assertTrue(conversation.refreshLatest());
        assertFalse(conversation.loadOlder());
        api.history.get(0).succeed(page("opaque+/= cursor", message(3), message(4)));
        assertTrue(conversation.loadOlder());
        assertEquals("opaque+/= cursor", api.history.get(1).cursor);
        conversation.acceptRemote(message(5));
        conversation.acceptRemote(message(2));
        api.history.get(1).succeed(page(null, message(1), message(2), message(3)));
        assertEquals(Arrays.asList(1L, 2L, 3L, 4L, 5L), sequences());
        assertFalse(conversation.loadOlder());
        assertTrue(conversation.refreshLatest());
        api.history.get(2).succeed(page("new-latest-cursor", message(4), message(5), message(6)));
        assertNull(conversation.snapshot().olderCursor); // refresh must not reset exhausted history
        assertEquals(Arrays.asList(1L, 2L, 3L, 4L, 5L, 6L), sequences());
    }

    @Test
    public void failedPageRetainsCursorAndRowsAndCanBeRetried() {
        conversation.refreshLatest();
        api.history.get(0).succeed(page("next", message(3)));
        conversation.loadOlder();
        api.history.get(1).fail("NETWORK_ERROR");
        assertEquals("next", conversation.snapshot().olderCursor);
        assertEquals(Collections.singletonList(3L), sequences());
        assertTrue(conversation.loadOlder());
        assertEquals("next", api.history.get(2).cursor);
        api.history.get(2).succeed(page(null, message(1), message(2)));
        assertNull(conversation.snapshot().historyFailure);
        assertEquals(Arrays.asList(1L, 2L, 3L), sequences());
    }

    @Test
    public void invalidBatchIsAtomicAndWrongConversationNeverLeaks() {
        conversation.acceptRemote(message(3));
        conversation.refreshLatest();
        api.history.get(0).succeed(page(null, message(1), messageIn(CHAT_TWO, 2)));
        assertEquals("INVALID_RESPONSE", conversation.snapshot().historyFailure.code);
        assertEquals(Collections.singletonList(3L), sequences());
        assertTrue(conversation.refreshLatest());
        api.history.get(1).succeed(page(null, message(2), message(1)));
        assertEquals("INVALID_RESPONSE", conversation.snapshot().historyFailure.code);
        assertEquals(Collections.singletonList(3L), sequences());
    }

    @Test
    public void unchangedCursorCannotCreateEndlessHistoryLoop() {
        conversation.refreshLatest();
        api.history.get(0).succeed(page("same", message(3)));
        conversation.loadOlder();
        api.history.get(1).succeed(page("same", message(1)));
        assertEquals("INVALID_RESPONSE", conversation.snapshot().historyFailure.code);
        assertEquals(Collections.singletonList(3L), sequences());
    }

    @Test
    public void differentSendersCanReuseClientIdButServerIdentitiesCannotCollide() {
        ChatMessage first = message(1);
        ChatMessage second = new ChatMessage(id(22), first.clientMessageId, CHAT, USER, 2,
                ChatMessage.Type.TEXT, "other", Collections.emptyList(), null, null,
                false, false, Collections.emptyList(), false, counts(), NOW, 1);
        conversation.acceptRemote(first);
        conversation.acceptRemote(second);
        assertEquals(Arrays.asList(1L, 2L), sequences());
        ChatMessage collision = new ChatMessage(id(23), first.clientMessageId, CHAT, OTHER, 3,
                ChatMessage.Type.TEXT, "collision", Collections.emptyList(), null, null,
                false, false, Collections.emptyList(), false, counts(), NOW, 1);
        assertThrows(IllegalArgumentException.class, () -> conversation.acceptRemote(collision));
        assertEquals(Arrays.asList(1L, 2L), sequences());
    }

    @Test
    public void searchHasIndependentOpaqueCursorAndRejectsPreviousQueryCallback() {
        conversation.refreshLatest();
        api.history.get(0).succeed(page("history-next", message(3)));
        conversation.search("first");
        FakeChatApi.Call<MessagePage> old = api.searches.get(0);
        conversation.search("second");
        assertTrue(old.cancelled);
        api.searches.get(1).succeed(page("search?cursor=+/", message(6), message(5)));
        old.succeed(page(null, message(90)));
        assertTrue(conversation.loadMoreSearch());
        assertEquals("second", api.searches.get(2).query);
        assertEquals("search?cursor=+/", api.searches.get(2).cursor);
        api.searches.get(2).succeed(page(null, message(5), message(4)));
        assertEquals(3, conversation.snapshot().searchResults.size());
        assertEquals(4, conversation.snapshot().searchResults.get(0).seq);
        assertEquals(6, conversation.snapshot().searchResults.get(2).seq);
        assertEquals("history-next", conversation.snapshot().olderCursor);
        assertFalse(conversation.loadMoreSearch());
        conversation.acceptRemote(recalled(message(5), 2));
        assertEquals(2, conversation.snapshot().searchResults.size());
    }

    @Test
    public void draftsAndConversationHandlesAreIsolatedAcrossUsersAndSameUserRelogin() {
        conversation.saveDraft("private A");
        ChatRepository.Conversation another = repository.conversation(session, CHAT_TWO);
        another.saveDraft("private B");
        assertSame(conversation, repository.conversation(session, CHAT));
        assertEquals("private A", conversation.snapshot().draft);
        assertEquals("private B", another.snapshot().draft);
        SessionScope next = repository.activateSession(OTHER);
        ChatRepository.Conversation fresh = repository.conversation(next, CHAT);
        assertEquals("", fresh.snapshot().draft);
        assertFalse(conversation.snapshot().active);
        assertThrows(IllegalStateException.class, () -> conversation.saveDraft("stale"));
        assertThrows(IllegalStateException.class, () -> repository.conversation(session, CHAT));
        SessionScope returned = repository.activateSession(USER);
        assertEquals("", repository.conversation(returned, CHAT).snapshot().draft);
        SessionScope relogin = repository.activateSession(USER);
        assertNotEquals(returned.generation, relogin.generation);
        assertThrows(IllegalStateException.class, () -> repository.conversation(returned, CHAT));
    }

    @Test
    public void logoutCancelsAllKindsOfIoAndIgnoresLateDataAndFailures() {
        conversation.sendText("private", null);
        conversation.refreshLatest();
        conversation.search("private");
        repository.close();
        assertTrue(api.sends.get(0).cancelled);
        assertTrue(api.history.get(0).cancelled);
        assertTrue(api.searches.get(0).cancelled);
        SessionScope next = repository.activateSession(OTHER);
        ChatRepository.Conversation fresh = repository.conversation(next, CHAT);
        api.commit(api.sends.get(0), false);
        api.history.get(0).succeed(page(null, message(1)));
        api.searches.get(0).fail("SESSION_REVOKED");
        assertTrue(fresh.snapshot().active);
        assertTrue(fresh.snapshot().messages.isEmpty());
        assertFalse(conversation.acceptRemote(message(2)));
    }

    @Test
    public void queuedWorkAndQueuedSnapshotsCannotCrossSessionBoundary() {
        QueuedExecutor io = new QueuedExecutor();
        QueuedExecutor notifications = new QueuedExecutor();
        repository = new ChatRepository(api, io, notifications, Clock.fixed(NOW, ZoneOffset.UTC));
        session = repository.activateSession(USER);
        conversation = repository.conversation(session, CHAT);
        List<ChatSnapshot> delivered = new ArrayList<>();
        conversation.observe(delivered::add);
        conversation.saveDraft("private");
        conversation.sendText("private", null);
        conversation.refreshLatest();
        repository.activateSession(OTHER);
        io.runAll();
        notifications.runAll();
        assertTrue(api.sends.isEmpty());
        assertTrue(api.history.isEmpty());
        assertEquals(1, delivered.size());
        assertFalse(delivered.get(0).active);
        assertEquals("", delivered.get(0).draft);
        assertTrue(delivered.get(0).messages.isEmpty());
    }

    @Test
    public void authorizationFailurePurgesOnlyThatConversationAndRevokedSessionPurgesAll() {
        ChatRepository.Conversation otherChat = repository.conversation(session, CHAT_TWO);
        conversation.saveDraft("private");
        conversation.refreshLatest();
        api.history.get(0).fail("ACCESS_DENIED");
        assertFalse(conversation.snapshot().active);
        assertTrue(otherChat.snapshot().active);
        otherChat.sendText("hello", null);
        api.sends.get(0).fail("SESSION_REVOKED");
        assertFalse(otherChat.snapshot().active);
        assertThrows(IllegalStateException.class, () -> repository.conversation(session, CHAT_TWO));
    }

    @Test
    public void explicitReauthorizationReplacesOnlyFencedHandleWithFreshEmptyState() {
        conversation.saveDraft("stale");
        conversation.acceptRemote(message(1));
        repository.revokeConversation(session, CHAT);
        assertFalse(conversation.snapshot().active);
        // Ordinary lookup must never resurrect a fenced handle.
        assertSame(conversation, repository.conversation(session, CHAT));

        ChatRepository.Conversation rejoined = repository.reauthorizeConversation(session, CHAT);
        assertNotSame(conversation, rejoined);
        assertTrue(rejoined.snapshot().active);
        assertEquals("", rejoined.snapshot().draft);
        assertTrue(rejoined.snapshot().messages.isEmpty());
        assertFalse(conversation.snapshot().active);
        assertSame(rejoined, repository.conversation(session, CHAT));
        assertSame(rejoined, repository.reauthorizeConversation(session, CHAT));
        assertThrows(IllegalStateException.class, () -> conversation.saveDraft("stale again"));
    }

    @Test
    public void actionFailureStaysWithActionAndDoesNotPurgeRoom() {
        ChatMessage message = message(1);
        conversation.acceptRemote(message);
        conversation.saveDraft("keep");
        ChatActions.Command recall = ChatActions.command(ChatActions.Kind.RECALL, message, null, null);
        List<ChatFailure> failures = new ArrayList<>();
        conversation.perform((apiSession, command, callback) -> {
            callback.onFailure(new ChatFailure("ACCESS_DENIED"));
            return Subscription.NONE;
        }, recall, failures::add);
        assertEquals(1, failures.size());
        assertEquals("ACCESS_DENIED", failures.get(0).code);
        assertTrue(conversation.snapshot().active);
        assertEquals("keep", conversation.snapshot().draft);
        assertEquals(Collections.singletonList(1L), sequences());

        conversation.perform((apiSession, command, callback) -> {
            callback.onFailure(new ChatFailure("SESSION_REVOKED"));
            return Subscription.NONE;
        }, recall, failures::add);
        assertEquals(2, failures.size());
        assertFalse(conversation.snapshot().active);
        assertThrows(IllegalStateException.class, () -> repository.conversation(session, CHAT));
    }

    @Test
    public void closingOneSurfaceObservationKeepsOtherSurfaceAndSharedDraft() {
        List<ChatSnapshot> main = new ArrayList<>();
        List<ChatSnapshot> bubble = new ArrayList<>();
        Subscription first = conversation.observe(main::add);
        conversation.observe(bubble::add);
        first.close();
        first.close();
        conversation.saveDraft("shared");
        assertEquals(1, main.size());
        assertEquals("shared", bubble.get(bubble.size() - 1).draft);
    }

    @Test
    public void logoutInsideObserverCannotDeliverOldSnapshotToAnotherObserver() {
        List<ChatSnapshot> second = new ArrayList<>();
        conversation.observe(state -> {
            if (state.draft.equals("private")) {
                repository.close();
            }
        });
        conversation.observe(second::add);
        conversation.saveDraft("private");
        for (ChatSnapshot state : second) {
            assertEquals("", state.draft);
        }
        assertFalse(second.get(second.size() - 1).active);
    }

    @Test
    public void changedIdentityInPageCannotPartiallyCommitEarlierRows() {
        ChatMessage saved = message(3);
        conversation.acceptRemote(saved);
        ChatMessage conflict = new ChatMessage(saved.id, saved.clientMessageId, CHAT, OTHER, 4,
                ChatMessage.Type.TEXT, "wrong seq", Collections.emptyList(), null, null,
                false, false, Collections.emptyList(), false, counts(), NOW, 2);
        conversation.refreshLatest();
        api.history.get(0).succeed(page(null, message(1), conflict));
        assertEquals("INVALID_RESPONSE", conversation.snapshot().historyFailure.code);
        assertEquals(Collections.singletonList(3L), sequences());
        assertEquals(1, row().message.revision);
    }

    @Test
    public void acknowledgementForAnotherSendDoesNotRemovePendingMessage() {
        conversation.sendText("hello", null);
        api.sends.get(0).succeed(message(1));
        assertEquals(MessageRow.SendState.FAILED, row().sendState);
        assertEquals("INVALID_RESPONSE", row().failure.code);
        assertNull(row().message);
    }

    @Test
    public void malformedIdExceptionDoesNotEchoInputOrRetainCause() {
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> repository.activateSession("private-invalid-id"));
        assertFalse(error.getMessage().contains("private-invalid-id"));
        assertNull(error.getCause());
    }

    @Test
    public void textLimitsCountUnicodeCodePointsAndWhitespaceDoesNotSend() {
        assertThrows(IllegalArgumentException.class, () -> conversation.sendText(" \n\t\u00a0", null));
        assertThrows(IllegalArgumentException.class, () -> conversation.sendText("a".repeat(4001), null));
        conversation.sendText("\uD83D\uDE00".repeat(4000), null);
        assertEquals(1, api.sends.size());
        assertThrows(IllegalArgumentException.class, () -> conversation.search("a".repeat(101)));
        assertThrows(IllegalArgumentException.class, () -> conversation.saveDraft("a".repeat(4001)));
    }

    @Test
    public void fakeEnforcesIdempotencyConflictForChangedBodyOrConversation() {
        conversation.sendText("hello", null);
        FakeChatApi.Call<ChatMessage> first = api.sends.get(0);
        api.commit(first, false);
        List<String> errors = new ArrayList<>();
        com.example.androidmessageapp.feature.chat.data.ChatApi.Callback<ChatMessage> callback =
                new com.example.androidmessageapp.feature.chat.data.ChatApi.Callback<ChatMessage>() {
                    public void onSuccess(ChatMessage value) { fail("Expected conflict"); }
                    public void onFailure(ChatFailure failure) { errors.add(failure.code); }
                };
        api.sendText(session, CHAT, new SendTextRequest(first.request.clientMessageId, "edited", null), callback);
        api.commit(api.sends.get(1), false);
        api.sendText(session, CHAT_TWO, first.request, callback);
        api.commit(api.sends.get(2), false);
        assertEquals(Arrays.asList("IDEMPOTENCY_CONFLICT", "IDEMPOTENCY_CONFLICT"), errors);
        assertEquals(1, api.savedCount());
    }

    @Test
    public void differentSendersCanUseSameClientIdWithoutCollapsingRows() {
        ChatMessage first = message(1);
        ChatMessage second = new ChatMessage(id(999), first.clientMessageId, CHAT, USER, 2,
                ChatMessage.Type.TEXT, "another sender", Collections.emptyList(), null, null,
                false, false, Collections.emptyList(), false, counts(), NOW, 1);
        conversation.acceptRemote(first);
        conversation.acceptRemote(second);
        assertEquals(Arrays.asList(1L, 2L), sequences());
        assertNotEquals(conversation.snapshot().messages.get(0).stableKey,
                conversation.snapshot().messages.get(1).stableKey);
    }

    @Test
    public void conflictingClientOrSequenceIdentityRejectsEntirePage() {
        ChatMessage saved = message(3);
        conversation.acceptRemote(saved);
        ChatMessage sameClient = new ChatMessage(id(999), saved.clientMessageId, CHAT, OTHER, 4,
                ChatMessage.Type.TEXT, "conflict", Collections.emptyList(), null, null,
                false, false, Collections.emptyList(), false, counts(), NOW, 1);
        conversation.refreshLatest();
        api.history.get(0).succeed(page(null, message(1), sameClient));
        assertEquals("INVALID_RESPONSE", conversation.snapshot().historyFailure.code);
        assertEquals(Collections.singletonList(3L), sequences());
        ChatMessage sameSeq = new ChatMessage(id(998), id(997), CHAT, OTHER, 3,
                ChatMessage.Type.TEXT, "conflict", Collections.emptyList(), null, null,
                false, false, Collections.emptyList(), false, counts(), NOW, 1);
        conversation.refreshLatest();
        api.history.get(1).succeed(page(null, message(1), sameSeq));
        assertEquals("INVALID_RESPONSE", conversation.snapshot().historyFailure.code);
        assertEquals(Collections.singletonList(3L), sequences());
    }

    @Test
    public void repeatedCursorCannotCommitRowsOrLoseRetryBoundary() {
        conversation.refreshLatest();
        api.history.get(0).succeed(page("opaque", message(3)));
        conversation.loadOlder();
        api.history.get(1).succeed(page("opaque", message(1), message(2)));
        assertEquals("INVALID_RESPONSE", conversation.snapshot().historyFailure.code);
        assertEquals("opaque", conversation.snapshot().olderCursor);
        assertEquals(Collections.singletonList(3L), sequences());
        assertTrue(conversation.loadOlder());
        assertEquals("opaque", api.history.get(2).cursor);
    }

    @Test
    public void closedObservationCannotDeliverQueuedPrivateSnapshot() {
        QueuedExecutor notifications = new QueuedExecutor();
        repository = new ChatRepository(api, Runnable::run, notifications,
                Clock.fixed(NOW, ZoneOffset.UTC));
        session = repository.activateSession(USER);
        conversation = repository.conversation(session, CHAT);
        List<ChatSnapshot> delivered = new ArrayList<>();
        Subscription observation = conversation.observe(delivered::add);
        conversation.saveDraft("private");
        observation.close();
        notifications.runAll();
        assertTrue(delivered.isEmpty());
        assertEquals("private", conversation.snapshot().draft);
    }

    private MessageRow row() {
        return conversation.snapshot().messages.get(0);
    }

    private List<Long> sequences() {
        List<Long> result = new ArrayList<>();
        for (MessageRow row : conversation.snapshot().messages) {
            result.add(row.message.seq);
        }
        return result;
    }

    private static MessagePage page(String cursor, ChatMessage... messages) {
        return new MessagePage(Arrays.asList(messages), cursor);
    }

    @Test
    public void pinsLoadFullListIndependentlyOfVisibleHistory() {
        // A pin far outside the visible history page is still reachable through pins().
        assertTrue(conversation.refreshPins());
        FakeChatApi.Call<MessagePage> request = api.pins.get(0);
        ChatMessage older = pinned(message(500));
        request.succeed(page(null, older));
        ChatSnapshot state = conversation.snapshot();
        assertTrue(state.pinsLoaded);
        assertFalse(state.loadingPins);
        assertEquals(1, state.pins.size());
        assertEquals(older.id, state.pins.get(0).id);
        // A pin failure never fences the conversation; it is reported as pinsFailure only.
        assertTrue(conversation.refreshPins());
        api.pins.get(1).fail("NETWORK_ERROR");
        ChatSnapshot failed = conversation.snapshot();
        assertTrue(failed.active);
        assertEquals("NETWORK_ERROR", failed.pinsFailure.code);
        assertFalse(failed.loadingPins);
    }

    @Test
    public void pinsAreDeduplicatedAndRemovedAfterAuthoritativeUnpin() {
        assertTrue(conversation.refreshPins());
        FakeChatApi.Call<MessagePage> first = api.pins.get(0);
        ChatMessage pinned = pinned(message(501));
        first.succeed(page("cursor-1", pinned));
        assertTrue(conversation.refreshPins());
        api.pins.get(1).succeed(page(null, pinned));
        assertEquals(1, conversation.snapshot().pins.size());

        ChatMessage unpinned = message(501);
        conversation.acceptRemote(unpinned);
        assertTrue(conversation.snapshot().pins.isEmpty());
    }

    private static ChatMessage message(long seq) {
        return messageIn(CHAT, seq);
    }

    private static ChatMessage messageIn(String conversationId, long seq) {
        return new ChatMessage(id(100 + seq), id(200 + seq), conversationId, OTHER, seq,
                ChatMessage.Type.TEXT, "text " + seq, Collections.emptyList(), null, null,
                false, false, Collections.emptyList(), false, counts(), NOW, 1);
    }

    private static ChatMessage pinned(ChatMessage old) {
        return new ChatMessage(old.id, old.clientMessageId, old.conversationId, old.senderId,
                old.seq, old.type, old.text, old.attachments, old.pollId, old.replyTo,
                old.forwarded, old.recalled, old.reactions, true, old.receiptCounts,
                old.createdAt, old.revision);
    }

    private static ChatMessage recalled(ChatMessage old, long revision) {
        return new ChatMessage(old.id, old.clientMessageId, old.conversationId, old.senderId,
                old.seq, old.type, null, Collections.emptyList(), null, null, old.forwarded,
                true, Collections.emptyList(), false, old.receiptCounts, old.createdAt, revision);
    }

    private static ChatMessage.ReceiptCounts counts() {
        return new ChatMessage.ReceiptCounts(1, 0, 0);
    }

    private static String id(long value) {
        return new UUID(0, value).toString();
    }

    private static final class QueuedExecutor implements Executor {
        private final Queue<Runnable> queue = new ArrayDeque<>();

        @Override
        public void execute(Runnable task) { queue.add(task); }

        void runAll() {
            while (!queue.isEmpty()) {
                queue.remove().run();
            }
        }
    }
}
