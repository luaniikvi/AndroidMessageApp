package com.example.androidmessageapp.feature.chat;

import android.view.ContextThemeWrapper;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.LifecycleOwner;
import androidx.lifecycle.LifecycleRegistry;
import androidx.lifecycle.ViewModelStore;
import androidx.lifecycle.ViewModelStoreOwner;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.androidmessageapp.R;
import com.example.androidmessageapp.feature.chat.data.*;
import com.example.androidmessageapp.feature.chat.demo.ChatDemo;
import com.example.androidmessageapp.feature.chat.demo.ChatDemoNavigation;
import com.example.androidmessageapp.feature.chat.ui.*;
import java.io.File;
import java.util.UUID;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.junit.Test;
import static org.junit.Assert.*;

/** Real inflated controls with a manually driven transport; no backend or Window claim. */
public class ChatTransferControlsAndroidTest {
    private static final class Host implements LifecycleOwner, ViewModelStoreOwner {
        final LifecycleRegistry lifecycle = new LifecycleRegistry(this);
        final ViewModelStore models = new ViewModelStore();
        @Override public Lifecycle getLifecycle() { return lifecycle; }
        @Override public ViewModelStore getViewModelStore() { return models; }
    }

    private static final class Attempt {
        final AttachmentApi.ProgressCallback progress;
        final ChatApi.Callback<AttachmentModels.DownloadResult> callback;
        Attempt(AttachmentApi.ProgressCallback progress,
                ChatApi.Callback<AttachmentModels.DownloadResult> callback) {
            this.progress = progress; this.callback = callback;
        }
        void progress(long bytes) {
            progress.onProgress(new AttachmentTransfer.Progress(
                    AttachmentTransfer.State.RUNNING, bytes, 100, null));
        }
    }

    private static void main(Runnable action) {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(action);
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
    }

    @Test public void downloadControlsRetrySurviveReplacementCancelAndRejectLateCallbacks() throws Exception {
        ChatDemo.Harness demo = ChatDemo.create(UUID.randomUUID().toString(), UUID.randomUUID().toString());
        Host[] host = new Host[1];
        ChatViewModel[] model = new ChatViewModel[1];
        ChatSurface[] surface = new ChatSurface[1];
        LinkedBlockingQueue<Attempt> attempts = new LinkedBlockingQueue<>();
        File directory = new File(InstrumentationRegistry.getInstrumentation().getTargetContext()
                .getCacheDir(), "controls-" + UUID.randomUUID());
        AttachmentApi api = new AttachmentApi() {
            @Override public Subscription upload(SessionScope scope, AttachmentModels.UploadRequest request,
                    AttachmentTransfer.Source source, ProgressCallback progress,
                    ChatApi.Callback<AttachmentModels.Metadata> callback) {
                throw new AssertionError("Unexpected upload");
            }
            @Override public Subscription download(SessionScope scope, String id,
                    AttachmentTransfer.Destination destination, ProgressCallback progress,
                    ChatApi.Callback<AttachmentModels.DownloadResult> callback) {
                attempts.add(new Attempt(progress, callback));
                return Subscription.NONE;
            }
        };
        Runnable attach = () -> {
            ContextThemeWrapper context = new ContextThemeWrapper(
                    InstrumentationRegistry.getInstrumentation().getTargetContext(),
                    androidx.appcompat.R.style.Theme_AppCompat);
            surface[0] = ChatEntry.attachMain(context, new FrameLayout(context), demo.conversation.id,
                    host[0], host[0], demo.conversation, demo.realtime,
                    new ChatSurfaceSession.Visibility() {
                        @Override public void setVisible(String surfaceId, String room) { }
                        @Override public void remove(String surfaceId) { }
                    }, new ChatDemoNavigation());
        };
        try {
            main(() -> {
                host[0] = new Host();
                host[0].lifecycle.setCurrentState(Lifecycle.State.STARTED);
                model[0] = new ChatViewModel(demo.conversation);
                host[0].models.put("chat:" + demo.conversation.id + ":session:"
                        + demo.conversation.sessionGeneration(), model[0]);
                attach.run();
                model[0].downloadAttachment(directory, UUID.randomUUID().toString(), api);
            });
            Attempt first = attempts.poll(5, TimeUnit.SECONDS);
            assertNotNull("Download starts", first);
            first.progress(25);
            main(() -> assertTrue(((TextView) surface[0].view().findViewById(R.id.chat_status))
                    .getText().toString().contains("25")));
            first.callback.onFailure(new ChatFailure("TIMEOUT"));
            main(() -> {
                assertFalse(model[0].transferState().getValue().running);
                assertEquals(surface[0].view().getContext().getString(R.string.chat_transfer_retry),
                        ((TextView) surface[0].view().findViewById(R.id.chat_status)).getText().toString());
                assertTrue(surface[0].view().findViewById(R.id.chat_status).performClick());
            });
            Attempt second = attempts.poll(5, TimeUnit.SECONDS);
            assertNotNull("Status click retries", second);
            second.progress(50);
            first.progress(99);
            main(() -> {
                surface[0].close();
                attach.run();
                assertTrue(((TextView) surface[0].view().findViewById(R.id.chat_status))
                        .getText().toString().contains("50"));
                assertEquals(View.VISIBLE, surface[0].view().findViewById(R.id.chat_cancel_transfer).getVisibility());
                assertTrue(surface[0].view().findViewById(R.id.chat_cancel_transfer).performClick());
                assertNull(model[0].transferState().getValue());
            });
            second.progress(90);
            second.callback.onFailure(new ChatFailure("TIMEOUT"));
            main(() -> {
                assertNull(model[0].transferState().getValue());
                assertEquals(View.GONE, surface[0].view().findViewById(R.id.chat_cancel_transfer).getVisibility());
                model[0].downloadAttachment(directory, UUID.randomUUID().toString(), api);
            });
            Attempt third = attempts.poll(5, TimeUnit.SECONDS);
            assertNotNull(third);
            third.callback.onFailure(new ChatFailure("ACCESS_DENIED"));
            main(() -> {
                assertEquals(surface[0].view().getContext().getString(R.string.chat_transfer_failed),
                        ((TextView) surface[0].view().findViewById(R.id.chat_status)).getText().toString());
                assertFalse(surface[0].view().findViewById(R.id.chat_status).performClick());
                model[0].retryTransfer();
            });
            assertTrue("Denied download cannot retry", attempts.isEmpty());
            main(() -> model[0].downloadAttachment(directory, UUID.randomUUID().toString(), api));
            Attempt fourth = attempts.poll(5, TimeUnit.SECONDS);
            assertNotNull(fourth);
            main(demo.repository::close);
            fourth.progress(99);
            fourth.callback.onFailure(new ChatFailure("TIMEOUT"));
            main(() -> {
                assertNull(model[0].transferState().getValue());
                assertNull(model[0].completedDownload());
                assertFalse(surface[0].view().findViewById(R.id.chat_message_input).isEnabled());
            });
        } finally {
            main(() -> {
                if (surface[0] != null) surface[0].close();
                if (host[0] != null) host[0].models.clear();
                demo.close();
            });
            directory.delete();
        }
    }
}
