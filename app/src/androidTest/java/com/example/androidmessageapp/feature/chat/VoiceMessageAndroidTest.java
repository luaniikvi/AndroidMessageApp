package com.example.androidmessageapp.feature.chat;

import android.Manifest;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.androidmessageapp.R;
import com.example.androidmessageapp.feature.chat.data.*;
import com.example.androidmessageapp.feature.chat.demo.ChatDemo;
import com.example.androidmessageapp.feature.chat.model.ChatMessage;
import com.example.androidmessageapp.feature.chat.model.SendFileRequest;
import com.example.androidmessageapp.feature.chat.platform.VoiceEnvelope;
import com.example.androidmessageapp.feature.chat.ui.ChatEntry;
import com.example.androidmessageapp.feature.chat.ui.ChatSurfaceSession;
import java.io.InputStream;
import java.io.OutputStream;
import java.time.Instant;
import java.util.Collections;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Predicate;
import org.junit.Test;
import static org.junit.Assert.*;

/** Real microphone, encoder, player and view hierarchy. No network or real conversations. */
public class VoiceMessageAndroidTest {
    private static String id() { return UUID.randomUUID().toString(); }

    private static final class Transport implements ChatFeatureApi {
        volatile int attempts;
        volatile int sent;
        volatile byte[] audio;
        AttachmentModels.Metadata metadata;

        @Override public Subscription upload(SessionScope session, AttachmentModels.UploadRequest request,
                AttachmentTransfer.Source source, ProgressCallback progress,
                ChatApi.Callback<AttachmentModels.Metadata> callback) {
            try (InputStream input = source.open()) {
                byte[] bytes = new byte[(int) request.sizeBytes];
                new java.io.DataInputStream(input).readFully(bytes);
                if (audio != null) assertArrayEquals(audio, bytes);
                audio = bytes;
            } catch (java.io.IOException e) { throw new AssertionError(e); }
            if (++attempts == 1) callback.onFailure(new ChatFailure("TIMEOUT"));
            else {
                metadata = new AttachmentModels.Metadata(id(), request.purpose, request.fileName,
                        request.mimeType, request.sizeBytes, Instant.now());
                callback.onSuccess(metadata);
            }
            return Subscription.NONE;
        }

        @Override public Subscription sendFile(SessionScope session, String room, SendFileRequest request,
                ChatApi.Callback<ChatMessage> callback) {
            sent++;
            assertEquals(Collections.singletonList(metadata.id), request.attachmentIds);
            ChatMessage.Attachment clip = new ChatMessage.Attachment(metadata.id, metadata.purpose,
                    metadata.fileName, metadata.mimeType, metadata.sizeBytes, metadata.createdAt);
            callback.onSuccess(new ChatMessage(id(), request.clientMessageId, room, session.userId, sent,
                    ChatMessage.Type.FILE, null, Collections.singletonList(clip), null, null, false,
                    false, Collections.emptyList(), false, new ChatMessage.ReceiptCounts(1, 0, 0),
                    Instant.now(), 1));
            return Subscription.NONE;
        }

        @Override public Subscription download(SessionScope session, String attachmentId,
                AttachmentTransfer.Destination destination, ProgressCallback progress,
                ChatApi.Callback<AttachmentModels.DownloadResult> callback) {
            try (OutputStream output = destination.open()) { output.write(audio); }
            catch (java.io.IOException e) { throw new AssertionError(e); }
            callback.onSuccess(new AttachmentModels.DownloadResult(metadata));
            return Subscription.NONE;
        }

        @Override public Subscription execute(SessionScope session, ChatActions.Command command,
                ChatApi.Callback<ChatMessage> callback) { throw new AssertionError(); }
    }

    private ActivityScenario<HostActivity> screen;

    private void await(String label, Predicate<HostActivity> condition) {
        long until = SystemClock.uptimeMillis() + 6000;
        AtomicBoolean ok = new AtomicBoolean();
        do {
            screen.onActivity(a -> ok.set(condition.test(a)));
            if (ok.get()) return;
            SystemClock.sleep(40);
        } while (SystemClock.uptimeMillis() < until);
        fail(label);
    }

    private void click(int id) {
        screen.onActivity(a -> {
            View view = a.findViewById(id);
            assertTrue(a.getResources().getResourceName(id), view.isShown() && view.isEnabled());
            assertTrue(view.performClick());
        });
    }

