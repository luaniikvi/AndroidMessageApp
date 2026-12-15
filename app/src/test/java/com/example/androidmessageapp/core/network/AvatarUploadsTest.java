package com.example.androidmessageapp.core.network;

import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import org.json.JSONObject;
import org.junit.*;
import static org.junit.Assert.*;
import static com.example.androidmessageapp.core.network.NetworkAdaptersTest.*;

public class AvatarUploadsTest {
    final AvatarUploads avatars = new AvatarUploads();
    final NetworkAdaptersTest fixture = new NetworkAdaptersTest();
    final ExecutorService worker = Executors.newSingleThreadExecutor();
    final byte[] png = {(byte)137,80,78,71,13,10,26,10,1};
    @Before public void setup() throws Exception { fixture.setup(); }
    @After public void cleanup() { avatars.close(); worker.shutdownNow(); fixture.cleanup(); }
    JSONObject projection(String purpose) throws Exception {
        return new JSONObject().put("id", fixture.user).put("purpose", purpose);
    }
    Api.Task start(HttpApi api, String group, AttachmentUploadClient.Source source, Api.Callback callback) {
        return avatars.start(fixture.store, api.attachmentUploads(), group, source, worker,
                fixture.deliveries::add, callback);
    }
    @Test public void groupAndProfileUseSameMultipartPipeline() throws Exception {
        for (String group : new String[]{null, fixture.user}) {
            String purpose = group == null ? "AVATAR" : "GROUP_AVATAR";
            AttachmentUploadsTest.UploadWire wire = new AttachmentUploadsTest.UploadWire(201, envelope(projection(purpose)));
            AtomicInteger callbacks = new AtomicInteger();
            start(fixture.client(uri -> wire), group, () -> new ByteArrayInputStream(png),
                    (data, error) -> { assertNull(error); assertNotNull(data); callbacks.incrementAndGet(); });
            fixture.deliver();
            assertEquals(1, callbacks.get());
            String body = wire.output.toString("UTF-8");
            assertTrue(body.contains("\r\n\r\n" + purpose + "\r\n"));
            assertEquals(group != null, body.contains("name=\"conversationId\""));
            assertTrue(body.contains("image/png")); assertTrue(wire.disconnected);
        }
    }
    @Test public void refreshRetriesPreparedImage() throws Exception {
        AtomicInteger uploads = new AtomicInteger(), reads = new AtomicInteger();
        HttpApi api = fixture.client(uri -> {
            try {
                if (uri.getPath().endsWith("auth/refresh")) return ok(SessionStoreTest.session(fixture.user, fixture.sid, "new"));
                if (uploads.incrementAndGet() == 1) return new AttachmentUploadsTest.UploadWire(401, new String(expired().bytes, java.nio.charset.StandardCharsets.UTF_8));
                return new AttachmentUploadsTest.UploadWire(201, envelope(projection("GROUP_AVATAR")));
            } catch (Exception e) { throw new IOException(e); }
        });
        start(api, fixture.user, () -> { reads.incrementAndGet(); return new ByteArrayInputStream(png); },
                (data, error) -> { assertNull(error); assertNotNull(data); });
        fixture.deliver(); assertEquals(2, uploads.get()); assertEquals(1, reads.get());
    }
    @Test public void invalidAndOversizedImagesNeverReachNetwork() throws Exception {
        for (byte[] bytes : new byte[][]{new byte[1], new byte[10 * 1024 * 1024 + 1]}) {
            AtomicReference<ApiFailure> failure = new AtomicReference<>();
            start(fixture.client(uri -> { throw new AssertionError("network"); }), null,
                    () -> new ByteArrayInputStream(bytes), (data, error) -> failure.set(error));
            fixture.deliver();
            assertEquals(bytes.length == 1 ? "UNSUPPORTED_FILE_TYPE" : "FILE_TOO_LARGE", failure.get().code);
        }
    }
    @Test public void rejectsMalformedProjection() throws Exception {
        start(fixture.client(uri -> new AttachmentUploadsTest.UploadWire(201, "{\"requestId\":\"t\",\"data\":{\"id\":\"bad\",\"purpose\":\"AVATAR\"}}")),
                null, () -> new ByteArrayInputStream(png), (data, error) -> {
                    assertNull(data); assertEquals("INVALID_RESPONSE", error.code);
                });
        fixture.deliver();
    }
    @Test public void cancellationAndLogoutCloseBlockedSource() throws Exception {
        for (boolean logout : new boolean[]{false, true}) {
            CountDownLatch reading = new CountDownLatch(1), closed = new CountDownLatch(1);
            AtomicInteger callbacks = new AtomicInteger();
            Api.Task task = start(fixture.client(uri -> { throw new AssertionError("network"); }), null,
                    () -> new InputStream() {
                        public int read() throws IOException { reading.countDown(); await(closed); return -1; }
                        public void close() { closed.countDown(); }
                    }, (data, error) -> callbacks.incrementAndGet());
            await(reading);
            if (logout) fixture.store.clear(); else task.cancel();
            await(closed); worker.submit(() -> { }).get(5, TimeUnit.SECONDS);
            fixture.deliveries.forEach(Runnable::run); fixture.deliveries.clear();
            assertEquals(0, callbacks.get());
        }
    }
    @Test public void queuedPreparationCannotUploadUnderReplacementAccount() throws Exception {
        List<Runnable> queued = new ArrayList<>();
        AtomicInteger reads = new AtomicInteger();
        HttpApi api = fixture.client(uri -> { throw new AssertionError("network"); });
        avatars.start(fixture.store, api.attachmentUploads(), null,
                () -> { reads.incrementAndGet(); return new ByteArrayInputStream(png); }, queued::add,
                fixture.deliveries::add, (data, error) -> fail("stale callback"));
        fixture.store.clear(); fixture.store.save(SessionStoreTest.session(UUID.randomUUID().toString(), UUID.randomUUID().toString(), "other"));
        queued.forEach(Runnable::run);
        fixture.deliveries.forEach(Runnable::run);
        assertEquals(0, reads.get());
    }
    @Test public void closeCancelsQueuedPreparation() throws Exception {
        List<Runnable> queued = new ArrayList<>();
        HttpApi api = fixture.client(uri -> { throw new AssertionError("network"); });
        avatars.start(fixture.store, api.attachmentUploads(), null,
                () -> { fail("closed source"); return null; }, queued::add,
                fixture.deliveries::add, (data, error) -> fail("closed callback"));
        avatars.close(); queued.forEach(Runnable::run);
        assertTrue(fixture.deliveries.isEmpty());
    }
    @Test public void preservesServerPermissionFailure() throws Exception {
        AttachmentUploadsTest.UploadWire wire = new AttachmentUploadsTest.UploadWire(403,
                "{\"requestId\":\"denied\",\"error\":{\"code\":\"ROLE_REQUIRED\"}}");
        AtomicInteger callbacks = new AtomicInteger();
        start(fixture.client(uri -> wire), fixture.user, () -> new ByteArrayInputStream(png),
                (data, error) -> { assertNull(data); assertEquals("ROLE_REQUIRED", error.code); callbacks.incrementAndGet(); });
        fixture.deliver(); assertEquals(1, callbacks.get());
    }
}
