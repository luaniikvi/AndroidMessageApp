package com.example.androidmessageapp.feature.chat.data;

import static org.junit.Assert.*;
import com.example.androidmessageapp.feature.chat.model.ChatMessage;
import com.example.androidmessageapp.core.network.*;
import java.io.*;
import java.time.Instant;
import java.util.*;
import org.json.*;
import org.junit.Test;

public class HttpAttachmentApiTest {
    static final String ID = "00000000-0000-4000-8000-000000000022";
    static final String ROOM = "00000000-0000-4000-8000-000000000002";
    static final SessionScope SCOPE = new SessionScope(ROOM, 1);
    static class Result<T> implements ChatApi.Callback<T> {
        T value; String error; Instant retryAt; int calls;
        public void onSuccess(T value) { this.value = value; calls++; }
        public void onFailure(ChatFailure failure) { error = failure.code; retryAt = failure.retryAt; calls++; }
    }
    static class Destination implements AttachmentTransfer.Destination {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(); int discarded, opened;
        public OutputStream open() throws IOException { opened++; return bytes; }
        public void discard() { discarded++; bytes.reset(); }
    }
    static class Harness {
        Api.Callback completion; int cancelled, requests; boolean active = true;
        AttachmentUploadClient.Request upload;
        AttachmentDownloadClient.Request download;
        AttachmentUploadClient.Source source;
        List<Runnable> jobs = new ArrayList<>();
        AttachmentModels.Metadata metadata = metadata();
        final HttpAttachmentApi api = new HttpAttachmentApi((r, s, p, c) -> {
            requests++; upload = r; source = s; completion = c; p.accept(r.sizeBytes); return () -> cancelled++;
        }, (r, p, c) -> {
            requests++; download = r; completion = c; p.accept(r.sizeBytes); return () -> cancelled++;
        }, SCOPE, () -> active, jobs::add, id -> metadata);
        void run() { while (!jobs.isEmpty()) jobs.remove(0).run(); }
    }
    static AttachmentModels.Metadata metadata() {
        return new AttachmentModels.Metadata(ID, ChatMessage.Purpose.CHAT, "hello.txt", "text/plain", 5,
                Instant.parse("2026-12-08T08:00:00Z"));
    }
    static JSONObject json() throws Exception {
        return new JSONObject("{\"id\":\"" + ID + "\",\"purpose\":\"CHAT\",\"fileName\":\"hello.txt\","
                + "\"mimeType\":\"text/plain\",\"sizeBytes\":5,\"createdAt\":\"2026-12-08T08:00:00Z\"}");
    }
    static AttachmentModels.UploadRequest request() {
        return new AttachmentModels.UploadRequest(ChatMessage.Purpose.CHAT, ROOM, "hello.txt", "text/plain", 5);
    }
    static Subscription upload(Harness h, Result<AttachmentModels.Metadata> result) {
        return h.api.upload(SCOPE, request(), () -> new ByteArrayInputStream(new byte[5]), p -> {}, result);
    }
    @Test public void repositoryResolverDownloadsThenRejectsRecalledMetadata() {
        HttpChatApi messages = new HttpChatApi((request, policy, callback) ->
                com.example.androidmessageapp.core.contracts.Subscription.NONE, java.time.Clock.systemUTC());
        ChatRepository repository = new ChatRepository(messages, Runnable::run, Runnable::run,
                java.time.Clock.systemUTC());
        SessionScope scope = repository.activateSession(ROOM);
        messages.bindSession(scope);
        ChatRepository.Conversation conversation = repository.conversation(scope, ROOM);
        String messageId = "00000000-0000-4000-8000-000000000023";
        String clientId = "00000000-0000-4000-8000-000000000024";
        AttachmentModels.Metadata metadata = metadata();
        conversation.acceptRemote(new ChatMessage(messageId, clientId, ROOM, ROOM, 1,
                ChatMessage.Type.FILE, null, Collections.singletonList(new ChatMessage.Attachment(ID,
                        metadata.purpose, metadata.fileName, metadata.mimeType, metadata.sizeBytes, metadata.createdAt)),
                null, null, false, false, Collections.emptyList(), false,
                new ChatMessage.ReceiptCounts(1, 0, 0), metadata.createdAt, 1));
        int[] starts = {0};
        HttpAttachmentApi attachments = new HttpAttachmentApi((r, s, p, c) -> { throw new AssertionError(); },
                (r, p, c) -> {
                    starts[0]++;
                    assertEquals(ID, r.attachmentId); assertEquals(5, r.sizeBytes);
                    assertEquals("text/plain", r.mimeType);
                    c.complete(new byte[5], null); return () -> {};
                }, scope, () -> repository.isActive(scope), Runnable::run,
                id -> repository.attachmentMetadata(scope, id));
        Destination destination = new Destination(); Result<AttachmentModels.DownloadResult> result = new Result<>();
        attachments.download(scope, ID, destination, p -> {}, result);
        assertEquals(1, starts[0]); assertEquals(5, destination.bytes.size()); assertNotNull(result.value);
        conversation.acceptRemote(new ChatMessage(messageId, clientId, ROOM, ROOM, 1,
                ChatMessage.Type.FILE, null, Collections.emptyList(), null, null, false, true,
                Collections.emptyList(), false, new ChatMessage.ReceiptCounts(1, 0, 0), metadata.createdAt, 2));
        Destination rejected = new Destination(); Result<AttachmentModels.DownloadResult> recalled = new Result<>();
        attachments.download(scope, ID, rejected, p -> {}, recalled);
        assertEquals(1, starts[0]); assertEquals("INVALID_RESPONSE", recalled.error);
        assertEquals(0, rejected.opened); assertEquals(1, rejected.discarded);
        attachments.close(); messages.close(); repository.close();
    }
    @Test public void uploadBindsFieldsAndReopensSources() throws Exception {
        Harness h = new Harness(); Result<AttachmentModels.Metadata> r = new Result<>(); upload(h, r);
        assertEquals(ROOM, h.upload.conversationId); assertEquals("CHAT", h.upload.purpose);
        assertEquals("hello.txt", h.upload.fileName); assertEquals("text/plain", h.upload.mimeType);
        assertEquals(5, h.upload.sizeBytes); assertNotSame(h.source.open(), h.source.open());
        h.completion.complete(json(), null); h.completion.complete(json(), null);
        assertEquals(ID, r.value.id); assertEquals(1, r.calls);
    }
    @Test public void validatesStrictMetadataAndCorrelation() throws Exception {
        for (String key : new String[]{"purpose", "mimeType", "fileName", "sizeBytes", "createdAt", "id"}) {
            Harness h = new Harness(); Result<AttachmentModels.Metadata> r = new Result<>(); upload(h, r);
            h.completion.complete(json().put(key, "wrong"), null);
            assertEquals(key, "INVALID_RESPONSE", r.error); assertNull(r.value);
        }
        Harness h = new Harness(); Result<AttachmentModels.Metadata> r = new Result<>(); upload(h, r);
        h.completion.complete(json().put("sizeBytes", 5.5), null); assertEquals("INVALID_RESPONSE", r.error);
    }
    @Test public void acceptsPublishedUploadFixture() throws Exception {
        try (InputStream in = getClass().getResourceAsStream("/responses.json")) {
            assertNotNull(in);
            JSONArray fixtures = new JSONArray(new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
            int checked = 0;
            for (int i = 0; i < fixtures.length(); i++) {
                JSONObject f = fixtures.getJSONObject(i);
                if (!"/attachments".equals(f.getString("route")) || f.getInt("status") != 201) continue;
                Harness h = new Harness(); Result<AttachmentModels.Metadata> r = new Result<>(); upload(h, r);
                h.completion.complete(f.getJSONObject("body").getJSONObject("data"), null);
                assertNotNull(r.value); checked++;
            }
            assertEquals(1, checked);
        }
    }
    @Test public void copiesCompleteDownloadBeforeSuccess() {
        Harness h = new Harness(); Destination d = new Destination(); Result<AttachmentModels.DownloadResult> r = new Result<>();
        h.api.download(SCOPE, ID, d, p -> {}, r);
        assertEquals(ID, h.download.attachmentId); assertEquals(5, h.download.sizeBytes);
        assertEquals("text/plain", h.download.mimeType);
        byte[] bytes = new byte[]{1,2,3,4,5}; h.completion.complete(bytes, null);
        assertNull(r.value); assertEquals(0, d.opened); h.run();
        assertArrayEquals(bytes, d.bytes.toByteArray()); assertEquals(ID, r.value.metadata.id);
        assertEquals(0, d.discarded); assertEquals(1, r.calls);
    }
    @Test public void absentOrForeignMetadataNeverDownloads() {
        for (AttachmentModels.Metadata m : new AttachmentModels.Metadata[]{null,
                new AttachmentModels.Metadata(ROOM, ChatMessage.Purpose.CHAT, "hello.txt", "text/plain", 5, Instant.now())}) {
            Harness h = new Harness(); h.metadata = m; Destination d = new Destination(); Result<AttachmentModels.DownloadResult> r = new Result<>();
            h.api.download(SCOPE, ID, d, p -> {}, r);
            assertEquals(0, h.requests); assertEquals("INVALID_RESPONSE", r.error); assertEquals(1, d.discarded);
        }
    }
    @Test public void invalidBodyCannotOpenDestination() {
        for (Object body : new Object[]{new byte[4], "body", new byte[6]}) {
            Harness h = new Harness(); Destination d = new Destination(); Result<AttachmentModels.DownloadResult> r = new Result<>();
            h.api.download(SCOPE, ID, d, p -> {}, r); h.completion.complete(body, null); h.run();
            assertEquals("INVALID_RESPONSE", r.error); assertEquals(0, d.opened); assertEquals(1, d.discarded);
        }
    }
    @Test public void cancellationAndLogoutFenceCallbacks() throws Exception {
        for (int mode = 0; mode < 3; mode++) {
            Harness h = new Harness(); Result<AttachmentModels.Metadata> r = new Result<>(); Subscription s = upload(h, r);
            if (mode == 0) s.close(); else if (mode == 1) h.api.close(); else h.active = false;
            h.completion.complete(json(), null); assertEquals(0, r.calls);
            h.api.close(); assertEquals(1, h.cancelled);
        }
    }
    @Test public void cancelQueuedCopyDiscardsWithoutOpening() {
        Harness h = new Harness(); Destination d = new Destination(); Result<AttachmentModels.DownloadResult> r = new Result<>();
        Subscription s = h.api.download(SCOPE, ID, d, p -> {}, r);
        h.completion.complete(new byte[5], null); s.close(); h.run();
        assertEquals(0, r.calls); assertEquals(0, d.opened); assertEquals(1, d.discarded);
    }
    @Test public void foreignScopeCannotStart() {
        Harness h = new Harness(); Result<AttachmentModels.Metadata> r = new Result<>();
        h.api.upload(new SessionScope(ROOM, 1), request(), () -> null, p -> {}, r);
        assertEquals("SESSION_REVOKED", r.error); assertEquals(0, h.requests);
        h.active = false; upload(h, new Result<>()); assertEquals(0, h.requests);
    }
    @Test public void errorsPreserveCodesAndDiscardOutput() {
        for (String code : new String[]{"ACCESS_DENIED", "SESSION_REVOKED", "OFFLINE"}) {
            Harness h = new Harness(); Destination d = new Destination(); Result<AttachmentModels.DownloadResult> r = new Result<>();
            h.api.download(SCOPE, ID, d, p -> {}, r); h.completion.complete(null, new ApiFailure(code));
            assertEquals("OFFLINE".equals(code) ? "NETWORK_ERROR" : code, r.error);
            assertEquals(1, d.discarded); assertEquals(0, d.opened);
        }
    }
    @Test public void destinationFailureNeverSucceeds() {
        Harness h = new Harness(); Result<AttachmentModels.DownloadResult> r = new Result<>();
        Destination d = new Destination() { @Override public OutputStream open() throws IOException { throw new IOException(); } };
        h.api.download(SCOPE, ID, d, p -> {}, r); h.completion.complete(new byte[5], null); h.run();
        assertEquals("STREAM_FAILED", r.error); assertNull(r.value); assertEquals(1, d.discarded);
    }
    @Test public void synchronousCompletionCancelsReturnedHandle() throws Exception {
        int[] cancelled = {0}; JSONObject data = json(); Result<AttachmentModels.Metadata> r = new Result<>();
        HttpAttachmentApi api = new HttpAttachmentApi((request, source, progress, callback) -> {
            callback.complete(data, null); return () -> cancelled[0]++;
        }, (request, progress, callback) -> { throw new AssertionError(); },
                SCOPE, () -> true, Runnable::run, id -> metadata());
        api.upload(SCOPE, request(), () -> null, p -> {}, r);
        assertNotNull(r.value); assertEquals(1, r.calls); assertEquals(1, cancelled[0]); api.close();
    }
    @Test public void logoutBeforeCopyRunsDiscardsPrivateBytes() {
        Harness h = new Harness(); Destination d = new Destination(); Result<AttachmentModels.DownloadResult> r = new Result<>();
        h.api.download(SCOPE, ID, d, p -> {}, r); h.completion.complete(new byte[5], null);
        h.active = false; h.run(); h.api.close();
        assertEquals(0, d.opened); assertEquals(1, d.discarded); assertEquals(0, r.calls);
    }
    @Test public void rateLimitPreservesRetryTime() {
        Harness h = new Harness(); Result<AttachmentModels.Metadata> r = new Result<>(); upload(h, r);
        Instant before = Instant.now();
        h.completion.complete(null, new ApiFailure("RATE_LIMITED", 429, null, "60"));
        assertEquals("RATE_LIMITED", r.error); assertFalse(r.retryAt.isBefore(before.plusSeconds(60)));
    }
    @Test public void rejectedCopyExecutorFailsWithoutOutput() {
        Api.Callback[] completion = {null}; Destination d = new Destination(); Result<AttachmentModels.DownloadResult> r = new Result<>();
        HttpAttachmentApi api = new HttpAttachmentApi((request, source, progress, callback) -> { throw new AssertionError(); },
                (request, progress, callback) -> { completion[0] = callback; return () -> {}; },
                SCOPE, () -> true, command -> { throw new java.util.concurrent.RejectedExecutionException(); }, id -> metadata());
        api.download(SCOPE, ID, d, p -> {}, r); completion[0].complete(new byte[5], null);
        assertEquals("TRANSPORT_FAILURE", r.error); assertNull(r.value); assertEquals(0, d.opened);
        assertEquals(1, d.discarded); api.close();
    }
}
