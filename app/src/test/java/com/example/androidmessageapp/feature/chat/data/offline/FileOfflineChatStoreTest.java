package com.example.androidmessageapp.feature.chat.data.offline;

import com.example.androidmessageapp.feature.chat.data.offline.OfflineChatStore.Attachment;
import com.example.androidmessageapp.feature.chat.data.offline.OfflineChatStore.Callback;
import com.example.androidmessageapp.feature.chat.data.offline.OfflineChatStore.Command;
import com.example.androidmessageapp.feature.chat.data.offline.OfflineChatStore.Failure;
import com.example.androidmessageapp.feature.chat.data.offline.OfflineChatStore.Kind;
import com.example.androidmessageapp.feature.chat.data.offline.OfflineChatStore.Message;
import com.example.androidmessageapp.feature.chat.data.offline.OfflineChatStore.Scope;
import com.example.androidmessageapp.feature.chat.data.offline.OfflineChatStore.Snapshot;
import com.example.androidmessageapp.feature.chat.model.ChatMessage;
import com.example.androidmessageapp.feature.chat.data.ChatRepository;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class FileOfflineChatStoreTest {
    private static final String SERVER = "https://chat.example";
    private static final String USER = uuid(1000);
    private static final String CONVERSATION = uuid(2000);
    private static final Executor DIRECT = Runnable::run;

    private File root;
    private FileOfflineChatStore store;
    private Scope scope;

    @Before
    public void setUp() throws IOException {
        root = Files.createTempDirectory("offline-chat").toFile();
        store = new FileOfflineChatStore(root, DIRECT);
        scope = new Scope(SERVER, USER, CONVERSATION);
    }

    @After
    public void tearDown() {
        if (store != null) store.close();
        deleteTree(root);
    }

    @Test public void cachedQuoteKeepsTheOriginalAuthorAndLimitsPreviewToThisAccount() throws Exception {
        ChatMessage reply = new ChatMessage(uuid(41), uuid(42), CONVERSATION, USER, 13, ChatMessage.Type.TEXT,
                "reply", Collections.emptyList(), null,
                new ChatMessage.ReplyPreview(uuid(43), uuid(44), null, ChatMessage.Type.TEXT, false),
                false, false, Collections.emptyList(), false, new ChatMessage.ReceiptCounts(1,0,0), Instant.now(), 1);
        List<Message> messages = new ArrayList<>();
        for (int i=1; i<=12; i++) messages.add(message(i, Kind.TEXT));
        messages.add(Message.of(reply));
        expectSuccess(Void.class, cb -> store.cache(scope, messages, cb));
        String raw;
        try (java.util.stream.Stream<java.nio.file.Path> paths = Files.walk(root.toPath())) {
            raw = Files.readString(paths.filter(p -> p.endsWith("state.json")).findFirst().get());
        }
        List<Message> preview = FileOfflineChatStore.latest(scope, raw, 12);
        assertEquals(12, preview.size());
        assertEquals(2, preview.get(0).sequence);
        assertEquals(uuid(44), ChatRepository.cachedMessage(CONVERSATION, preview.get(11)).replyTo.senderId);
        assertTrue(FileOfflineChatStore.latest(new Scope(SERVER, uuid(999), CONVERSATION), raw, 12).isEmpty());
    }

    @Test
    public void restartRestoresDraftPendingAndHistory() {
        expectSuccess(Void.class, callback -> store.saveDraft(scope, "half written", callback));
        Command text = command(uuid(5000), Kind.TEXT, "pending text", Collections.emptyList());
        Command file = command(uuid(5001), Kind.FILE, "caption",
                Collections.singletonList(uuid(5100)));
        expectSuccess(Void.class, callback -> store.enqueue(scope, text, callback));
        expectSuccess(Void.class, callback -> store.enqueue(scope, file, callback));
        expectSuccess(Void.class, callback -> store.cache(scope,
                Arrays.asList(message(1, Kind.TEXT), message(2, Kind.FILE)), callback));
        store.close();

        store = new FileOfflineChatStore(root, DIRECT);
        Snapshot snapshot = expectSuccess(Snapshot.class, callback -> store.load(scope, callback));

        assertEquals("half written", snapshot.draft);
        assertEquals(2, snapshot.pending.size());
        assertEquals(text.clientMessageId, snapshot.pending.get(0).clientMessageId);
        assertEquals("pending text", snapshot.pending.get(0).text);
        assertEquals(Collections.emptyList(), snapshot.pending.get(0).attachmentIds);
        assertEquals(file.clientMessageId, snapshot.pending.get(1).clientMessageId);
        assertEquals(Collections.singletonList(uuid(5100)), snapshot.pending.get(1).attachmentIds);
        assertEquals(2, snapshot.history.size());
        assertEquals(1L, snapshot.history.get(0).sequence);
        assertEquals(2L, snapshot.history.get(1).sequence);
        assertEquals(Kind.FILE, snapshot.history.get(1).kind);
        assertEquals(Collections.singletonList(uuid(3000 + 2)),
                ids(snapshot.history.get(1).attachments));
        assertEquals("voice-2.aac", snapshot.history.get(1).attachments.get(0).fileName);
        assertEquals("audio/aac", snapshot.history.get(1).attachments.get(0).mimeType);
        assertEquals(2048L, snapshot.history.get(1).attachments.get(0).sizeBytes);
    }

    @Test
    public void sameClientMessageIdIsIdempotentAndNeverRewritten() {
        String id = uuid(5200);
        expectSuccess(Void.class, callback -> store.enqueue(scope,
                command(id, Kind.TEXT, "keep me", Collections.emptyList()), callback));
        expectSuccess(Void.class, callback -> store.enqueue(scope, Command.restore(id, Kind.TEXT,
                "keep me", null, Collections.emptyList(), Instant.ofEpochMilli(99)), callback));

        Snapshot snapshot = expectSuccess(Snapshot.class, callback -> store.load(scope, callback));
        assertEquals(1, snapshot.pending.size());
        assertEquals("keep me", snapshot.pending.get(0).text);

        Failure conflict = expectFailure(Void.class, callback -> store.enqueue(scope,
                command(id, Kind.TEXT, "edited", Collections.emptyList()), callback));
        assertEquals(Failure.CONFLICT.code, conflict.code);
        snapshot = expectSuccess(Snapshot.class, callback -> store.load(scope, callback));
        assertEquals(1, snapshot.pending.size());
        assertEquals("keep me", snapshot.pending.get(0).text);
    }

    @Test
    public void lostResponseEchoIsReconciledBeforeRetry() {
        Command pending = command(uuid(5300), Kind.TEXT, "sent once", Collections.emptyList());
        expectSuccess(Void.class, callback -> store.enqueue(scope, pending, callback));
        store.close();

        store = new FileOfflineChatStore(root, DIRECT);
        Snapshot recovered = expectSuccess(Snapshot.class, callback -> store.load(scope, callback));
        assertEquals(1, recovered.pending.size());

        Message echo = Message.restore(uuid(5301), pending.clientMessageId, USER, Kind.TEXT,
                "sent once", null, Collections.emptyList(), false, 7, Instant.ofEpochMilli(7));
        expectSuccess(Void.class, callback -> store.cache(scope, Collections.singletonList(echo), callback));
        expectSuccess(Void.class, callback -> store.acknowledge(scope, pending.clientMessageId, callback));

        Snapshot next = expectSuccess(Snapshot.class, callback -> store.load(scope, callback));
        assertEquals(0, next.pending.size());
        assertEquals(1, next.history.size());
        assertEquals(pending.clientMessageId, next.history.get(0).clientMessageId);

        expectSuccess(Void.class, callback -> store.enqueue(scope, pending, callback));
        Snapshot retried = expectSuccess(Snapshot.class, callback -> store.load(scope, callback));
        assertEquals(1, retried.pending.size());
        assertEquals(pending.clientMessageId, retried.pending.get(0).clientMessageId);
    }

    @Test
    public void draftPersistsUntilExplicitlyCleared() {
        expectSuccess(Void.class, callback -> store.saveDraft(scope, "draft", callback));
        store.close();
        store = new FileOfflineChatStore(root, DIRECT);
        assertEquals("draft", expectSuccess(Snapshot.class,
                callback -> store.load(scope, callback)).draft);

        expectSuccess(Void.class, callback -> store.saveDraft(scope, "", callback));
        assertEquals("", expectSuccess(Snapshot.class,
                callback -> store.load(scope, callback)).draft);
    }

    @Test
    public void accountsAndServersStayIsolated() {
        Scope otherUser = new Scope(SERVER, uuid(1001), CONVERSATION);
        Scope otherServer = new Scope("https://second.example", USER, CONVERSATION);
        expectSuccess(Void.class, callback -> store.enqueue(scope,
                command(uuid(5400), Kind.TEXT, "a", Collections.emptyList()), callback));
        expectSuccess(Void.class, callback -> store.enqueue(otherUser,
                command(uuid(5401), Kind.TEXT, "b", Collections.emptyList()), callback));
        expectSuccess(Void.class, callback -> store.enqueue(otherServer,
                command(uuid(5402), Kind.TEXT, "c", Collections.emptyList()), callback));

        assertEquals("a", expectSuccess(Snapshot.class,
                callback -> store.load(scope, callback)).pending.get(0).text);
        assertEquals("b", expectSuccess(Snapshot.class,
                callback -> store.load(otherUser, callback)).pending.get(0).text);
        assertEquals("c", expectSuccess(Snapshot.class,
                callback -> store.load(otherServer, callback)).pending.get(0).text);

        expectSuccess(Void.class, callback -> store.clearAccount(SERVER, USER, callback));
        assertEquals(0, expectSuccess(Snapshot.class,
                callback -> store.load(scope, callback)).pending.size());
        assertEquals(1, expectSuccess(Snapshot.class,
                callback -> store.load(otherUser, callback)).pending.size());
        assertEquals(1, expectSuccess(Snapshot.class,
                callback -> store.load(otherServer, callback)).pending.size());
    }

    @Test
    public void corruptStoreIsSurfacedAndQuarantined() throws IOException {
        expectSuccess(Void.class, callback -> store.enqueue(scope,
                command(uuid(5500), Kind.TEXT, "stored", Collections.emptyList()), callback));
        File state = store.stateFile(scope);
        assertTrue(state.isFile());
        Files.write(state.toPath(), "this is not json".getBytes(StandardCharsets.UTF_8));

        Failure corrupt = expectFailure(Snapshot.class, callback -> store.load(scope, callback));
        assertEquals(Failure.CORRUPT_STORE.code, corrupt.code);

        Snapshot clean = expectSuccess(Snapshot.class, callback -> store.load(scope, callback));
        assertEquals("", clean.draft);
        assertEquals(0, clean.pending.size());
        assertEquals(0, clean.history.size());
        String[] names = state.getParentFile().list();
        assertNotNull(names);
        boolean quarantined = false;
        for (String name : names) if (name.startsWith("state.corrupt-")) quarantined = true;
        assertTrue(quarantined);
    }

    @Test
    public void rejectedExecutorLeavesStoreUntouched() {
        Executor rejected = task -> {
            throw new RejectedExecutionException("main thread busy");
        };
        FileOfflineChatStore rejectedStore = new FileOfflineChatStore(root, rejected);
        try {
            Failure failure = expectFailure(Void.class, callback -> rejectedStore.enqueue(scope,
                    command(uuid(5600), Kind.TEXT, "never accepted", Collections.emptyList()), callback));
            assertEquals(Failure.REJECTED.code, failure.code);
            assertFalse(rejectedStore.stateFile(scope).exists());
            failure = expectFailure(Void.class, callback -> rejectedStore.saveDraft(scope, "kept", callback));
            assertEquals(Failure.REJECTED.code, failure.code);
        } finally {
            rejectedStore.close();
        }
        assertEquals(0, expectSuccess(Snapshot.class,
                callback -> store.load(scope, callback)).pending.size());
    }

    @Test
    public void unwritableRootSurfacesIoFailure() throws IOException {
        File fileRoot = new File(root, "not-a-directory");
        Files.write(fileRoot.toPath(), new byte[]{1});
        FileOfflineChatStore broken = new FileOfflineChatStore(fileRoot, DIRECT);
        Failure failure = expectFailure(Void.class, callback -> broken.enqueue(scope,
                command(uuid(5700), Kind.TEXT, "unwritable", Collections.emptyList()), callback));
        assertEquals(Failure.IO_FAILURE.code, failure.code);
        broken.close();
    }

    @Test
    public void historyIsBoundedToNewestRows() {
        List<Message> messages = new ArrayList<>();
        for (long sequence = 1; sequence <= 205; sequence++) messages.add(message(sequence, Kind.TEXT));
        expectSuccess(Void.class, callback -> store.cache(scope, messages, callback));

        Snapshot snapshot = expectSuccess(Snapshot.class, callback -> store.load(scope, callback));
        assertEquals(OfflineChatStore.MAX_HISTORY, snapshot.history.size());
        assertEquals(6L, snapshot.history.get(0).sequence);
        assertEquals(205L, snapshot.history.get(snapshot.history.size() - 1).sequence);
    }

    @Test
    public void pendingLimitRejectsNewButKeepsExistingIdempotent() {
        String firstId = uuid(6000);
        Command first = command(firstId, Kind.TEXT, "first", Collections.emptyList());
        expectSuccess(Void.class, callback -> store.enqueue(scope, first, callback));
        for (int index = 1; index < OfflineChatStore.MAX_PENDING; index++) {
            Command command = command(uuid(6000 + index), Kind.TEXT, "text " + index,
                    Collections.emptyList());
            expectSuccess(Void.class, callback -> store.enqueue(scope, command, callback));
        }
        Failure limit = expectFailure(Void.class, callback -> store.enqueue(scope,
                command(uuid(7000), Kind.TEXT, "overflow", Collections.emptyList()), callback));
        assertEquals(Failure.LIMIT.code, limit.code);
        expectSuccess(Void.class, callback -> store.enqueue(scope, first, callback));
        assertEquals(OfflineChatStore.MAX_PENDING,
                expectSuccess(Snapshot.class, callback -> store.load(scope, callback)).pending.size());
    }

    @Test
    public void removeAndDropConversationFenceCachedRows() {
        Message second = message(2, Kind.TEXT);
        expectSuccess(Void.class, callback -> store.cache(scope,
                Arrays.asList(message(1, Kind.TEXT), second, message(3, Kind.TEXT)), callback));
        expectSuccess(Void.class, callback -> store.remove(scope, second.id, callback));
        Snapshot afterRemove = expectSuccess(Snapshot.class, callback -> store.load(scope, callback));
        assertEquals(2, afterRemove.history.size());

        Message recalled = Message.restore(uuid(7100), uuid(7101), USER, Kind.TEXT,
                null, null, Collections.emptyList(), true, 9, Instant.ofEpochMilli(9));
        expectSuccess(Void.class, callback -> store.cache(scope, Collections.singletonList(recalled), callback));
        Snapshot withRecall = expectSuccess(Snapshot.class, callback -> store.load(scope, callback));
        assertTrue(withRecall.history.get(2).recalled);

        expectSuccess(Void.class, callback -> store.dropConversation(scope, callback));
        Snapshot dropped = expectSuccess(Snapshot.class, callback -> store.load(scope, callback));
        assertEquals(0, dropped.history.size());
        assertEquals(0, dropped.pending.size());
        assertFalse(store.stateFile(scope).exists());
    }

    @Test
    public void closedStoreRejectsWork() {
        store.close();
        assertEquals(Failure.CLOSED.code,
                expectFailure(Snapshot.class, callback -> store.load(scope, callback)).code);
        assertEquals(Failure.CLOSED.code,
                expectFailure(Void.class, callback -> store.enqueue(scope,
                        command(uuid(7200), Kind.TEXT, "x", Collections.emptyList()), callback)).code);
    }

    @Test
    public void oversizedDraftIsRejectedWithoutWriting() {
        StringBuilder draft = new StringBuilder();
        for (int index = 0; index <= OfflineChatStore.MAX_TEXT; index++) draft.append('x');
        Failure failure = expectFailure(Void.class, callback -> store.saveDraft(scope, draft.toString(), callback));
        assertEquals(Failure.INVALID_INPUT.code, failure.code);
        assertEquals("", expectSuccess(Snapshot.class, callback -> store.load(scope, callback)).draft);
        assertFalse(store.stateFile(scope).exists());
    }

    private static Command command(String id, Kind kind, String text, List<String> attachments) {
        return Command.restore(id, kind, text, null, attachments, Instant.ofEpochMilli(1));
    }

    private static Message message(long sequence, Kind kind) {
        List<Attachment> attachments = kind == Kind.FILE
                ? Collections.singletonList(new Attachment(uuid(3000 + sequence), "voice-"
                        + sequence + ".aac", "audio/aac", 2048, Instant.ofEpochMilli(sequence)))
                : Collections.emptyList();
        return Message.restore(uuid(4000 + sequence), uuid(10_000 + sequence), USER, kind,
                kind == Kind.TEXT ? "message " + sequence : "file " + sequence,
                sequence > 1 ? uuid(4000 + sequence - 1) : null, attachments, false, sequence,
                Instant.ofEpochMilli(sequence));
    }

    private static List<String> ids(List<Attachment> attachments) {
        List<String> values = new ArrayList<>();
        for (Attachment attachment : attachments) values.add(attachment.id);
        return values;
    }

    private static String uuid(long value) {
        return new UUID(0, value).toString();
    }

    private static <T> T expectSuccess(Class<T> type, Consumer<Callback<T>> operation) {
        final Object[] value = new Object[1];
        operation.accept(new Callback<T>() {
            @Override public void onSuccess(T result) { value[0] = result; }
            @Override public void onFailure(Failure failure) { fail("Unexpected failure " + failure.code); }
        });
        return type.cast(value[0]);
    }

    private static <T> Failure expectFailure(Class<T> type, Consumer<Callback<T>> operation) {
        final Failure[] holder = new Failure[1];
        operation.accept(new Callback<T>() {
            @Override public void onSuccess(T result) { fail("Expected a failure but succeeded"); }
            @Override public void onFailure(Failure failure) { holder[0] = failure; }
        });
        assertNotNull("No callback delivered", holder[0]);
        return holder[0];
    }

    private static void deleteTree(File file) {
        if (file == null || !file.exists()) return;
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children != null) for (File child : children) deleteTree(child);
        }
        file.delete();
    }
}
