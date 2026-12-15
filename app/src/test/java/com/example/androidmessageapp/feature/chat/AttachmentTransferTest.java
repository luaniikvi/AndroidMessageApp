package com.example.androidmessageapp.feature.chat;

import com.example.androidmessageapp.feature.chat.data.AttachmentTransfer;
import com.example.androidmessageapp.feature.chat.data.AppPrivateTempDestination;
import com.example.androidmessageapp.feature.chat.data.AttachmentApi;
import com.example.androidmessageapp.feature.chat.data.AttachmentCoordinator;
import com.example.androidmessageapp.feature.chat.data.AttachmentModels;
import com.example.androidmessageapp.feature.chat.data.ChatFailure;
import com.example.androidmessageapp.feature.chat.data.SessionScope;
import com.example.androidmessageapp.feature.chat.data.Subscription;
import com.example.androidmessageapp.feature.chat.model.ChatMessage;
import org.junit.Test;
import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import static org.junit.Assert.*;

public class AttachmentTransferTest {
    static class Sink implements AttachmentTransfer.Destination {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        boolean discarded;
        public OutputStream open() { return bytes; }
        public void discard() { discarded = true; bytes.reset(); }
    }
    @Test public void streamsWithProgressAndCloses() {
        Sink sink = new Sink();
        List<AttachmentTransfer.Progress> progress = new ArrayList<>();
        AttachmentTransfer task = new AttachmentTransfer(
                () -> new ByteArrayInputStream(new byte[40000]), sink, 40000, () -> true);
        task.start(Runnable::run, progress::add);
        assertEquals(40000, sink.bytes.size());
        assertEquals(AttachmentTransfer.State.SUCCEEDED, task.snapshot().state);
        assertTrue(progress.size() >= 4);
        assertFalse(sink.discarded);
    }
    @Test public void oversizedActualStreamIsDiscarded() {
        Sink sink = new Sink();
        AttachmentTransfer task = new AttachmentTransfer(
                () -> new ByteArrayInputStream(new byte[3]), sink, 2, () -> true);
        task.start(Runnable::run, p -> { });
        assertEquals(AttachmentTransfer.State.FAILED, task.snapshot().state);
        assertTrue(sink.discarded);
    }
    @Test public void truncatedStreamIsDiscarded() {
        Sink sink = new Sink();
        AttachmentTransfer task = new AttachmentTransfer(
                () -> new ByteArrayInputStream(new byte[1]), sink, 2, () -> true);
        task.start(Runnable::run, p -> { });
        assertEquals(AttachmentTransfer.State.FAILED, task.snapshot().state);
        assertTrue(sink.discarded);
    }
    @Test public void cancellationDuringProgressDiscardsPartial() {
        Sink sink = new Sink();
        AttachmentTransfer task = new AttachmentTransfer(
                () -> new ByteArrayInputStream(new byte[40000]), sink, 40000, () -> true);
        task.start(Runnable::run, p -> { if (p.bytes > 0) task.close(); });
        assertEquals(AttachmentTransfer.State.CANCELLED, task.snapshot().state);
        assertTrue(sink.discarded);
    }
    @Test public void revocationStopsAndDiscards() {
        Sink sink = new Sink();
        AtomicBoolean allowed = new AtomicBoolean(true);
        AttachmentTransfer task = new AttachmentTransfer(
                () -> new ByteArrayInputStream(new byte[40000]), sink, 40000, allowed::get);
        task.start(Runnable::run, p -> allowed.set(false));
        assertEquals(AttachmentTransfer.State.CANCELLED, task.snapshot().state);
        assertTrue(sink.discarded);
    }
    @Test public void retryOpensFreshStreams() {
        Sink first = new Sink();
        AttachmentTransfer failed = new AttachmentTransfer(() -> { throw new IOException(); },
                first, 1, () -> true);
        failed.start(Runnable::run, p -> { });
        assertEquals(AttachmentTransfer.State.FAILED, failed.snapshot().state);
        Sink second = new Sink();
        AttachmentTransfer retry = new AttachmentTransfer(
                () -> new ByteArrayInputStream(new byte[1]), second, 1, () -> true);
        retry.start(Runnable::run, p -> { });
        assertEquals(AttachmentTransfer.State.SUCCEEDED, retry.snapshot().state);
    }

