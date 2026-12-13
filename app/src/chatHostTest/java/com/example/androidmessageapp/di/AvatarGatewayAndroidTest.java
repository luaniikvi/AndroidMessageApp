package com.example.androidmessageapp.di;

import android.graphics.Bitmap;
import android.net.Uri;
import android.widget.ImageView;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.androidmessageapp.core.contracts.*;
import com.example.androidmessageapp.core.network.*;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.json.JSONObject;
import org.junit.Test;
import static org.junit.Assert.*;

/** Real ImageViews on main; only HTTP boundary replaced, no provider traffic. */
public class AvatarGatewayAndroidTest {
    private final android.app.Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
    private void main(Runnable action) { instrumentation.runOnMainSync(action); }
    private SessionStore store() {
        try { return HostTestSession.create(UUID.randomUUID().toString()); }
        catch (Exception failure) { throw new AssertionError(failure); }
    }
    private ImageView view() { return new ImageView(instrumentation.getTargetContext()); }
    private static final class Wire implements AvatarGateway.Backend {
        final List<Api.Callback> callbacks = new ArrayList<>();
        final List<Boolean> cancelled = new ArrayList<>();
        String room; Uri uri;
        private Api.Task add(Api.Callback cb) {
            int index = callbacks.size(); callbacks.add(cb); cancelled.add(false);
            return () -> cancelled.set(index, true);
        }
        public Api.Task loadAvatar(String id, Api.Callback cb) { return add(cb); }
        public Api.Task uploadAvatar(Uri uri, Api.Callback cb) { this.uri = uri; return add(cb); }
        public Api.Task uploadGroup(Uri uri, String room, Api.Callback cb) {
            this.uri = uri; this.room = room; return add(cb);
        }
    }

