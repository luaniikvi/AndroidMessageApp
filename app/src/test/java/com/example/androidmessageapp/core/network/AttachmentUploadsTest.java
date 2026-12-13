package com.example.androidmessageapp.core.network;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import org.json.JSONObject;
import org.junit.Test;
import static org.junit.Assert.*;
import static com.example.androidmessageapp.core.network.NetworkAdaptersTest.*;

/** Real multipart/refresh pipeline with scripted HTTPS at its wire boundary. */
public class AttachmentUploadsTest {
    final NetworkAdaptersTest fixture = new NetworkAdaptersTest();
    final SessionStore store = fixture.store;
    final String user = fixture.user, sid = fixture.sid;
    final BlockingQueue<Runnable> deliveries = fixture.deliveries;
    @org.junit.Before public void setup() throws Exception { fixture.setup(); }
    @org.junit.After public void cleanup() { fixture.cleanup(); }
    HttpApi client(HttpApi.Connections factory) { return fixture.client(factory); }
    void deliver() throws Exception { fixture.deliver(); }

    AttachmentUploadClient.Request request(long size) {
        return new AttachmentUploadClient.Request("CHAT", user, "hello.txt", "text/plain", size);
    }
    static class UploadWire extends Wire {
        final ByteArrayOutputStream output = new ByteArrayOutputStream();
        UploadWire(int status, String body) { super(status, body); }
        @Override public OutputStream getOutputStream() { return output; }
    }
    @Test public void streamsExactMultipartAndPreservesMetadata() throws Exception {
        UploadWire wire = new UploadWire(201, envelope(new JSONObject().put("id", "uploaded")));
        AtomicLong progress = new AtomicLong();
        AtomicReference<Object> result = new AtomicReference<>();
        client(uri -> { assertEquals("/api/v1/attachments", uri.getPath()); return wire; }).attachmentUploads()
                .upload(request(3), () -> new ByteArrayInputStream(new byte[]{65,66,67}), progress::set,
                        (data, error) -> { assertNull(error); result.set(data); });
        deliver();
        assertEquals("uploaded", ((JSONObject) result.get()).getString("id"));
        assertEquals(3, progress.get());
        String multipart = wire.output.toString("UTF-8");
        assertTrue(multipart.contains("name=\"purpose\"\r\n\r\nCHAT\r\n"));
        assertTrue(multipart.contains("name=\"conversationId\"\r\n\r\n" + user));
        assertTrue(multipart.contains("filename=\"hello.txt\"\r\nContent-Type: text/plain\r\n\r\nABC\r\n"));
        assertEquals("Bearer " + store.token(), wire.getRequestProperty("Authorization"));
        assertFalse(wire.getInstanceFollowRedirects()); assertTrue(wire.disconnected);
    }
    @Test public void rejectsTruncatedAndOversizedSources() throws Exception {
        for (int size : new int[]{2, 4}) {
            UploadWire wire = new UploadWire(201, envelope(new JSONObject()));
            client(uri -> wire).attachmentUploads().upload(request(size),
                    () -> new ByteArrayInputStream(new byte[3]), ignored -> { },
                    (data, error) -> { assertNull(data); assertEquals("INVALID_REQUEST", error.code); });
            deliver(); assertTrue(wire.disconnected);
        }
    }
    @Test public void refreshReopensSourceAndKeepsCapturedIdentity() throws Exception {
        AtomicInteger uploads = new AtomicInteger(), opens = new AtomicInteger(), refreshes = new AtomicInteger();
        List<UploadWire> wires = new CopyOnWriteArrayList<>();
        HttpApi api = client(uri -> {
            try {
                if (uri.getPath().endsWith("auth/refresh")) {
                    refreshes.incrementAndGet(); return ok(SessionStoreTest.session(user, sid, "new"));
                }
                int index = uploads.incrementAndGet();
                UploadWire wire = new UploadWire(index == 1 ? 401 : 201,
                        index == 1 ? new String(expired().bytes, StandardCharsets.UTF_8) : envelope(new JSONObject()));
                wires.add(wire); return wire;
            } catch (Exception e) { throw new IOException(e); }
        });
        String old = store.token();
        AttachmentUploadClient bound = api.attachmentUploads();
        bound.upload(request(1), () -> { opens.incrementAndGet(); return new ByteArrayInputStream(new byte[1]); },
                ignored -> { }, (data, error) -> { assertNull(error); assertNotNull(data); });
        deliver(); assertEquals(2, opens.get()); assertEquals(1, refreshes.get());
        assertEquals("Bearer " + old, wires.get(0).getRequestProperty("Authorization"));
        assertEquals("Bearer " + store.token(), wires.get(1).getRequestProperty("Authorization"));
        store.clear(); store.save(SessionStoreTest.session(user, sid, "other"));
        bound.upload(request(0), () -> { fail("stale source"); return null; }, ignored -> { },
                (data, error) -> assertEquals("SESSION_REVOKED", error.code));
        assertEquals(2, uploads.get());
    }
    @Test public void cancellationDisconnectsBlockedBodyAndClosesSource() throws Exception {
        CountDownLatch reading = new CountDownLatch(1), release = new CountDownLatch(1), closedSource = new CountDownLatch(1);
        UploadWire wire = new UploadWire(201, envelope(new JSONObject())) {
            @Override public void disconnect() { super.disconnect(); release.countDown(); }
        };
        AtomicInteger callbacks = new AtomicInteger();
        Api.Task task = client(uri -> wire).attachmentUploads().upload(request(1), () -> new InputStream() {
            public int read() throws IOException { reading.countDown(); await(release); return -1; }
            public void close() { closedSource.countDown(); }
        }, ignored -> { }, (data, error) -> callbacks.incrementAndGet());
        await(reading); task.cancel(); await(release); await(closedSource);
        deliver(); assertEquals(0, callbacks.get()); assertTrue(wire.disconnected);
    }
    @Test public void logoutDisconnectsAndRejectsQueuedSuccess() throws Exception {
        UploadWire wire = new UploadWire(201, envelope(new JSONObject()));
        client(uri -> wire).attachmentUploads().upload(request(0), () -> new ByteArrayInputStream(new byte[0]),
                ignored -> { }, (data, error) -> { assertNull(data); assertEquals("SESSION_REVOKED", error.code); });
        Runnable queued = deliveries.poll(5, TimeUnit.SECONDS); assertNotNull(queued);
        store.clear(); queued.run();
    }
    @Test public void logoutClosesActiveUploadWithoutBlockingSessionStore() throws Exception {
        CountDownLatch reading = new CountDownLatch(1), disconnectSignal = new CountDownLatch(1), closedSource = new CountDownLatch(1);
        UploadWire wire = new UploadWire(201, envelope(new JSONObject())) {
            @Override public void disconnect() { super.disconnect(); disconnectSignal.countDown(); }
        };
        client(uri -> wire).attachmentUploads().upload(request(1), () -> new InputStream() {
            public int read() throws IOException { reading.countDown(); await(disconnectSignal); throw new IOException(); }
            public void close() { closedSource.countDown(); }
        }, ignored -> { }, (data, error) -> { assertNull(data); assertEquals("SESSION_REVOKED", error.code); });
        await(reading); store.clear(); await(disconnectSignal); await(closedSource); deliver();
    }
    @Test public void closeDisconnectsActiveUploadAndSuppressesCompletion() throws Exception {
        CountDownLatch reading = new CountDownLatch(1), disconnectSignal = new CountDownLatch(1);
        UploadWire wire = new UploadWire(201, envelope(new JSONObject())) {
            @Override public void disconnect() { super.disconnect(); disconnectSignal.countDown(); }
        };
        HttpApi api = client(uri -> wire);
        AtomicInteger callbacks = new AtomicInteger();
        api.attachmentUploads().upload(request(1), () -> new InputStream() {
            public int read() throws IOException { reading.countDown(); await(disconnectSignal); throw new IOException(); }
        }, ignored -> { }, (data, error) -> callbacks.incrementAndGet());
        await(reading); api.close(); await(disconnectSignal); deliver(); assertEquals(0, callbacks.get());
    }
    @Test public void rejectsMultipartHeaderInjectionAndOversizeBeforeNetwork() {
        for (String name : List.of("bad\r\nX: injected", "bad\"name", "../file", "bad\\path")) {
            try { new AttachmentUploadClient.Request("CHAT", user, name, "text/plain", 0); fail(name); }
            catch (IllegalArgumentException expected) { }
        }
        try { request(10485761); fail(); } catch (IllegalArgumentException expected) { }
    }
}