    @Test public void listenerFailureDoesNotChangeTransferResult() {
        Sink sink = new Sink();
        AttachmentTransfer task = new AttachmentTransfer(
                () -> new ByteArrayInputStream(new byte[4]), sink, 4, () -> true);
        task.start(Runnable::run, p -> { throw new IllegalStateException("UI failure"); });
        assertEquals(AttachmentTransfer.State.SUCCEEDED, task.snapshot().state);
    }

    @Test public void failureRetainsSafeErrorSnapshot() {
        Sink sink = new Sink();
        AttachmentTransfer task = new AttachmentTransfer(
                () -> { throw new IOException("private provider detail"); }, sink, 1, () -> true);
        task.start(Runnable::run, p -> { });
        assertEquals(AttachmentTransfer.State.FAILED, task.snapshot().state);
        assertEquals("STREAM_FAILED", task.snapshot().error);
        assertTrue(sink.discarded);
    }

    @Test public void privateDestinationCommitsOnlyAfterCompleteStream() throws Exception {
        Path root = Files.createTempDirectory("chat-private");
        AppPrivateTempDestination destination = new AppPrivateTempDestination(root.toFile());
        AttachmentTransfer task = new AttachmentTransfer(
                () -> new ByteArrayInputStream(new byte[] {1, 2, 3}), destination, 3, () -> true);
        task.start(Runnable::run, p -> { });
        assertNull(destination.committedFile());
        Path committed = destination.commit().toPath();
        assertTrue(committed.startsWith(root.toRealPath()));
        assertArrayEquals(new byte[] {1, 2, 3}, Files.readAllBytes(committed));
        destination.discard();
        assertTrue(Files.exists(committed));
    }

    @Test public void privateDestinationCanBeReusedAfterDiscard() throws Exception {
        Path root = Files.createTempDirectory("chat-private-retry");
        AppPrivateTempDestination destination = new AppPrivateTempDestination(root.toFile());
        try (OutputStream output = destination.open()) {
            output.write(1);
        }
        destination.discard();
        try (OutputStream output = destination.open()) {
            output.write(2);
        }
        assertNull(destination.committedFile());
        destination.discard();
    }

    @Test public void coordinatorRetriesSameImmutableUploadRequest() {
        FakeAttachmentApi api = new FakeAttachmentApi();
        api.failFirst = true;
        SessionScope session = new SessionScope(
                "00000000-0000-0000-0000-000000000001", 1);
        AttachmentCoordinator coordinator = new AttachmentCoordinator(api, session, Runnable::run,
                () -> true);
        AttachmentModels.UploadRequest request = new AttachmentModels.UploadRequest(
                ChatMessage.Purpose.CHAT, "00000000-0000-0000-0000-000000000002", "a.txt",
                "text/plain", 3);
        List<AttachmentModels.Metadata> results = new ArrayList<>();
        AttachmentCoordinator.Operation<AttachmentModels.Metadata> operation = coordinator.upload(
                request, () -> new ByteArrayInputStream(new byte[] {1, 2, 3}), p -> { },
                new AttachmentCoordinator.Result<AttachmentModels.Metadata>() {
                    @Override public void onSuccess(AttachmentModels.Metadata value) { results.add(value); }
                    @Override public void onFailure(ChatFailure failure) { }
                });
        operation.start();
        assertEquals(AttachmentCoordinator.State.FAILED, operation.snapshot().state);
        assertTrue(operation.retry());
        assertEquals(AttachmentCoordinator.State.SUCCEEDED, operation.snapshot().state);
        assertEquals(1, results.size());
        assertEquals(2, api.requests.size());
        assertEquals(api.requests.get(0).fileName, api.requests.get(1).fileName);
    }

