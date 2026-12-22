package com.example.androidmessageapp.social;

import org.json.JSONObject;
import org.json.JSONArray;
import com.example.androidmessageapp.data.social.model.Page;
import com.example.androidmessageapp.feature.chat.model.ChatMessage;
import org.junit.Test;
import com.example.androidmessageapp.feature.conversations.data.ConversationRepository;
import com.example.androidmessageapp.data.social.*;
import com.example.androidmessageapp.data.social.model.Conversation;
import com.example.androidmessageapp.core.contracts.*;
import java.util.Collections;
import static org.junit.Assert.*;
import com.example.androidmessageapp.social.ApiConsumerContractTest.Capture;
import com.example.androidmessageapp.social.ApiConsumerContractTest.Queue;
import com.example.androidmessageapp.social.ApiConsumerContractTest.Wire;

public class SocialFreshReadContractTest {
    @Test public void previewOnlyGetsHistoryAndDiscardsRecalledContent() {
        Wire wire = new Wire();
        try (SocialApi api = new SocialApi(wire, Runnable::run, Runnable::run)) {
            String id = Fixtures.id(100);
            Capture<Page<ChatMessage>> result = new Capture<>();
            new ConversationRepository(api).preview(id, result);
            JSONObject message = Json.object("conversationId", id, "senderId", Fixtures.id(2),
                    "id", Fixtures.id(6), "clientMessageId", Fixtures.id(7), "seq", 1, "revision", 1,
                    "pollId", JSONObject.NULL, "replyTo", JSONObject.NULL, "pinned", false, "forwarded", false,
                    "reactions", new JSONArray(), "receiptCounts", Json.object("recipientCount", 1, "deliveredCount", 0, "readCount", 0),
                    "createdAt", "2026-12-12T12:00:00Z", "type", "TEXT", "text", "private",
                    "recalled", true, "attachments", new JSONArray().put(Json.object("fileName", "private")));
            wire.success(0, Json.object("items", new JSONArray().put(message), "nextCursor", null));
            assertNull(result.error);
            assertNull(result.value.items.get(0).text);
            assertTrue(result.value.items.get(0).attachments.isEmpty());
            assertEquals(1, wire.requests.size());
            assertEquals("GET", wire.requests.get(0).method);
            assertEquals("/api/v1/conversations/" + id + "/messages?limit=12", wire.requests.get(0).path);
            assertNull(wire.requests.get(0).jsonBody);
        }
    }

    @Test public void previewKeepsImagesVoiceAndCaptionWithoutSendingReceipts() throws Exception {
        Wire wire = new Wire();
        try (SocialApi api = new SocialApi(wire, Runnable::run, Runnable::run)) {
            String id = Fixtures.id(100), created = "2026-12-12T12:00:00Z";
            Capture<Page<ChatMessage>> result = new Capture<>();
            new ConversationRepository(api).preview(id, result);
            JSONArray files = new JSONArray();
            files.put(Json.object("id", Fixtures.id(3), "purpose", "CHAT", "fileName", "photo.jpg",
                    "mimeType", "image/jpeg", "sizeBytes", 300, "createdAt", created));
            files.put(Json.object("id", Fixtures.id(4), "purpose", "CHAT", "fileName", "voice.aac",
                    "mimeType", "audio/aac", "sizeBytes", 80, "createdAt", created));
            JSONObject message = Json.object("conversationId", id, "senderId", Fixtures.id(2),
                    "id", Fixtures.id(6), "clientMessageId", Fixtures.id(7), "seq", 1, "revision", 1,
                    "pollId", JSONObject.NULL, "replyTo", JSONObject.NULL, "pinned", false, "forwarded", false,
                    "reactions", new JSONArray(), "receiptCounts", Json.object("recipientCount", 1, "deliveredCount", 0, "readCount", 0),
                    "createdAt", created, "type", "FILE", "text", "caption", "recalled", false, "attachments", files);
            wire.success(0, Json.object("items", new JSONArray().put(message), "nextCursor", null));
            assertNull(result.error);
            ChatMessage row = result.value.items.get(0);
            assertEquals("caption", row.text);
            assertEquals(2, row.attachments.size());
            assertEquals("image/jpeg", row.attachments.get(0).mimeType);
            assertEquals("audio/aac", row.attachments.get(1).mimeType);
            assertEquals(1, wire.requests.size());
            assertEquals("GET", wire.requests.get(0).method);
        }
    }

    @Test public void closingPreviewSuppressesPendingHistory() {
        Wire wire = new Wire();
        Queue delivery = new Queue();
        try (SocialApi api = new SocialApi(wire, Runnable::run, delivery)) {
            Capture<Page<ChatMessage>> result = new Capture<>();
            Subscription request = new ConversationRepository(api).preview(Fixtures.id(100), result);
            wire.success(0, Json.object("items", new JSONArray(), "nextCursor", null));
            request.close();
            delivery.drain();
            assertEquals(0, result.successes);
            assertNull(result.error);
        }
    }

