package com.example.androidmessageapp.core.network;

import java.io.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import org.junit.*;
import static org.junit.Assert.*;
import static com.example.androidmessageapp.core.network.NetworkAdaptersTest.*;

/** Real authenticated transport; bitmap decoding is replaced only at the platform boundary. */
public class AvatarLoadsTest {
    final NetworkAdaptersTest fixture = new NetworkAdaptersTest();
    @Before public void setup() throws Exception { fixture.setup(); }
    @After public void cleanup() { fixture.cleanup(); }
    AttachmentDownloadsTest.BinaryWire image(String mime) {
        AttachmentDownloadsTest.BinaryWire wire = new AttachmentDownloadsTest.BinaryWire("abc");
        wire.mime = mime;
        return wire;
    }
    @Test public void allowsBothImageTypesAndUsesAuthenticatedContentRoute() throws Exception {
        for (String mime : new String[]{"image/png", "image/jpeg; charset=binary"}) {
            AttachmentDownloadsTest.BinaryWire wire = image(mime);
            HttpApi api = fixture.client(uri -> {
                assertEquals("/api/v1/attachments/" + fixture.user + "/content", uri.getPath()); return wire;
            });
            AtomicInteger decoded = new AtomicInteger(), callbacks = new AtomicInteger();
            api.loadAvatar(fixture.user, bytes -> { decoded.incrementAndGet(); return bytes; }, (data, error) -> {
                assertNull(error); assertArrayEquals(new byte[]{97,98,99}, (byte[])data); callbacks.incrementAndGet();
            });
            fixture.deliver(); assertEquals(1, decoded.get()); assertEquals(1, callbacks.get());
            assertEquals("Bearer " + fixture.store.token(), wire.getRequestProperty("Authorization"));
            assertEquals("image/png, image/jpeg", wire.getRequestProperty("Accept"));
            assertTrue(wire.disconnected); assertFalse(wire.getInstanceFollowRedirects());
        }
    }
    @Test public void refreshesBeforeDecodingImage() throws Exception {
        AtomicInteger calls = new AtomicInteger(), decoded = new AtomicInteger();
        AttachmentDownloadsTest.BinaryWire wire = image("image/png");
        HttpApi api = fixture.client(uri -> {
            if (uri.getPath().endsWith("auth/refresh")) {
                try { return ok(SessionStoreTest.session(fixture.user, fixture.sid, "renewed")); }
                catch (Exception e) { throw new IOException(e); }
            }
            return calls.incrementAndGet() == 1 ? expired() : wire;
        });
        api.loadAvatar(fixture.user, bytes -> { decoded.incrementAndGet(); return bytes; },
                (data, error) -> { assertNull(error); assertNotNull(data); });
        fixture.deliver(); assertEquals(2, calls.get()); assertEquals(1, decoded.get());
        assertEquals("Bearer " + fixture.store.token(), wire.getRequestProperty("Authorization"));
    }
    @Test public void rejectsMimeLengthOversizeAndDecodeFailures() throws Exception {
        for (int mode = 0; mode < 5; mode++) {
            AttachmentDownloadsTest.BinaryWire wire = image(mode == 0 ? "text/html" : "image/png");
            if (mode == 1) wire.headers.put("Content-Length", java.util.List.of("10485761"));
            if (mode == 2) wire.headers.put("Content-Length", java.util.List.of("4"));
            if (mode == 3) wire.headers.put("Content-Encoding", java.util.List.of("gzip"));
            AtomicInteger decoded = new AtomicInteger();
            fixture.client(uri -> wire).loadAvatar(fixture.user, bytes -> {
                decoded.incrementAndGet(); throw new ApiFailure("INVALID_RESPONSE");
            }, (data, error) -> { assertNull(data); assertEquals("INVALID_RESPONSE", error.code); });
            fixture.deliver(); assertEquals(mode == 4 ? 1 : 0, decoded.get()); assertTrue(wire.disconnected);
        }
    }
    @Test public void preservesPermissionErrorsWithoutDecoding() throws Exception {
        Wire denied = new Wire(403, "{\"requestId\":\"test\",\"error\":{\"code\":\"ACCESS_DENIED\"}}");
        fixture.client(uri -> denied).loadAvatar(fixture.user, bytes -> { throw new AssertionError("decode"); },
                (data, error) -> { assertNull(data); assertEquals("ACCESS_DENIED", error.code); assertEquals(403, error.status); });
        fixture.deliver(); assertTrue(denied.disconnected);
    }
    @Test public void enforcesLimitWithoutContentLength() throws Exception {
        AttachmentDownloadsTest.BinaryWire wire = new AttachmentDownloadsTest.BinaryWire("") {
            @Override public String getContentType() { return "image/png"; }
            @Override public InputStream getInputStream() {
                return new ByteArrayInputStream(new byte[10 * 1024 * 1024 + 1]);
            }
        };
        // No Content-Length; the actual stream still must obey the bound.
        fixture.client(uri -> wire).loadAvatar(fixture.user, bytes -> { throw new AssertionError("decode"); },
                (data, error) -> { assertNull(data); assertEquals("INVALID_RESPONSE", error.code); });
        fixture.deliver(); assertTrue(wire.disconnected);
    }
    @Test public void invalidIdsCannotReachNetwork() {
        HttpApi api = fixture.client(uri -> { throw new AssertionError("network"); });
        for (String id : new String[]{"../auth", fixture.user + "?x=1", "https://other.test"}) {
            try { api.loadAvatar(id, bytes -> bytes, (data, error) -> fail("callback")); fail("accepted id"); }
            catch (IllegalArgumentException expected) { }
        }
    }
    @Test public void cancelLogoutAndCloseDisconnectBlockedRead() throws Exception {
        for (int mode = 0; mode < 3; mode++) {
            CountDownLatch reading = new CountDownLatch(1), disconnectSignal = new CountDownLatch(1), closed = new CountDownLatch(1);
            AttachmentDownloadsTest.BinaryWire wire = new AttachmentDownloadsTest.BinaryWire("") {
                @Override public String getContentType() { return "image/png"; }
                @Override public InputStream getInputStream() {
                    return new InputStream() {
                        public int read() throws IOException { reading.countDown(); await(disconnectSignal); throw new IOException(); }
                        public void close() { closed.countDown(); }
                    };
                }
                @Override public void disconnect() { super.disconnect(); disconnectSignal.countDown(); }
            };
            HttpApi api = fixture.client(uri -> wire);
            AtomicInteger callbacks = new AtomicInteger();
            Api.Task task = api.loadAvatar(fixture.user, bytes -> { throw new AssertionError("decode"); },
                    (data, error) -> { assertNull(data); assertEquals("SESSION_REVOKED", error.code); callbacks.incrementAndGet(); });
            await(reading);
            if (mode == 0) task.cancel(); else if (mode == 1) fixture.store.clear(); else api.close();
            await(disconnectSignal); await(closed); fixture.deliver();
            assertEquals(mode == 1 ? 1 : 0, callbacks.get());
            if (mode == 1) fixture.store.save(SessionStoreTest.session(fixture.user, fixture.sid, "next"));
        }
    }
    @Test public void queuedImageCannotReachReplacementAccount() throws Exception {
        fixture.client(uri -> image("image/png")).loadAvatar(fixture.user, bytes -> bytes,
                (data, error) -> { assertNull(data); assertEquals("SESSION_REVOKED", error.code); });
        Runnable delivery = fixture.deliveries.poll(5, TimeUnit.SECONDS); assertNotNull(delivery);
        fixture.store.clear(); fixture.store.save(SessionStoreTest.session(fixture.user, fixture.sid, "next"));
        delivery.run();
    }
}