    @Test public void coordinatorDoesNotRetryAuthorizationOrValidationFailures() {
        FakeAttachmentApi api = new FakeAttachmentApi();
        api.failFirst = true;
        api.firstFailureCode = "ACCESS_DENIED";
        SessionScope session = new SessionScope(
                "00000000-0000-0000-0000-000000000001", 1);
        AttachmentCoordinator coordinator = new AttachmentCoordinator(api, session, Runnable::run,
                () -> true);
        AttachmentModels.UploadRequest request = new AttachmentModels.UploadRequest(
                ChatMessage.Purpose.CHAT, "00000000-0000-0000-0000-000000000002", "a.txt",
                "text/plain", 3);
        AttachmentCoordinator.Operation<AttachmentModels.Metadata> operation = coordinator.upload(
                request, () -> new ByteArrayInputStream(new byte[] {1, 2, 3}), p -> { },
                new AttachmentCoordinator.Result<AttachmentModels.Metadata>() {
                    @Override public void onSuccess(AttachmentModels.Metadata value) { }
                    @Override public void onFailure(ChatFailure failure) { }
                });
        operation.start();
        assertEquals(AttachmentCoordinator.State.FAILED, operation.snapshot().state);
        assertFalse(operation.retry());
        assertEquals(1, api.requests.size());
    }

    @Test public void coordinatorRejectsWrongDownloadMetadata() throws Exception {
        FakeAttachmentApi api = new FakeAttachmentApi();
        SessionScope session = new SessionScope(
                "00000000-0000-0000-0000-000000000001", 1);
        Path root = Files.createTempDirectory("chat-download");
        AppPrivateTempDestination destination = new AppPrivateTempDestination(root.toFile());
        AttachmentCoordinator coordinator = new AttachmentCoordinator(api, session, Runnable::run,
                () -> true);
        String id = "00000000-0000-0000-0000-000000000003";
        AttachmentCoordinator.Operation<AttachmentModels.DownloadResult> operation = coordinator.download(
                id, destination, p -> { }, new AttachmentCoordinator.Result<AttachmentModels.DownloadResult>() {
                    @Override public void onSuccess(AttachmentModels.DownloadResult value) { }
                    @Override public void onFailure(ChatFailure failure) { }
                });
        api.wrongDownloadId = true;
        operation.start();
        assertEquals(AttachmentCoordinator.State.FAILED, operation.snapshot().state);
        assertNull(destination.committedFile());
    }

    @Test public void coordinatorIgnoresOldCallbacksAndHandleAfterRetry() {
        List<com.example.androidmessageapp.feature.chat.data.ChatApi.Callback<AttachmentModels.Metadata>> callbacks = new ArrayList<>();
        List<AttachmentApi.ProgressCallback> updates = new ArrayList<>();
        List<Integer> closed = new ArrayList<>();
        List<String> events = new ArrayList<>();
        AtomicBoolean allowed = new AtomicBoolean(true);
        AttachmentApi api = new AttachmentApi() {
            @Override public Subscription upload(SessionScope session, AttachmentModels.UploadRequest request,
                    AttachmentTransfer.Source source, ProgressCallback progress,
                    com.example.androidmessageapp.feature.chat.data.ChatApi.Callback<AttachmentModels.Metadata> callback) {
                int index = callbacks.size();
                callbacks.add(callback);
                updates.add(progress);
                if (index == 0) callback.onFailure(new ChatFailure("NETWORK_ERROR"));
                return () -> closed.add(index);
            }
            @Override public Subscription download(SessionScope session, String id,
                    AttachmentTransfer.Destination destination, ProgressCallback progress,
                    com.example.androidmessageapp.feature.chat.data.ChatApi.Callback<AttachmentModels.DownloadResult> callback) {
                throw new AssertionError("Unexpected download");
            }
        };
        AttachmentCoordinator coordinator = new AttachmentCoordinator(api,
                new SessionScope("00000000-0000-0000-0000-000000000001", 1),
                Runnable::run, allowed::get);
        AttachmentModels.UploadRequest request = new AttachmentModels.UploadRequest(
                ChatMessage.Purpose.CHAT, "00000000-0000-0000-0000-000000000002",
                "a.txt", "text/plain", 3);
        List<AttachmentCoordinator.Operation<AttachmentModels.Metadata>> operations = new ArrayList<>();
        AttachmentCoordinator.Operation<AttachmentModels.Metadata> operation = coordinator.upload(request,
                () -> new ByteArrayInputStream(new byte[3]), p -> events.add("progress"),
                new AttachmentCoordinator.Result<AttachmentModels.Metadata>() {
                    @Override public void onSuccess(AttachmentModels.Metadata value) { events.add("success"); }
                    @Override public void onFailure(ChatFailure failure) {
                        events.add("failure");
                        assertTrue(operations.get(0).retry());
                    }
                });
        operations.add(operation);
        operation.start();
        assertEquals(2, callbacks.size());
        assertEquals(java.util.Collections.singletonList(0), closed);
        AttachmentModels.Metadata metadata = new AttachmentModels.Metadata(
                "00000000-0000-0000-0000-000000000004", request.purpose,
                request.fileName, request.mimeType, 3, java.time.Instant.now());
        updates.get(0).onProgress(new AttachmentTransfer.Progress(AttachmentTransfer.State.RUNNING, 2, 3, null));
        callbacks.get(0).onSuccess(metadata);
        callbacks.get(0).onFailure(new ChatFailure("ACCESS_DENIED"));
        assertEquals(AttachmentCoordinator.State.RUNNING, operation.snapshot().state);
        assertEquals(java.util.Collections.singletonList("failure"), events);
        updates.get(1).onProgress(new AttachmentTransfer.Progress(AttachmentTransfer.State.RUNNING, 1, 3, null));
        assertEquals(1, operation.snapshot().bytes);
        allowed.set(false);
        updates.get(1).onProgress(new AttachmentTransfer.Progress(AttachmentTransfer.State.RUNNING, 3, 3, null));
        assertEquals(1, operation.snapshot().bytes);
        operation.close();
        callbacks.get(1).onSuccess(metadata);
        assertEquals(AttachmentCoordinator.State.CANCELLED, operation.snapshot().state);
        assertEquals(java.util.Arrays.asList(0, 1), closed);
        assertEquals(java.util.Arrays.asList("failure", "progress"), events);
    }