    @Test public void replacingViewCancelsOldRequestAndOldCloseCannotClearNewImage() {
        main(() -> {
            Wire wire = new Wire();
            try (AvatarGateway gateway = new AvatarGateway(store(), wire)) {
                ImageView target = view(); Bitmap bitmap = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888);
                Subscription old = gateway.loadAvatar("first", target);
                Subscription current = gateway.loadAvatar("second", target);
                assertTrue(wire.cancelled.get(0));
                wire.callbacks.get(0).complete(bitmap, null); assertNull(target.getDrawable());
                wire.callbacks.get(1).complete(bitmap, null); assertNotNull(target.getDrawable());
                old.close(); assertNotNull(target.getDrawable());
                current.close(); assertNull(target.getDrawable());
                current.close();
            }
        });
    }

    @Test public void logoutClearsCompletedImagesCancelsPendingAndFencesLateCallbacks() {
        main(() -> {
            Wire wire = new Wire(); SessionStore session = store();
            try (AvatarGateway gateway = new AvatarGateway(session, wire)) {
                ImageView loaded = view(), pending = view();
                Bitmap bitmap = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888);
                gateway.loadAvatar("loaded", loaded); wire.callbacks.get(0).complete(bitmap, null);
                gateway.loadAvatar("pending", pending);
                gateway.uploadAvatar(Uri.parse("content://fixture/avatar"), (data, error) -> fail("stale callback"));
                session.clear();
                assertNull(loaded.getDrawable()); assertTrue(wire.cancelled.get(1)); assertTrue(wire.cancelled.get(2));
                wire.callbacks.get(1).complete(bitmap, null); wire.callbacks.get(2).complete(new JSONObject(), null);
                assertNull(pending.getDrawable());
                try { gateway.loadAvatar("closed", view()); fail("accepted closed scope"); }
                catch (IllegalStateException expected) { }
            }
        });
    }

    @Test public void groupUploadProjectsValidatedIdAndPermissionErrors() {
        main(() -> {
            Wire wire = new Wire();
            try (AvatarGateway gateway = new AvatarGateway(store(), wire)) {
                List<String> results = new ArrayList<>();
                Callback<String> cb = new Callback<String>() {
                    public void onSuccess(String value) { results.add(value); }
                    public void onError(ApiError error) { results.add(error.code + ":" + error.httpStatus); }
                };
                Uri uri = Uri.parse("content://fixture/group"); String room = UUID.randomUUID().toString();
                gateway.uploadGroupAvatar(uri, room, cb);
                assertEquals(uri, wire.uri); assertEquals(room, wire.room);
                String id = UUID.randomUUID().toString();
                try { wire.callbacks.get(0).complete(new JSONObject().put("id", id), null); }
                catch (Exception failure) { throw new AssertionError(failure); }
                gateway.uploadGroupAvatar(uri, room, cb);
                wire.callbacks.get(1).complete(new JSONObject(), null);
                gateway.uploadGroupAvatar(uri, room, cb);
                wire.callbacks.get(2).complete(null, new ApiFailure("ACCESS_DENIED", 403, null, null));
                assertEquals(java.util.Arrays.asList(id, "INVALID_RESPONSE:0", "ACCESS_DENIED:403"), results);
                Subscription cancelled = gateway.uploadGroupAvatar(uri, room, cb); cancelled.close();
                wire.callbacks.get(3).complete(null, new ApiFailure("NETWORK"));
                assertEquals(3, results.size());
            }
        });
    }

    @Test public void hostDisposalClearsImagesAndSynchronousCompletionRemainsCancellable() {
        main(() -> {
            Bitmap bitmap = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888);
            boolean[] cancelled = {false};
            AvatarGateway.Backend wire = new AvatarGateway.Backend() {
                public Api.Task loadAvatar(String id, Api.Callback cb) {
                    cb.complete(bitmap, null); return () -> cancelled[0] = true;
                }
                public Api.Task uploadAvatar(Uri uri, Api.Callback cb) { throw new AssertionError(); }
                public Api.Task uploadGroup(Uri uri, String room, Api.Callback cb) { throw new AssertionError(); }
            };
            AvatarGateway gateway = new AvatarGateway(store(), wire); ImageView target = view();
            gateway.loadAvatar("sync", target); assertNotNull(target.getDrawable()); assertTrue(cancelled[0]);
            gateway.close(); gateway.close(); assertNull(target.getDrawable());
        });
    }

    @Test public void backgroundCancellationFencesCallbackAlreadyQueuedOnMain() {
        main(() -> {
            Wire wire = new Wire();
            try (AvatarGateway gateway = new AvatarGateway(store(), wire)) {
                Api.Task task = gateway.loadAvatar("queued", (data, error) -> fail("cancelled callback"));
                Thread worker = new Thread(() -> {
                    wire.callbacks.get(0).complete(null, new ApiFailure("NETWORK"));
                    task.cancel();
                });
                worker.start();
                try { worker.join(2000); } catch (InterruptedException failure) { throw new AssertionError(failure); }
                assertFalse(worker.isAlive());
                // Exercise delivery before scope disposal, while cleanup is still queued.
                wire.callbacks.get(0).complete(null, new ApiFailure("NETWORK"));
            }
        });
        instrumentation.waitForIdleSync();
    }

    @Test public void refreshPreservesScopeButAccountReplacementDisposesIt() {
        main(() -> {
            Wire wire = new Wire(); SessionStore session = store();
            try (AvatarGateway gateway = new AvatarGateway(session, wire)) {
                ImageView target = view();
                gateway.loadAvatar("before-refresh", target);
                save(session, session); // Same backend sid/user, as with refresh rotation.
                Bitmap bitmap = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888);
                wire.callbacks.get(0).complete(bitmap, null); assertNotNull(target.getDrawable());
                gateway.loadAvatar("before-replacement", target);
                save(session, store());
                assertTrue(wire.cancelled.get(1)); assertNull(target.getDrawable());
                wire.callbacks.get(1).complete(bitmap, null); assertNull(target.getDrawable());
            }
        });
    }
    private static void save(SessionStore target, SessionStore source) {
        try {
            target.save(new JSONObject().put("user", new JSONObject().put("id", source.userId()))
                    .put("accessToken", source.token()).put("refreshToken", "test-rotation")
                    .put("accessExpiresAt", "2099-01-01T00:00:00Z")
                    .put("refreshExpiresAt", "2099-01-01T00:00:00Z"));
        } catch (Exception failure) { throw new AssertionError(failure); }
    }
}
