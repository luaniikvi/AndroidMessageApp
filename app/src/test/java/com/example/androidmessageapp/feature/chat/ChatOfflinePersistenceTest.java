package com.example.androidmessageapp.feature.chat;

import com.example.androidmessageapp.feature.chat.data.ChatRepository;
import com.example.androidmessageapp.feature.chat.data.SessionScope;
import com.example.androidmessageapp.feature.chat.data.offline.FileOfflineChatStore;
import com.example.androidmessageapp.feature.chat.model.ChatMessage;
import com.example.androidmessageapp.feature.chat.model.ChatSnapshot;
import com.example.androidmessageapp.feature.chat.model.MessageRow;
import com.example.androidmessageapp.feature.chat.model.SendTextRequest;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.UUID;
import java.util.concurrent.Executor;
import static org.junit.Assert.*;

/**
 * Durable draft/pending/history recovery across a repository restart, using the real file
 * store and an API that never acknowledges, so the pending row is what survives the
 * "process death" simulated by closing and rebuilding the graph.
 */
public class ChatOfflinePersistenceTest {
    private static final String USER = uuid(1);
    private static final String CHAT = uuid(3);
    private static final String SERVER = "https://chat.example";
    private static final Instant NOW = Instant.parse("2026-12-12T00:00:00Z");
    private static final Executor DIRECT = Runnable::run;

    private File root;
    private FileOfflineChatStore store;
    private FakeChatApi api;

    @Before
    public void setUp() throws IOException {
        root = Files.createTempDirectory("chat-offline").toFile();
        store = new FileOfflineChatStore(root, DIRECT);
        api = new FakeChatApi();
    }

    @After
    public void tearDown() {
        if (store != null) store.close();
        deleteTree(root);
    }

    private ChatRepository repository() {
        return new ChatRepository(api, DIRECT, DIRECT, Clock.fixed(NOW, ZoneOffset.UTC), store, SERVER);
    }

    /** Read the actual file immediately but deliver its captured snapshot after the next UI action. */
    private ChatRepository.Conversation restoreLater(ArrayDeque<Runnable> deliveries) {
        ChatRepository first = repository();
        first.conversation(first.activateSession(USER), CHAT).saveDraft("old draft");
        ChatRepository restarted = new ChatRepository(api, DIRECT, deliveries::addLast,
                Clock.fixed(NOW, ZoneOffset.UTC), store, SERVER);
        ChatRepository.Conversation chat = restarted.conversation(restarted.activateSession(USER), CHAT);
        assertEquals("", chat.snapshot().draft);
        assertEquals(1, deliveries.size());
        return chat;
    }

    @Test public void delayedRecoveryPreservesAnExplicitlyClearedDraft() {
        ArrayDeque<Runnable> deliveries = new ArrayDeque<>();
        ChatRepository.Conversation chat = restoreLater(deliveries);
        chat.saveDraft("new draft");
        chat.saveDraft("");
        deliveries.removeFirst().run();
        assertEquals("", chat.snapshot().draft);
    }

    @Test public void delayedRecoveryDoesNotRestoreTextAfterSending() {
        ArrayDeque<Runnable> deliveries = new ArrayDeque<>();
        ChatRepository.Conversation chat = restoreLater(deliveries);
        String id = chat.sendText("old draft", null);
        while (!deliveries.isEmpty()) deliveries.removeFirst().run();
        assertEquals("", chat.snapshot().draft);
        assertEquals(1, api.sends.size());
        assertEquals(id, api.sends.get(0).request.clientMessageId);
    }

    @Test public void delayedRecoveryStillRestoresUntouchedDraft() {
        ArrayDeque<Runnable> deliveries = new ArrayDeque<>();
        ChatRepository.Conversation chat = restoreLater(deliveries);
        deliveries.removeFirst().run();
        assertEquals("old draft", chat.snapshot().draft);
    }