    @Test public void freshAccessChecksCannotJoinOrReplaceAnOlderSharedRead() throws Exception {
        Wire wire = new Wire();
        try (SocialApi api = new SocialApi(wire, Runnable::run, Runnable::run)) {
            ConversationRepository repository = new ConversationRepository(api); String id = Fixtures.id(100);
            Capture<Conversation> old = new Capture<>(), fresh = new Capture<>(), otherFresh = new Capture<>(), shared = new Capture<>();
            repository.get(id, old); repository.getFresh(id, fresh); repository.getFresh(id, otherFresh); repository.get(id, shared);
            assertEquals(3, wire.requests.size());
            for (HttpTransport.Request request : wire.requests) { assertEquals("GET", request.method); assertEquals("/api/v1/conversations/" + id, request.path); assertNull(request.jsonBody); }
            JSONObject row = Fixtures.load().getJSONArray("conversations").getJSONObject(0);
            wire.success(0, row); assertEquals(1, old.successes); assertEquals(1, shared.successes);
            assertEquals(0, fresh.successes); assertEquals(0, otherFresh.successes);
            wire.fail(1, "ACCESS_DENIED", 403); assertEquals("ACCESS_DENIED", fresh.error.code); assertEquals(0, fresh.successes);
            wire.success(2, row); assertEquals(1, otherFresh.successes); assertNull(otherFresh.error);
        }
    }

    @Test public void cancellingFreshReadLeavesSharedFlightAndSessionCloseCancelsBoth() throws Exception {
        Wire wire = new Wire(); SocialApi api = new SocialApi(wire, Runnable::run, Runnable::run);
        ConversationRepository repository = new ConversationRepository(api); String id = Fixtures.id(100);
        Capture<Conversation> ordinary = new Capture<>(), cancelled = new Capture<>(), active = new Capture<>(), shared = new Capture<>();
        repository.get(id, ordinary); Subscription check = repository.getFresh(id, cancelled); repository.getFresh(id, active);
        check.close(); assertEquals(1, wire.cancelled);
        repository.get(id, shared); assertEquals(3, wire.requests.size());
        api.close(); assertEquals(3, wire.cancelled);
        JSONObject row = Fixtures.load().getJSONArray("conversations").getJSONObject(0);
        for (int i = 0; i < 3; i++) wire.success(i, row);
        assertEquals(0, ordinary.successes); assertEquals(0, cancelled.successes); assertEquals(0, active.successes); assertEquals(0, shared.successes);
    }

    @Test public void freshReadSuppressesAlreadyDecodedDeliveryAfterCancellationOrClose() throws Exception {
        Wire wire = new Wire(); Queue delivery = new Queue(); SocialApi api = new SocialApi(wire, Runnable::run, delivery);
        ConversationRepository repository = new ConversationRepository(api); String id = Fixtures.id(100);
        JSONObject row = Fixtures.load().getJSONArray("conversations").getJSONObject(0);
        Capture<Conversation> cancelled = new Capture<>(), closed = new Capture<>();
        Subscription check = repository.getFresh(id, cancelled); wire.success(0, row); check.close(); delivery.drain();
        assertEquals(0, cancelled.successes);
        repository.getFresh(id, closed); wire.success(1, row); api.close(); delivery.drain();
        assertEquals(0, closed.successes);
    }

    @Test public void freshReadKeepsIdentityValidationAndRespectsRetryAfter() throws Exception {
        Wire wire = new Wire();
        try (SocialApi api = new SocialApi(wire, Runnable::run, Runnable::run)) {
            ConversationRepository repository = new ConversationRepository(api);
            Capture<Conversation> wrong = new Capture<>(); repository.getFresh(Fixtures.id(999), wrong);
            wire.success(0, Fixtures.load().getJSONArray("conversations").getJSONObject(0)); assertEquals("INVALID_RESPONSE", wrong.error.code);
            Capture<Conversation> limited = new Capture<>(); repository.getFresh(Fixtures.id(100), limited);
            wire.callbacks.get(1).onSuccess(new HttpTransport.Response(429,
                    Json.object("error", Json.object("code", "RATE_LIMITED", "message", "Chờ", "fields", null), "requestId", "fresh-limit").toString(),
                    Collections.singletonMap("Retry-After", "30")));
            Capture<Conversation> blocked = new Capture<>(); repository.getFresh(Fixtures.id(100), blocked);
            assertEquals(2, wire.requests.size()); assertEquals("RATE_LIMITED", blocked.error.code); assertTrue(blocked.error.retryAfterMillis > 0);
        }
    }
}
