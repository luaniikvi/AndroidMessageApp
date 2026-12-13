package com.example.androidmessageapp.feature.chat;

import com.example.androidmessageapp.feature.chat.data.*;
import com.example.androidmessageapp.feature.chat.model.*;
import java.time.*;
import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class ChatAttachmentMetadataTest {
    static final String USER = id(1), ROOM = id(2), FILE = id(3);
    static final Instant NOW = Instant.parse("2026-12-11T00:00:00Z");
    final FakeChatApi api = new FakeChatApi();
    final ChatRepository repository = new ChatRepository(api, Runnable::run, Runnable::run,
            Clock.fixed(NOW, ZoneOffset.UTC));
    final SessionScope scope = repository.activateSession(USER);
    final ChatRepository.Conversation chat = repository.conversation(scope, ROOM);

    static String id(int n) { return String.format("00000000-0000-4000-8000-%012d", n); }
    static ChatMessage file(String room, int message, boolean recalled, long revision, String name, long size) {
        return new ChatMessage(id(message), id(message + 100), room, USER, message,
                ChatMessage.Type.FILE, null,
                recalled ? Collections.emptyList() : Collections.singletonList(new ChatMessage.Attachment(
                        FILE, ChatMessage.Purpose.CHAT, name, "text/plain", size, NOW)),
                null, null, false, recalled, Collections.emptyList(), false,
                new ChatMessage.ReceiptCounts(1, 0, 0), NOW, revision);
    }
    ChatMessage file() { return file(ROOM, 10, false, 1, "hello.txt", 5); }

    @Test public void resolvesExactMetadataAfterAuthenticatedHistoryMerge() {
        chat.refreshLatest();
        api.history.get(0).succeed(new MessagePage(Collections.singletonList(file()), null));
        AttachmentModels.Metadata value = repository.attachmentMetadata(scope, FILE);
        assertEquals(FILE, value.id); assertEquals("hello.txt", value.fileName);
        assertEquals("text/plain", value.mimeType); assertEquals(5, value.sizeBytes);
        assertEquals(ChatMessage.Purpose.CHAT, value.purpose); assertEquals(NOW, value.createdAt);
        assertNull(repository.attachmentMetadata(scope, id(99)));
    }
    @Test public void recallAndLateOlderProjectionCannotRestoreMetadata() {
        chat.acceptRemote(file());
        assertNotNull(repository.attachmentMetadata(scope, FILE));
        chat.acceptRemote(file(ROOM, 10, true, 2, "hello.txt", 5));
        chat.acceptRemote(file());
        assertNull(repository.attachmentMetadata(scope, FILE));
    }
    @Test public void roomRevocationDoesNotExposeItsRetainedRows() {
        chat.acceptRemote(file());
        repository.revokeConversation(scope, ROOM);
        assertNull(repository.attachmentMetadata(scope, FILE));
    }
    @Test public void sharedForwardRemainsResolvableFromAnotherActiveRoom() {
        chat.acceptRemote(file());
        repository.conversation(scope, id(20)).acceptRemote(file(id(20), 11, false, 1, "hello.txt", 5));
        repository.revokeConversation(scope, ROOM);
        assertNotNull(repository.attachmentMetadata(scope, FILE));
        repository.revokeConversation(scope, id(20));
        assertNull(repository.attachmentMetadata(scope, FILE));
    }
    @Test public void logoutInvalidatesMetadataAndLateEvents() {
        chat.acceptRemote(file()); repository.close();
        assertFalse(chat.acceptRemote(file()));
        assertNull(repository.attachmentMetadata(scope, FILE));
    }
    @Test public void sameUserReplacementCannotReuseOldScopeOrRows() {
        chat.acceptRemote(file());
        SessionScope replacement = repository.activateSession(USER);
        assertNull(repository.attachmentMetadata(scope, FILE));
        assertNull(repository.attachmentMetadata(replacement, FILE));
        repository.conversation(replacement, ROOM).acceptRemote(file());
        assertNotNull(repository.attachmentMetadata(replacement, FILE));
        assertNull(repository.attachmentMetadata(scope, FILE));
        assertNull(repository.attachmentMetadata(new SessionScope(USER, replacement.generation), FILE));
    }
    @Test public void rejectsUnsafeNamesAndOversizedMetadataBeforeBinaryTransfer() {
        for (ChatMessage message : Arrays.asList(file(ROOM, 10, false, 1, "../unsafe.txt", 5),
                file(ROOM, 10, false, 2, "hello.txt", AttachmentTransfer.MAX_BYTES + 1))) {
            chat.acceptRemote(message);
            assertThrows(IllegalArgumentException.class, () -> repository.attachmentMetadata(scope, FILE));
        }
    }
    @Test public void pendingOutboxAndUnknownIdsSupplyNoMetadata() {
        chat.sendText("unsent", null);
        assertNull(repository.attachmentMetadata(scope, FILE));
        assertThrows(IllegalArgumentException.class, () -> repository.attachmentMetadata(scope, "../file"));
    }
}