    @Test
    public void draftAndPendingSurviveProcessDeathWithSameClientMessageId() {
        ChatRepository first = repository();
        SessionScope scope = first.activateSession(USER);
        ChatRepository.Conversation chat = first.conversation(scope, CHAT);
        chat.saveDraft("unsent draft");
        String clientId = chat.sendText("queued text", null);
        assertEquals(1, api.sends.size());
        // The API never acknowledges, so the row is still pending.
        assertEquals(1, chat.snapshot().messages.size());
        assertEquals(MessageRow.SendState.SENDING, chat.snapshot().messages.get(0).sendState);
        // Process death: the graph is abandoned WITHOUT close(), which is the logout path
        // that deliberately drops the account cache. Only the durable file remains.

        ChatRepository second = repository();
        SessionScope restored = second.activateSession(USER);
        ChatSnapshot snapshot = second.conversation(restored, CHAT).snapshot();
        assertTrue(snapshot.active);
        assertEquals("unsent draft", snapshot.draft);
        assertEquals(1, snapshot.messages.size());
        MessageRow pending = snapshot.messages.get(0);
        assertEquals(MessageRow.SendState.SENDING, pending.sendState);
        assertNotNull(pending.pendingRequest);
        assertEquals(clientId, pending.pendingRequest.clientMessageId);
        assertEquals("queued text", pending.pendingRequest.text);
        second.close();
    }

    @Test
    public void recoveredPendingIsResentInsteadOfSpinningForever() {
        ChatRepository first = repository();
        SessionScope scope = first.activateSession(USER);
        ChatRepository.Conversation chat = first.conversation(scope, CHAT);
        String clientId = chat.sendText("queued text", null);
        assertEquals(1, api.sends.size());
        // The first attempt never answers, so the row stays pending across process death.
        assertEquals(MessageRow.SendState.SENDING, chat.snapshot().messages.get(0).sendState);

        ChatRepository second = repository();
        SessionScope restored = second.activateSession(USER);
        ChatRepository.Conversation again = second.conversation(restored, CHAT);
        // Nothing else drives a restored row: without resuming it, the bubble stays "Đang gửi…"
        // until the user explicitly retries. The stable clientMessageId keeps this idempotent.
        assertEquals(2, api.sends.size());
        SendTextRequest resumed = api.sends.get(1).request;
        assertEquals(clientId, resumed.clientMessageId);
        assertEquals("queued text", resumed.text);
        api.sends.get(1).succeed(message(resumed.clientMessageId, "queued text"));
        assertEquals(MessageRow.SendState.SENT, again.snapshot().messages.get(0).sendState);
        second.close();
    }

    @Test
    public void recoveredPendingThatAlreadyReachedTheServerIsNotRendered() {
        ChatRepository first = repository();
        SessionScope scope = first.activateSession(USER);
        ChatRepository.Conversation chat = first.conversation(scope, CHAT);
        String clientId = chat.sendText("delivered", null);
        api.sends.get(0).succeed(message(clientId, "delivered"));
        assertEquals(MessageRow.SendState.SENT, chat.snapshot().messages.get(0).sendState);

        ChatRepository second = repository();
        SessionScope restored = second.activateSession(USER);
        ChatRepository.Conversation again = second.conversation(restored, CHAT);
        // History carries the acknowledged row, so the pending command is dropped, not resent.
        assertEquals(1, api.sends.size());
        assertEquals(1, again.snapshot().messages.size());
        assertEquals(MessageRow.SendState.SENT, again.snapshot().messages.get(0).sendState);
        second.close();
    }

