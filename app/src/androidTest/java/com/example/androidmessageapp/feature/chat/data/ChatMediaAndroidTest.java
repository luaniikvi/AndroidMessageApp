package com.example.androidmessageapp.feature.chat.data;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.BitmapDrawable;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import com.bumptech.glide.Glide;
import com.example.androidmessageapp.R;
import com.example.androidmessageapp.feature.chat.HostActivity;
import com.example.androidmessageapp.feature.chat.model.ChatMessage;
import com.example.androidmessageapp.feature.chat.ui.ChatMediaViews;
import java.io.ByteArrayOutputStream;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;
import static org.junit.Assert.*;

public class ChatMediaAndroidTest {
    private final String room = UUID.randomUUID().toString();
    private final AtomicInteger downloads = new AtomicInteger();
    private final AtomicBoolean active = new AtomicBoolean(true);
    private LinearLayout column;
    private ImageView image;

    @Test public void previewVoiceOnlyDownloadsOnTapAndCanPause() throws Exception {
        byte[] audio;
        try (java.io.InputStream stream = InstrumentationRegistry.getInstrumentation().getContext()
                .getAssets().open("preview-silence.aac")) {
            audio = stream.readAllBytes();
        }
        ChatMedia source = new ChatMedia(room, (request, callback) -> {
            downloads.incrementAndGet();
            callback.complete(audio, null);
            return () -> { };
        }, active::get);
        ChatMediaViews media = new ChatMediaViews(source, room);
        try (ActivityScenario<HostActivity> screen = ActivityScenario.launch(HostActivity.class)) {
            screen.onActivity(activity -> {
                column = new LinearLayout(activity);
                activity.setContentView(column);
                assertTrue(media.addPreview(column, file("audio/aac", "legacy.aac", audio.length)));
                assertEquals(0, downloads.get());
                column.findViewById(R.id.chat_voice_play).performClick();
            });
            awaitButton(screen, R.string.chat_voice_pause);
            screen.onActivity(activity -> column.findViewById(R.id.chat_voice_play).performClick());
            awaitButton(screen, R.string.chat_voice_play);
            assertEquals(1, downloads.get());
            screen.onActivity(activity -> media.close());
        }
    }

    private void awaitButton(ActivityScenario<HostActivity> screen, int label) throws Exception {
        AtomicBoolean matched = new AtomicBoolean();
        for (int i = 0; i < 100 && !matched.get(); i++) {
            screen.onActivity(activity -> matched.set(activity.getString(label).contentEquals(
                    column.findViewById(R.id.chat_voice_play).getContentDescription())));
            if (!matched.get()) Thread.sleep(50);
        }
        assertTrue(matched.get());
    }

    @Test public void previewAndViewerReuseOriginalAfterMemoryIsCleared() throws Exception {
        Bitmap bitmap = Bitmap.createBitmap(400, 200, Bitmap.Config.ARGB_8888);
        bitmap.eraseColor(Color.MAGENTA);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
        byte[] png = out.toByteArray();
        ChatMedia source = new ChatMedia(room, (request, callback) -> {
            downloads.incrementAndGet();
            callback.complete(png, null);
            return () -> { };
        }, active::get);
        ChatMessage.Attachment photo = file("image/png", "test.png", png.length);
        ChatMessage.Attachment voice = file("audio/aac",
                "voice-" + UUID.randomUUID() + "-12000-0123456789abcdef01234567.aac", 123);
        ChatMediaViews media = new ChatMediaViews(source, room);
        try (ActivityScenario<HostActivity> screen = ActivityScenario.launch(HostActivity.class)) {
            screen.onActivity(activity -> {
                column = new LinearLayout(activity);
                column.setOrientation(LinearLayout.VERTICAL);
                activity.setContentView(column);
                assertTrue(media.addPreview(column, photo));
                image = (ImageView) column.getChildAt(0);
                assertTrue(media.addPreview(column, voice));
                TextView duration = column.findViewById(R.id.chat_voice_duration);
                assertTrue(duration.getText().toString().endsWith(":12"));
                assertNotNull(column.findViewById(R.id.chat_voice_seek));
            });
            awaitImage(screen);
            screen.onActivity(activity -> {
                media.close();
                column.removeAllViews();
                Glide.get(activity).clearMemory();
                assertTrue(media.addPreview(column, photo));
                image = (ImageView) column.getChildAt(0);
            });
            awaitImage(screen);
            screen.onActivity(activity -> assertTrue(image.performClick()));
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            screen.onActivity(activity -> {
                android.view.View root = android.view.inspector.WindowInspector.getGlobalWindowViews().stream()
                        .filter(v -> v != activity.getWindow().getDecorView() && v.hasWindowFocus())
                        .findFirst().get();
                android.view.ViewGroup content = root.findViewById(android.R.id.content);
                ImageView full = (ImageView) ((android.view.ViewGroup) content.getChildAt(0)).getChildAt(0);
                assertNotNull(full.getDrawable());
                float[] before = new float[9], after = new float[9];
                full.getImageMatrix().getValues(before);
                long time = android.os.SystemClock.uptimeMillis();
                for (int i = 0; i < 2; i++, time += 90) {
                    for (int action : new int[]{0, 1}) {
                        android.view.MotionEvent tap = android.view.MotionEvent.obtain(time, time + action * 10,
                                action, full.getWidth() / 2f, full.getHeight() / 2f, 0);
                        full.dispatchTouchEvent(tap);
                        tap.recycle();
                    }
                }
                full.getImageMatrix().getValues(after);
                assertTrue(after[0] > before[0]);
            });
            screen.onActivity(activity -> {
                assertFalse(activity.hasWindowFocus());
                media.close();
                active.set(false);
                assertFalse(media.addPreview(column, photo));
            });
            assertEquals(1, downloads.get());
        }
    }

    private void awaitImage(ActivityScenario<HostActivity> screen) throws Exception {
        AtomicBoolean ready = new AtomicBoolean();
        for (int i = 0; i < 100 && !ready.get(); i++) {
            screen.onActivity(activity -> ready.set(image.getDrawable() instanceof BitmapDrawable));
            if (!ready.get()) Thread.sleep(50);
        }
        assertTrue(ready.get());
    }

    private static ChatMessage.Attachment file(String mime, String name, int size) {
        return new ChatMessage.Attachment(UUID.randomUUID().toString(), ChatMessage.Purpose.CHAT,
                name, mime, size, Instant.now());
    }
}
