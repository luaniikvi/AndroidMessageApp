package com.example.androidmessageapp.core.network;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import org.junit.*;
import static org.junit.Assert.*;
import static com.example.androidmessageapp.core.network.NetworkAdaptersTest.*;

/** Uses real HttpApi, refresh and scope cleanup; only the HTTPS wire is scripted. */
public class AttachmentDownloadsTest {
    final NetworkAdaptersTest fixture = new NetworkAdaptersTest();
    @Before public void setup() throws Exception { fixture.setup(); }
    @After public void cleanup() { fixture.cleanup(); }
    AttachmentDownloadClient.Request request(long size) {
        return new AttachmentDownloadClient.Request(fixture.user, "text/plain", size);
    }
    static class BinaryWire extends Wire {
        String mime = "text/plain";
        BinaryWire(String body) { super(200, body); }
        @Override public String getContentType() { return mime; }
    }
    @Test public void returnsExactBodyWithAuthenticatedContainedPath() throws Exception {
        BinaryWire wire = new BinaryWire("abc");
        wire.headers.put("Content-Length", List.of("3"));
        AtomicLong progress = new AtomicLong();
        fixture.client(uri -> {
            assertEquals("https", uri.getScheme()); assertEquals("example.test", uri.getHost());
            assertEquals("/api/v1/attachments/" + fixture.user + "/content", uri.getPath()); return wire;
        }).attachmentDownloads().download(request(3), progress::set, (data, error) -> {
            assertNull(error); assertArrayEquals(new byte[]{97,98,99}, (byte[]) data);
        });
        fixture.deliver(); assertEquals(3, progress.get());
        assertEquals("Bearer " + fixture.store.token(), wire.getRequestProperty("Authorization"));
        assertEquals("identity", wire.getRequestProperty("Accept-Encoding"));
        assertEquals("text/plain", wire.getRequestProperty("Accept"));
        assertFalse(wire.getInstanceFollowRedirects()); assertTrue(wire.disconnected);
    }
    @Test public void rejectsTruncationOverflowMimeEncodingAndDeclaredLength() throws Exception {
        for (int index = 0; index < 9; index++) {
            BinaryWire wire = new BinaryWire(index == 0 ? "ab" : index == 1 ? "abcd" : "abc");
            if (index == 2) wire.mime = "text/html";
            if (index == 3) wire.headers.put("Content-Encoding", List.of("gzip"));
            if (index == 4) wire.headers.put("Content-Length", List.of("4"));
            if (index == 5) wire.headers.put("Content-Length", List.of("-1"));
            if (index == 6) wire.headers.put("Content-Length", List.of("999999999999999999999999"));
            if (index == 7) wire.mime = null;
            if (index == 8) wire.headers.put("Content-Length", List.of("garbage"));
            fixture.client(uri -> wire).attachmentDownloads().download(request(3), n -> { }, (data, error) -> {
                assertNull(data); assertEquals("INVALID_RESPONSE", error.code);
            });
            fixture.deliver(); assertTrue(wire.disconnected);
        }
    }
    @Test public void acceptsEmptyAndUnknownLengthAndMimeParameters() throws Exception {
        for (String body : List.of("", "abc")) {
            BinaryWire wire = new BinaryWire(body); wire.mime = "Text/Plain; charset=utf-8";
            fixture.client(uri -> wire).attachmentDownloads().download(request(body.length()), n -> { }, (data, error) -> {
                assertNull(error); assertArrayEquals(body.getBytes(StandardCharsets.UTF_8), (byte[]) data);
            }); fixture.deliver();
        }
    }
    @Test public void interruptedBodyClosesStreamWithoutReturningPartialBytes() throws Exception {
        AtomicBoolean closed = new AtomicBoolean();
        BinaryWire wire = new BinaryWire("") {
            @Override public InputStream getInputStream() {
                return new InputStream() {
                    int reads;
                    public int read() throws IOException {
                        if (++reads > 1) throw new IOException("interrupted body");
                        return 97;
                    }
                    public void close() { closed.set(true); }
                };
            }
        };
        fixture.client(uri -> wire).attachmentDownloads().download(request(3), n -> { }, (data, error) -> {
            assertNull(data); assertEquals("OFFLINE", error.code);
        });
        fixture.deliver(); assertTrue(closed.get()); assertTrue(wire.disconnected);
    }
    @Test public void preservesHttpErrorAndNeverFollowsRedirect() throws Exception {
        for (int status : new int[]{403, 302}) {
            Wire wire = new Wire(status, "{\"requestId\":\"denied\",\"error\":{\"code\":\"ACCESS_DENIED\"}}");
            fixture.client(uri -> wire).attachmentDownloads().download(request(3), n -> fail(), (data, error) -> {
                assertNull(data); assertEquals(status, error.status);
                assertEquals(status == 403 ? "ACCESS_DENIED" : "INVALID_RESPONSE", error.code);
            }); fixture.deliver(); assertTrue(wire.disconnected); assertFalse(wire.getInstanceFollowRedirects());
        }
    }
    @Test public void refreshRetriesOnlyBeforeConsumingBinary() throws Exception {
        AtomicInteger requests = new AtomicInteger(), refreshes = new AtomicInteger();
        BinaryWire body = new BinaryWire("abc");
        HttpApi api = fixture.client(uri -> {
            if (uri.getPath().endsWith("auth/refresh")) {
                refreshes.incrementAndGet();
                try { return ok(SessionStoreTest.session(fixture.user, fixture.sid, "renewed")); }
                catch (Exception e) { throw new IOException(e); }
            }
            return requests.incrementAndGet() == 1 ? expired() : body;
        });
        api.attachmentDownloads().download(request(3), n -> { }, (data, error) -> {
            assertNull(error); assertEquals(3, ((byte[]) data).length);
        }); fixture.deliver();
        assertEquals(2, requests.get()); assertEquals(1, refreshes.get());
        assertEquals("Bearer " + fixture.store.token(), body.getRequestProperty("Authorization"));
    }
    @Test public void rejectsOldBindingAndQueuedSuccessAfterSameUserLogin() throws Exception {
        AtomicInteger requests = new AtomicInteger();
        AttachmentDownloadClient bound = fixture.client(uri -> { requests.incrementAndGet(); return new BinaryWire("abc"); }).attachmentDownloads();
        bound.download(request(3), n -> { }, (data, error) -> {
            assertNull(data); assertEquals("SESSION_REVOKED", error.code);
        });
        Runnable delivery = fixture.deliveries.poll(5, TimeUnit.SECONDS); assertNotNull(delivery);
        fixture.store.clear(); fixture.store.save(SessionStoreTest.session(fixture.user, fixture.sid, "new-login"));
        delivery.run();
        bound.download(request(3), n -> fail(), (data, error) -> {
            assertNull(data); assertEquals("SESSION_REVOKED", error.code);
        }); assertEquals(1, requests.get());
    }
    @Test public void cancelLogoutAndCloseDisconnectBlockedRead() throws Exception {
        for (int mode = 0; mode < 3; mode++) {
            CountDownLatch reading = new CountDownLatch(1), disconnectSignal = new CountDownLatch(1), streamClosed = new CountDownLatch(1);
            BinaryWire wire = new BinaryWire("") {
                @Override public InputStream getInputStream() {
                    return new InputStream() {
                        public int read() throws IOException { reading.countDown(); await(disconnectSignal); throw new IOException(); }
                        public void close() { streamClosed.countDown(); }
                    };
                }
                @Override public void disconnect() { super.disconnect(); disconnectSignal.countDown(); }
            };
            HttpApi api = fixture.client(uri -> wire);
            AtomicInteger callbacks = new AtomicInteger();
            Api.Task task = api.attachmentDownloads().download(request(3), n -> fail(), (data, error) -> {
                assertNull(data); assertEquals("SESSION_REVOKED", error.code); callbacks.incrementAndGet();
            });
            await(reading);
            if (mode == 0) task.cancel(); else if (mode == 1) fixture.store.clear(); else api.close();
            await(disconnectSignal); await(streamClosed); fixture.deliver();
            assertEquals(mode == 1 ? 1 : 0, callbacks.get());
            if (mode == 1) fixture.store.save(SessionStoreTest.session(fixture.user, fixture.sid, "next"));
        }
    }
    @Test public void rejectsInvalidMetadataBeforeAnyRequest() {
        for (String id : List.of("../auth", fixture.user + "?query=1", "https://other.test")) {
            try { new AttachmentDownloadClient.Request(id, "text/plain", 0); fail(); }
            catch (IllegalArgumentException expected) { }
        }
        for (long size : new long[]{-1, 10485761}) {
            try { request(size); fail(); } catch (IllegalArgumentException expected) { }
        }
        try { new AttachmentDownloadClient.Request(fixture.user, "text/plain\r\nX:bad", 0); fail(); }
        catch (IllegalArgumentException expected) { }
    }
}