    private static final class FakeAttachmentApi implements AttachmentApi {
        final List<AttachmentModels.UploadRequest> requests = new ArrayList<>();
        boolean failFirst;
        String firstFailureCode = "NETWORK_ERROR";
        boolean wrongDownloadId;
        int uploadCount;

        @Override public Subscription upload(SessionScope session, AttachmentModels.UploadRequest request,
                AttachmentTransfer.Source source, ProgressCallback progress,
                com.example.androidmessageapp.feature.chat.data.ChatApi.Callback<AttachmentModels.Metadata> callback) {
            requests.add(request);
            uploadCount++;
            if (failFirst && uploadCount == 1) {
                callback.onFailure(new ChatFailure(firstFailureCode));
            } else {
                progress.onProgress(new AttachmentTransfer.Progress(AttachmentTransfer.State.RUNNING, 3, 3, null));
                callback.onSuccess(new AttachmentModels.Metadata("00000000-0000-0000-0000-000000000004",
                        request.purpose, request.fileName, request.mimeType, request.sizeBytes,
                        java.time.Instant.parse("2026-12-10T00:00:00Z")));
            }
            return Subscription.NONE;
        }

        @Override public Subscription download(SessionScope session, String attachmentId,
                AttachmentTransfer.Destination destination, ProgressCallback progress,
                com.example.androidmessageapp.feature.chat.data.ChatApi.Callback<AttachmentModels.DownloadResult> callback) {
            try (OutputStream output = destination.open()) {
                output.write(new byte[] {1, 2, 3});
            } catch (IOException exception) {
                callback.onFailure(new ChatFailure("STREAM_FAILED"));
                return Subscription.NONE;
            }
            progress.onProgress(new AttachmentTransfer.Progress(AttachmentTransfer.State.RUNNING, 3, 3, null));
            String id = wrongDownloadId ? "00000000-0000-0000-0000-000000000005" : attachmentId;
            AttachmentModels.Metadata metadata = new AttachmentModels.Metadata(id, ChatMessage.Purpose.CHAT,
                    "a.txt", "text/plain", 3, java.time.Instant.parse("2026-12-10T00:00:00Z"));
            callback.onSuccess(new AttachmentModels.DownloadResult(metadata));
            return Subscription.NONE;
        }
    }
}
