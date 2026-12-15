package com.example.androidmessageapp.feature.chat;

import android.content.ContentProvider;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.androidmessageapp.feature.chat.data.AttachmentTransfer;
import com.example.androidmessageapp.feature.chat.data.ContentUriSource;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileNotFoundException;
import java.nio.file.Files;
import org.junit.Test;
import static org.junit.Assert.*;

/** Local provider fixture: exercises Android resolver/descriptor I/O, not URI grants or Binder. */
public class ChatContentProviderAndroidTest {
    private static final Uri URI = Uri.parse("content://n5.test.provider/document/1");

    private static final class Provider extends ContentProvider {
        final File file;
        boolean denied;
        int opens;
        volatile boolean metadataOffMain;
        volatile boolean queryDenied;
        volatile long declaredSize = 3;
        Provider(File file) { this.file = file; }
        @Override public boolean onCreate() { return true; }
        @Override public String getType(Uri uri) {
            metadataOffMain = android.os.Looper.myLooper() != android.os.Looper.getMainLooper();
            return "image/png";
        }
        @Override public Cursor query(Uri uri, String[] projection, String selection,
                String[] args, String order) {
            metadataOffMain &= android.os.Looper.myLooper() != android.os.Looper.getMainLooper();
            if (queryDenied) throw new SecurityException("fixture denied");
            android.database.MatrixCursor cursor = new android.database.MatrixCursor(projection);
            cursor.addRow(new Object[] { "fixture.png", declaredSize });
            return cursor;
        }
        @Override public Uri insert(Uri uri, ContentValues values) { throw new UnsupportedOperationException(); }
        @Override public int delete(Uri uri, String selection, String[] args) { throw new UnsupportedOperationException(); }
        @Override public int update(Uri uri, ContentValues values, String selection,
                String[] args) { throw new UnsupportedOperationException(); }
        @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
            assertEquals(URI, uri);
            assertEquals("r", mode);
            opens++;
            if (denied) throw new SecurityException("fixture permission revoked");
            return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
        }
    }

    private static final class Destination implements AttachmentTransfer.Destination {
        final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        boolean discarded;
        @Override public java.io.OutputStream open() { return bytes; }
        @Override public void discard() { discarded = true; bytes.reset(); }
    }

    @Test public void viewModelReadsMetadataOffMainAndRejectsInvalidOrDeniedMetadata() throws Exception {
        com.example.androidmessageapp.feature.chat.demo.ChatDemo.Harness demo =
                com.example.androidmessageapp.feature.chat.demo.ChatDemo.create(
                        java.util.UUID.randomUUID().toString(), java.util.UUID.randomUUID().toString());
        com.example.androidmessageapp.feature.chat.ui.ChatViewModel[] model = new com.example.androidmessageapp.feature.chat.ui.ChatViewModel[1];
        Provider provider = new Provider(null);
        ContentResolver resolver = ContentResolver.wrap(provider);
        java.util.concurrent.LinkedBlockingQueue<com.example.androidmessageapp.feature.chat.data.AttachmentModels.UploadRequest> requests =
                new java.util.concurrent.LinkedBlockingQueue<>();
        com.example.androidmessageapp.feature.chat.data.ChatFeatureApi api =
                (com.example.androidmessageapp.feature.chat.data.ChatFeatureApi) java.lang.reflect.Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] { com.example.androidmessageapp.feature.chat.data.ChatFeatureApi.class },
                (proxy, method, args) -> {
                    if (!method.getName().equals("upload")) throw new AssertionError(method.getName());
                    requests.add((com.example.androidmessageapp.feature.chat.data.AttachmentModels.UploadRequest) args[1]);
                    return com.example.androidmessageapp.feature.chat.data.Subscription.NONE;
                });
        try {
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
                model[0] = new com.example.androidmessageapp.feature.chat.ui.ChatViewModel(demo.conversation);
                model[0].uploadAttachment(resolver, URI, api, demo.conversation.id, "", null);
            });
            com.example.androidmessageapp.feature.chat.data.AttachmentModels.UploadRequest request = requests.poll(5, java.util.concurrent.TimeUnit.SECONDS);
            assertNotNull(request);
            assertEquals("fixture.png", request.fileName);
            assertEquals("image/png", request.mimeType);
            assertEquals(3, request.sizeBytes);
            assertTrue(provider.metadataOffMain);
            for (int mode = 0; mode < 2; mode++) {
                provider.declaredSize = -1;
                provider.queryDenied = mode == 1;
                InstrumentationRegistry.getInstrumentation().runOnMainSync(() ->
                        model[0].uploadAttachment(resolver, URI, api, demo.conversation.id, "", null));
                long deadline = android.os.SystemClock.uptimeMillis() + 5000;
                boolean[] done = { false };
                do {
                    InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
                        com.example.androidmessageapp.feature.chat.ui.ChatViewModel.TransferState state = model[0].transferState().getValue();
                        done[0] = state != null && !state.running && state.failure != null;
                        if (done[0]) assertEquals("INVALID_CONTENT", state.failure.code);
                    });
                    if (done[0]) break;
                    android.os.SystemClock.sleep(20);
                } while (android.os.SystemClock.uptimeMillis() < deadline);
                assertTrue("Metadata failure not delivered", done[0]);
                assertTrue(requests.isEmpty());
            }
        } finally {
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
                if (model[0] != null) model[0].cancelTransfer();
                demo.close();
            });
        }
    }

    @Test public void resolverStreamReopensAndRejectsRevokedAccessAndFalseLengths() throws Exception {
        File file = File.createTempFile("n5-provider-", ".bin",
                InstrumentationRegistry.getInstrumentation().getTargetContext().getCacheDir());
        byte[] payload = new byte[] { 1, 2, 3 };
        try {
            Files.write(file.toPath(), payload);
            Provider provider = new Provider(file);
            ContentResolver resolver = ContentResolver.wrap(provider);
            ContentUriSource source = new ContentUriSource(resolver, URI, "image/png", 3);
            for (int attempt = 0; attempt < 2; attempt++) {
                Destination target = new Destination();
                AttachmentTransfer transfer = new AttachmentTransfer(source, target, 3, () -> true);
                transfer.start(Runnable::run, progress -> { });
                assertEquals(AttachmentTransfer.State.SUCCEEDED, transfer.snapshot().state);
                assertArrayEquals(payload, target.bytes.toByteArray());
                assertFalse(target.discarded);
            }
            assertEquals(2, provider.opens);
            for (long declared : new long[] { 2, 4 }) {
                Destination target = new Destination();
                AttachmentTransfer transfer = new AttachmentTransfer(
                        new ContentUriSource(resolver, URI, "image/png", declared), target, declared, () -> true);
                transfer.start(Runnable::run, progress -> { });
                assertEquals(AttachmentTransfer.State.FAILED, transfer.snapshot().state);
                assertEquals("STREAM_FAILED", transfer.snapshot().error);
                assertTrue(target.discarded);
                assertEquals(0, target.bytes.size());
            }
            provider.denied = true;
            Destination target = new Destination();
            AttachmentTransfer transfer = new AttachmentTransfer(source, target, 3, () -> true);
            transfer.start(Runnable::run, progress -> { });
            assertEquals(AttachmentTransfer.State.FAILED, transfer.snapshot().state);
            assertEquals("STREAM_FAILED", transfer.snapshot().error);
            assertTrue(target.discarded);
            assertEquals(5, provider.opens);
        } finally {
            assertTrue(file.delete());
        }
    }
}