    @Test public void restoresOnlyTheNewestWindowFromLongHistory() {
        ChatRepository first = repository();
        ChatRepository.Conversation chat = first.conversation(first.activateSession(USER), CHAT);
        for (int i = 1; i <= 40; i++) {
            chat.acceptRemote(new ChatMessage(uuid(500 + i), uuid(600 + i), CHAT, USER, i, ChatMessage.Type.TEXT,
                    "row " + i, Collections.emptyList(), null, null, false, false, Collections.emptyList(), false,
                    new ChatMessage.ReceiptCounts(1, 0, 0), NOW, 1));
        }
        ChatRepository second = repository();
        ChatRepository.Conversation restored = second.conversation(second.activateSession(USER), CHAT);
        assertEquals(0, restored.oldestLiveSequence());
        ChatSnapshot snapshot = restored.snapshot();
        assertEquals(30, snapshot.messages.size());
        assertEquals(11, snapshot.messages.get(0).message.seq);
        assertEquals(40, snapshot.messages.get(29).message.seq);
        second.close();
    }

    private static ChatMessage message(String clientId, String text) {
        return new ChatMessage(uuid(500), clientId, CHAT, USER, 46, ChatMessage.Type.TEXT, text,
                Collections.emptyList(), null, null, false, false, Collections.emptyList(), false,
                new ChatMessage.ReceiptCounts(1, 0, 0), NOW, 1);
    }

    @Test
    public void recoveredPendingRetryReusesIdentity() {
        ChatRepository first = repository();
        SessionScope scope = first.activateSession(USER);
        ChatRepository.Conversation chat = first.conversation(scope, CHAT);
        String clientId = chat.sendText("retry me", null);
        // Fail the in-flight attempt without the server committing, so the row records a
        // retryable failure before the process dies.
        api.sends.get(0).fail("NETWORK_ERROR");
        assertEquals(MessageRow.SendState.FAILED, chat.snapshot().messages.get(0).sendState);

        ChatRepository second = repository();
        SessionScope restored = second.activateSession(USER);
        ChatRepository.Conversation again = second.conversation(restored, CHAT);
        assertEquals(1, again.snapshot().messages.size());
        // Restore resumes the durable command once, reusing its identity.
        assertEquals(2, api.sends.size());
        assertEquals(clientId, api.sends.get(1).request.clientMessageId);
        // A resumed attempt that fails again is what the explicit retry then re-sends.
        api.sends.get(1).fail("NETWORK_ERROR");
        assertTrue(again.retry(clientId));
        assertEquals(3, api.sends.size());
        SendTextRequest retried = api.sends.get(2).request;
        assertEquals(clientId, retried.clientMessageId);
        assertEquals("retry me", retried.text);
        second.close();
    }

    @Test
    public void accountIsolationKeepsOtherUsersCacheUntouched() {
        ChatRepository first = repository();
        SessionScope mine = first.activateSession(USER);
        first.conversation(mine, CHAT).saveDraft("my draft");

        ChatRepository other = repository();
        SessionScope stranger = other.activateSession(uuid(9));
        assertEquals("", other.conversation(stranger, CHAT).snapshot().draft);
        other.close();

        ChatRepository back = repository();
        SessionScope again = back.activateSession(USER);
        assertEquals("my draft", back.conversation(again, CHAT).snapshot().draft);
        back.close();
    }

    @Test
    public void revokeDropsDurableCacheForThatConversation() {
        ChatRepository first = repository();
        SessionScope scope = first.activateSession(USER);
        first.conversation(scope, CHAT).saveDraft("remove me");

        ChatRepository second = repository();
        SessionScope restored = second.activateSession(USER);
        assertEquals("remove me", second.conversation(restored, CHAT).snapshot().draft);
        second.revokeConversation(restored, CHAT);

        ChatRepository third = repository();
        SessionScope fresh = third.activateSession(USER);
        assertEquals("", third.conversation(fresh, CHAT).snapshot().draft);
        third.close();
    }

    private static String uuid(long value) {
        return new UUID(0, value).toString();
    }

    private static void deleteTree(File file) {
        if (file == null || !file.exists()) return;
        File[] children = file.listFiles();
        if (children != null) for (File child : children) deleteTree(child);
        file.delete();
    }
}
