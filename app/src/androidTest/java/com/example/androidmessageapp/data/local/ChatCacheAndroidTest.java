package com.example.androidmessageapp.data.local;

import android.content.Context;
import androidx.room.Room;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.androidmessageapp.core.contracts.ApiError;
import com.example.androidmessageapp.core.contracts.Callback;
import com.example.androidmessageapp.core.contracts.HttpTransport;
import com.example.androidmessageapp.core.contracts.Subscription;
import com.example.androidmessageapp.data.social.Json;
import com.example.androidmessageapp.data.social.SocialApi;
import com.example.androidmessageapp.data.social.model.Conversation;
import com.example.androidmessageapp.data.social.model.Page;
import com.example.androidmessageapp.feature.chat.data.offline.FileOfflineChatStore;
import com.example.androidmessageapp.feature.chat.data.offline.OfflineChatStore;
import com.example.androidmessageapp.feature.conversations.data.ConversationRepository;
import org.json.JSONArray;
import java.io.File;
import java.nio.file.Files;
import java.time.Instant;
import java.util.Collections;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import org.junit.Test;
import static org.junit.Assert.*;

public class ChatCacheAndroidTest {
    @Test public void inboxFallsBackToRoomOnlyForConnectivityFailures() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        AppDatabase db = Room.inMemoryDatabaseBuilder(context, AppDatabase.class).build();
        String server = "https://example.test";
        String user = UUID.randomUUID().toString();
        String id = UUID.randomUUID().toString();
        String body = Json.object("requestId", "test", "data", Json.object(
                "items", new JSONArray().put(Json.object(
                        "id", id, "type", "GROUP", "title", "Saved group",
                        "avatarAttachmentId", null, "peer", null, "myRole", "MEMBER",
                        "preferences", Json.object("pinned", false, "hidden", false, "muted", false),
                        "summary", Json.object("conversationId", id, "lastMessageId", null,
                                "lastMessagePreview", null, "lastMessageAt", null, "lastSeq", 0,
                                "unreadCount", 0),
                        "createdAt", Instant.now().toString())),
                "nextCursor", "server-cursor")).toString();
        ApiError[] error = {null};
        int[] requests = {0};
        HttpTransport transport = (request, policy, callback) -> {
            requests[0]++;
            if (error[0] == null) callback.onSuccess(new HttpTransport.Response(200, body));
            else callback.onError(error[0]);
            return Subscription.NONE;
        };
        try (SocialApi api = new SocialApi(transport, Runnable::run, Runnable::run)) {
            ConversationRepository online = new ConversationRepository(api, db.chatCacheDao(), server, user, Runnable::run);
            assertEquals("server-cursor", list(online).nextCursor);
            error[0] = new ApiError("OFFLINE", 0, null);
            ConversationRepository reopened = new ConversationRepository(api, db.chatCacheDao(), server, user, Runnable::run);
            reopened.cachedInbox(new Callback<ConversationRepository.Inbox>() {
                @Override public void onSuccess(ConversationRepository.Inbox inbox) {
                    assertTrue(inbox.fresh);
                    assertEquals(id, inbox.page.items.get(0).id);
                    assertEquals("server-cursor", inbox.page.nextCursor);
                }
                @Override public void onError(ApiError error) { fail(error.code); }
            });
            assertEquals(1, requests[0]);
            Page<Conversation> cached = list(reopened);
            assertEquals(id, cached.items.get(0).id);
            assertNull(cached.nextCursor);
            error[0] = new ApiError("ACCESS_DENIED", 403, null);
            assertEquals("ACCESS_DENIED", assertThrows(AssertionError.class, () -> list(reopened)).getMessage());
            error[0] = new ApiError("OFFLINE", 0, null);
            assertEquals("OFFLINE", assertThrows(AssertionError.class, () -> list(reopened)).getMessage());
        } finally { db.close(); }
    }

    private static Page<Conversation> list(ConversationRepository repository) {
        java.util.concurrent.atomic.AtomicReference<Page<Conversation>> result =
                new java.util.concurrent.atomic.AtomicReference<>();
        repository.list("", false, null, new Callback<Page<Conversation>>() {
            @Override public void onSuccess(Page<Conversation> page) { result.set(page); }
            @Override public void onError(ApiError failure) { throw new AssertionError(failure.code); }
        });
        return result.get();
    }

    @Test public void importsFileAndReconcilesPendingInRoom() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        File legacyRoot = Files.createTempDirectory(context.getCacheDir().toPath(), "chat-cache").toFile();
        OfflineChatStore.Scope scope = new OfflineChatStore.Scope("https://example.test",
                UUID.randomUUID().toString(), UUID.randomUUID().toString());
        String clientId = UUID.randomUUID().toString();
        Instant now = Instant.now();
        AppDatabase db = Room.inMemoryDatabaseBuilder(context, AppDatabase.class).build();
        try (OfflineChatStore old = new FileOfflineChatStore(legacyRoot, Runnable::run);
                OfflineChatStore room = new FileOfflineChatStore(legacyRoot, db)) {
            await(callback -> old.saveDraft(scope, "draft", callback));
            await(callback -> old.enqueue(scope, OfflineChatStore.Command.of(
                    new com.example.androidmessageapp.feature.chat.model.SendTextRequest(clientId, "sent", null)),
                    callback));
            OfflineChatStore.Snapshot imported = load(room, scope);
            assertEquals("draft", imported.draft);
            assertEquals(1, imported.pending.size());

            OfflineChatStore.Message echo = OfflineChatStore.Message.restore(UUID.randomUUID().toString(),
                    clientId, scope.userId, OfflineChatStore.Kind.TEXT, "sent", null,
                    Collections.emptyList(), false, 1, now);
            await(callback -> room.cache(scope, Collections.singletonList(echo), callback));

            try (OfflineChatStore reopened = new FileOfflineChatStore(legacyRoot, db)) {
                OfflineChatStore.Snapshot cached = load(reopened, scope);
                assertTrue(cached.pending.isEmpty());
                assertEquals("sent", cached.history.get(0).text);
                OfflineChatStore.Scope other = new OfflineChatStore.Scope(scope.serverId,
                        UUID.randomUUID().toString(), scope.conversationId);
                assertTrue(load(reopened, other).history.isEmpty());
                await(callback -> reopened.clearAccount(scope.serverId, scope.userId, callback));
                assertTrue(load(reopened, scope).history.isEmpty());
            }
        } finally { db.close(); }
    }

    private static OfflineChatStore.Snapshot load(OfflineChatStore store, OfflineChatStore.Scope scope)
            throws Exception {
        return ChatCacheAndroidTest.<OfflineChatStore.Snapshot>result(callback -> store.load(scope, callback));
    }

    private static void await(Consumer<OfflineChatStore.Callback<Void>> action) throws Exception {
        result(action);
    }

    private static <T> T result(Consumer<OfflineChatStore.Callback<T>> action) throws Exception {
        CompletableFuture<T> result = new CompletableFuture<>();
        action.accept(new OfflineChatStore.Callback<T>() {
            @Override public void onSuccess(T value) { result.complete(value); }
            @Override public void onFailure(OfflineChatStore.Failure failure) {
                result.completeExceptionally(new AssertionError(failure.code));
            }
        });
        return result.get(10, TimeUnit.SECONDS);
    }
}