    private void gesture(int dx, int dy, long holdMs) {
        int[] point = new int[2];
        screen.onActivity(a -> {
            View mic = a.findViewById(R.id.chat_voice_record);
            assertTrue(mic.isShown());
            mic.getLocationInWindow(point);
            point[0] += mic.getWidth() / 2;
            point[1] += mic.getHeight() / 2;
        });
        long down = SystemClock.uptimeMillis();
        dispatch(down, MotionEvent.ACTION_DOWN, point, 0, 0);
        SystemClock.sleep(holdMs);
        if (dx != 0 || dy != 0) dispatch(down, MotionEvent.ACTION_MOVE, point, dx, dy);
        dispatch(down, MotionEvent.ACTION_UP, point, dx, dy);
    }

    private void dispatch(long down, int action, int[] point, int dx, int dy) {
        screen.onActivity(a -> {
            float density = a.getResources().getDisplayMetrics().density;
            MotionEvent event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action,
                    point[0] + dx * density, point[1] + dy * density, 0);
            a.dispatchTouchEvent(event);
            event.recycle();
        });
    }

    @Test public void recordPreviewResumeRetryPlayAndCancel() {
        android.app.Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
        android.content.Context context = instrumentation.getTargetContext();
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            instrumentation.getUiAutomation().grantRuntimePermission(
                    context.getPackageName(), Manifest.permission.RECORD_AUDIO);
        }
        ChatDemo.Harness demo = ChatDemo.create(id(), id());
        Transport transport = new Transport();
        try (ActivityScenario<HostActivity> scenario = ActivityScenario.launch(HostActivity.class)) {
            screen = scenario;
            scenario.onActivity(a -> {
                FrameLayout container = new FrameLayout(a);
                a.setContentView(container);
                container.requestApplyInsets();
                ChatEntry.attach(a, container, demo.conversation.id, ChatSurfaceSession.Host.MAIN,
                        a, a, demo.conversation, demo.realtime, new ChatSurfaceSession.Visibility() {
                            @Override public void setVisible(String id, String room) { }
                            @Override public void remove(String id) { }
                        }, null, transport);
            });
            await("mic layout", a -> a.findViewById(R.id.chat_voice_record).getWidth() > 0);
            gesture(-90, 0, 600);
            await("slide to discard", a -> a.findViewById(R.id.chat_voice_record).isShown());
            assertEquals(0, transport.attempts);
            gesture(0, -90, 600);
            await("lock recording", a -> a.findViewById(R.id.chat_recording).isShown());
            click(R.id.chat_voice_cancel);
            assertEquals(0, transport.attempts);
            gesture(0, 0, 30);
            SystemClock.sleep(1400);
            click(R.id.chat_voice_toggle);
            click(R.id.chat_voice_preview);
            await("draft playback", a -> a.findViewById(R.id.chat_voice_wave).isEnabled());
            click(R.id.chat_voice_preview);
            await("pause draft", a -> a.getString(R.string.chat_voice_preview)
                    .contentEquals(a.findViewById(R.id.chat_voice_preview).getContentDescription()));
            click(R.id.chat_voice_toggle);
            SystemClock.sleep(1100);
            click(R.id.chat_voice_stop);
            await("retry prompt", a -> a.getString(R.string.chat_transfer_retry)
                    .contentEquals(a.<TextView>findViewById(R.id.chat_status).getText()));
            assertEquals(0, transport.sent);
            click(R.id.chat_status);
            await("sent bubble", a -> a.findViewById(R.id.chat_voice_play) != null);
            assertEquals(2, transport.attempts);
            assertEquals(1, transport.sent);
            assertEquals("audio/aac", transport.metadata.mimeType);
            assertTrue(VoiceEnvelope.duration(transport.metadata.fileName) >= 2300);
            click(R.id.chat_voice_play);
            await("play combined AAC", a -> a.findViewById(R.id.chat_voice_seek).isEnabled());
            scenario.onActivity(a -> assertTrue(a.<android.widget.SeekBar>findViewById(
                    R.id.chat_voice_seek).getMax() > 1700));
            transport.audio = null;
            gesture(0, 0, 1050);
            await("hold then release sends", a -> transport.sent == 2);
            assertEquals(3, transport.attempts);
            click(R.id.chat_voice_record);
            scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED);
            scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED);
            await("leaving stops recording", a -> a.findViewById(R.id.chat_voice_record).isShown());
            assertEquals(3, transport.attempts);
        } finally {
            demo.close();
        }
    }
}
