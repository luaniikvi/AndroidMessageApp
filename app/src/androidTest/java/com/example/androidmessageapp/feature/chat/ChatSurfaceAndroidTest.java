package com.example.androidmessageapp.feature.chat;

import android.view.ContextThemeWrapper;
import android.widget.EditText;
import android.widget.FrameLayout;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.LifecycleOwner;
import androidx.lifecycle.LifecycleRegistry;
import androidx.lifecycle.ViewModelStore;
import androidx.lifecycle.ViewModelStoreOwner;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.androidmessageapp.R;
import com.example.androidmessageapp.feature.chat.demo.ChatDemo;
import com.example.androidmessageapp.feature.chat.ui.ChatEntry;
import com.example.androidmessageapp.feature.chat.ui.ChatSurface;
import com.example.androidmessageapp.feature.chat.ui.ChatSurfaceSession;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.junit.Test;
import static org.junit.Assert.*;

/** Exercises real Android inflation, LiveData and lifecycle with explicit fake transport. */
public class ChatSurfaceAndroidTest {
    private static final class Host implements LifecycleOwner, ViewModelStoreOwner {
        final LifecycleRegistry lifecycle = new LifecycleRegistry(this);
        final ViewModelStore models = new ViewModelStore();
        @Override public Lifecycle getLifecycle() { return lifecycle; }
        @Override public ViewModelStore getViewModelStore() { return models; }
    }

    @Test public void uncertainForwardRetryRetainsCommandAndLogoutClearsFailure() {
        ChatDemo.Harness demo = ChatDemo.create(UUID.randomUUID().toString(), UUID.randomUUID().toString());
        com.example.androidmessageapp.feature.chat.ui.ChatViewModel[] model =
                new com.example.androidmessageapp.feature.chat.ui.ChatViewModel[1];
        ViewModelStore store = new ViewModelStore();
        java.util.List<com.example.androidmessageapp.feature.chat.data.ChatActions.Command> attempts =
                new java.util.ArrayList<>();
        com.example.androidmessageapp.feature.chat.data.ChatActions.Api api = (scope, command, callback) -> {
            attempts.add(command);
            callback.onFailure(new com.example.androidmessageapp.feature.chat.data.ChatFailure("TIMEOUT"));
            return com.example.androidmessageapp.feature.chat.data.Subscription.NONE;
        };
        try {
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
                demo.conversation.sendText("source", null);
                model[0] = new com.example.androidmessageapp.feature.chat.ui.ChatViewModel(demo.conversation);
                store.put("action", model[0]);
                model[0].performAction(api, com.example.androidmessageapp.feature.chat.data.ChatActions.command(
                        com.example.androidmessageapp.feature.chat.data.ChatActions.Kind.FORWARD,
                        demo.httpApi.messages().get(0), UUID.randomUUID().toString(), null));
            });
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
                assertNotNull(model[0].actionFailure().getValue());
                model[0].retryAction();
                assertEquals(2, attempts.size());
                assertSame(attempts.get(0), attempts.get(1));
                assertEquals(attempts.get(0).clientMessageId, attempts.get(1).clientMessageId);
                demo.repository.close();
            });
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
                assertNull(model[0].actionFailure().getValue());
                model[0].retryAction();
                assertEquals(2, attempts.size());
            });
        } finally {
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
                store.clear(); demo.close();
            });
        }
    }

    @Test public void downloadCommitsPrivatelyAndLogoutDeletesOutput() throws Exception {
        ChatDemo.Harness demo = ChatDemo.create(UUID.randomUUID().toString(), UUID.randomUUID().toString());
        com.example.androidmessageapp.feature.chat.ui.ChatViewModel[] model =
                new com.example.androidmessageapp.feature.chat.ui.ChatViewModel[1];
        Host[] host = new Host[1];
        ChatSurface[] surface = new ChatSurface[1];
        com.example.androidmessageapp.feature.chat.demo.ChatDemoNavigation navigation =
                new com.example.androidmessageapp.feature.chat.demo.ChatDemoNavigation();
        Runnable attach = () -> {
            ContextThemeWrapper context = new ContextThemeWrapper(
                    InstrumentationRegistry.getInstrumentation().getTargetContext(),
                    androidx.appcompat.R.style.Theme_AppCompat);
            surface[0] = ChatEntry.attachMain(context, new FrameLayout(context), demo.conversation.id,
                    host[0], host[0], demo.conversation, demo.realtime,
                    new ChatSurfaceSession.Visibility() {
                        @Override public void setVisible(String surfaceId, String room) { }
                        @Override public void remove(String surfaceId) { }
                    }, navigation);
        };
        java.io.File directory = new java.io.File(InstrumentationRegistry.getInstrumentation()
                .getTargetContext().getCacheDir(), "download-test-" + UUID.randomUUID());
        String id = UUID.randomUUID().toString();
        java.util.concurrent.atomic.AtomicReference<Thread> ioThread = new java.util.concurrent.atomic.AtomicReference<>();
        com.example.androidmessageapp.feature.chat.data.AttachmentApi api = new com.example.androidmessageapp.feature.chat.data.AttachmentApi() {
            @Override public com.example.androidmessageapp.feature.chat.data.Subscription upload(
                    com.example.androidmessageapp.feature.chat.data.SessionScope scope,
                    com.example.androidmessageapp.feature.chat.data.AttachmentModels.UploadRequest request,
                    com.example.androidmessageapp.feature.chat.data.AttachmentTransfer.Source source,
                    ProgressCallback progress,
                    com.example.androidmessageapp.feature.chat.data.ChatApi.Callback<com.example.androidmessageapp.feature.chat.data.AttachmentModels.Metadata> callback) {
                throw new AssertionError("Download must not upload");
            }
            @Override public com.example.androidmessageapp.feature.chat.data.Subscription download(
                    com.example.androidmessageapp.feature.chat.data.SessionScope scope, String attachment,
                    com.example.androidmessageapp.feature.chat.data.AttachmentTransfer.Destination destination,
                    ProgressCallback progress,
                    com.example.androidmessageapp.feature.chat.data.ChatApi.Callback<com.example.androidmessageapp.feature.chat.data.AttachmentModels.DownloadResult> callback) {
                ioThread.set(Thread.currentThread());
                try (java.io.OutputStream output = destination.open()) { output.write(new byte[] {1, 2, 3}); }
                catch (java.io.IOException exception) { throw new AssertionError(exception); }
                callback.onSuccess(new com.example.androidmessageapp.feature.chat.data.AttachmentModels.DownloadResult(
                        new com.example.androidmessageapp.feature.chat.data.AttachmentModels.Metadata(id,
                                com.example.androidmessageapp.feature.chat.model.ChatMessage.Purpose.CHAT,
                                "sample.txt", "text/plain", 3, java.time.Instant.now())));
                return com.example.androidmessageapp.feature.chat.data.Subscription.NONE;
            }
        };
        try {
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
                model[0] = new com.example.androidmessageapp.feature.chat.ui.ChatViewModel(demo.conversation);
                host[0] = new Host();
                host[0].lifecycle.setCurrentState(Lifecycle.State.STARTED);
                host[0].models.put("chat:" + demo.conversation.id + ":session:"
                        + demo.conversation.sessionGeneration(), model[0]);
                attach.run();
                model[0].downloadAttachment(directory, id, api);
            });
            java.util.concurrent.atomic.AtomicBoolean complete = new java.util.concurrent.atomic.AtomicBoolean();
            long deadline = android.os.SystemClock.uptimeMillis() + 5000;
            while (!complete.get() && android.os.SystemClock.uptimeMillis() < deadline) {
                InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
                    com.example.androidmessageapp.feature.chat.ui.ChatViewModel.TransferState state = model[0].transferState().getValue();
                    complete.set(state != null && !state.running && state.failure == null && state.percent == 100);
                });
                if (!complete.get()) Thread.sleep(20);
            }
            assertTrue("Download must finish", complete.get());
            assertNotSame(android.os.Looper.getMainLooper().getThread(), ioThread.get());
            java.io.File[] files = directory.listFiles();
            assertNotNull(files);
            assertEquals(1, files.length);
            assertEquals(3, files[0].length());
            assertFalse(files[0].getName().endsWith(".part"));
            java.io.File canonicalOutput = files[0].getCanonicalFile();
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
                assertTrue(navigation.openedAttachments.isEmpty());
                assertEquals(canonicalOutput, model[0].completedDownload());
                assertEquals(id, model[0].completedDownloadMetadata().id);
                android.view.View status = surface[0].view().findViewById(R.id.chat_status);
                assertEquals(surface[0].view().getContext().getString(R.string.chat_open_download),
                        ((android.widget.TextView) status).getText().toString());
                assertTrue(status.performClick());
                assertEquals(java.util.Collections.singletonList(id), navigation.openedAttachments);
                android.view.View oldStatus = status;
                surface[0].close();
                assertFalse("Closed surface must detach open callback", oldStatus.performClick());
                attach.run();
                assertEquals("Rebinding must not replay open", 1, navigation.openedAttachments.size());
                assertTrue(surface[0].view().findViewById(R.id.chat_status).performClick());
                assertEquals(java.util.Arrays.asList(id, id), navigation.openedAttachments);
            });
            InstrumentationRegistry.getInstrumentation().runOnMainSync(demo.repository::close);
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
                assertNull(model[0].completedDownload());
                assertNull(model[0].completedDownloadMetadata());
                surface[0].view().findViewById(R.id.chat_status).performClick();
                assertEquals("Logout must prevent opening prior output", 2, navigation.openedAttachments.size());
            });
            deadline = android.os.SystemClock.uptimeMillis() + 5000;
            while (files[0].exists() && android.os.SystemClock.uptimeMillis() < deadline) Thread.sleep(20);
            assertFalse("Logout must delete private output", files[0].exists());
        } finally {
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
                if (surface[0] != null) surface[0].close();
                if (host[0] != null) host[0].models.clear();
                demo.close();
            });
            directory.delete();
        }
    }

    @Test public void invalidUploadFailsSafelyAndCancellationClearsState() throws Exception {
        ChatDemo.Harness demo = ChatDemo.create(UUID.randomUUID().toString(), UUID.randomUUID().toString());
        com.example.androidmessageapp.feature.chat.ui.ChatViewModel[] model =
                new com.example.androidmessageapp.feature.chat.ui.ChatViewModel[1];
        ViewModelStore store = new ViewModelStore();
        try {
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
                model[0] = new com.example.androidmessageapp.feature.chat.ui.ChatViewModel(demo.conversation);
                store.put("upload-test", model[0]);
                model[0].uploadAttachment(InstrumentationRegistry.getInstrumentation()
                        .getTargetContext().getContentResolver(), android.net.Uri.parse("file:///invalid"),
                        null, demo.conversation.id, "caption", null);
            });
            java.util.concurrent.atomic.AtomicBoolean failed = new java.util.concurrent.atomic.AtomicBoolean();
            long deadline = android.os.SystemClock.uptimeMillis() + 5000;
            while (!failed.get() && android.os.SystemClock.uptimeMillis() < deadline) {
                InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
                    com.example.androidmessageapp.feature.chat.ui.ChatViewModel.TransferState state =
                            model[0].transferState().getValue();
                    failed.set(state != null && state.failure != null);
                });
                if (!failed.get()) Thread.sleep(20);
            }
            assertTrue("Invalid URI must terminate with a safe failure", failed.get());
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
                assertEquals("INVALID_CONTENT", model[0].transferState().getValue().failure.code);
                model[0].cancelTransfer();
                assertNull(model[0].transferState().getValue());
                assertTrue(demo.httpApi.messages().isEmpty());
            });
        } finally {
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
                store.clear(); demo.close();
            });
        }
    }

    @Test public void sharedContractRecreatesOneHostWithoutClosingOtherSurface() {
        ChatDemo.Harness demo = ChatDemo.create(UUID.randomUUID().toString(), UUID.randomUUID().toString());
        Host[] hosts = {new Host(), new Host()};
        Set<String> visible = new HashSet<>();
        com.example.androidmessageapp.core.contracts.ChatSurfaceFactory.ChatSurface[] surfaces =
                new com.example.androidmessageapp.core.contracts.ChatSurfaceFactory.ChatSurface[2];
        try {
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
                ContextThemeWrapper context = new ContextThemeWrapper(
                        InstrumentationRegistry.getInstrumentation().getTargetContext(),
                        androidx.appcompat.R.style.Theme_AppCompat);
                com.example.androidmessageapp.core.contracts.ChatSurfaceFactory factory =
                        new com.example.androidmessageapp.feature.chat.ui.HostedChatSurfaceFactory(
                                id -> new com.example.androidmessageapp.feature.chat.ui.HostedChatSurfaceFactory.Binding(
                                        demo.conversation, demo.realtime, null),
                                new ChatSurfaceSession.Visibility() {
                                    @Override public void setVisible(String surface, String room) { visible.add(surface); }
                                    @Override public void remove(String surface) { visible.remove(surface); }
                                }, ignored -> null);
                demo.startRealtime();
                for (Host host : hosts) host.lifecycle.setCurrentState(Lifecycle.State.STARTED);
                surfaces[0] = factory.create(context, demo.conversation.id,
                        com.example.androidmessageapp.core.contracts.ChatSurfaceFactory.Host.MAIN, hosts[0], hosts[0]);
                surfaces[1] = factory.create(context, demo.conversation.id,
                        com.example.androidmessageapp.core.contracts.ChatSurfaceFactory.Host.BUBBLE, hosts[1], hosts[1]);
                assertEquals(2, visible.size());
                assertNull(surfaces[0].view().getParent());
                ((EditText) surfaces[0].view().findViewById(R.id.chat_message_input)).setText("retained draft");
                hosts[0].lifecycle.setCurrentState(Lifecycle.State.DESTROYED);
                assertEquals(1, visible.size());
                Host replacement = new Host();
                replacement.lifecycle.setCurrentState(Lifecycle.State.STARTED);
                surfaces[0] = factory.create(context, demo.conversation.id,
                        com.example.androidmessageapp.core.contracts.ChatSurfaceFactory.Host.MAIN, replacement, hosts[0]);
                assertEquals("retained draft", ((EditText) surfaces[0].view()
                        .findViewById(R.id.chat_message_input)).getText().toString());
                assertEquals(2, visible.size());
                surfaces[0].close(); surfaces[0].close();
                assertEquals(1, visible.size());
                EditText input = surfaces[1].view().findViewById(R.id.chat_message_input);
                input.setText("bubble survives recreation");
                surfaces[1].view().findViewById(R.id.chat_send).performClick();
                assertEquals(1, demo.httpApi.messages().size());
                demo.repository.close();
            });
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
                assertTrue(visible.isEmpty());
                assertFalse(surfaces[1].view().findViewById(R.id.chat_message_input).isEnabled());
            });
        } finally {
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
                for (com.example.androidmessageapp.core.contracts.ChatSurfaceFactory.ChatSurface surface : surfaces)
                    if (surface != null) surface.close();
                for (Host host : hosts) host.models.clear();
                demo.close();
            });
        }
    }

    @Test public void bothSurfacesSendClearOnLogoutAndReleaseLifecycleLeases() {
        final ChatDemo.Harness demo = ChatDemo.create(UUID.randomUUID().toString(),
                UUID.randomUUID().toString());
        final Host[] host = new Host[1];
        final ChatSurface[] surfaces = new ChatSurface[2];
        final Set<String> visible = new HashSet<>();
        try {
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
                host[0] = new Host();
                host[0].lifecycle.setCurrentState(Lifecycle.State.CREATED);
                ContextThemeWrapper context = new ContextThemeWrapper(
                        InstrumentationRegistry.getInstrumentation().getTargetContext(),
                        androidx.appcompat.R.style.Theme_AppCompat);
                ChatSurfaceSession.Visibility tracker = new ChatSurfaceSession.Visibility() {
                    @Override public void setVisible(String surface, String room) { visible.add(surface); }
                    @Override public void remove(String surface) { visible.remove(surface); }
                };
                demo.startRealtime();
                surfaces[0] = ChatEntry.attachMain(context, new FrameLayout(context),
                        demo.conversation.id, host[0], host[0], demo.conversation,
                        demo.realtime, tracker, null);
                surfaces[1] = ChatEntry.attachBubble(context, new FrameLayout(context),
                        demo.conversation.id, host[0], host[0], demo.conversation,
                        demo.realtime, tracker, null);
                host[0].lifecycle.setCurrentState(Lifecycle.State.STARTED);
                assertEquals(2, visible.size());
                EditText input = surfaces[0].view().findViewById(R.id.chat_message_input);
                input.setText("instrumented fake message");
                surfaces[0].view().findViewById(R.id.chat_send).performClick();
                assertEquals(1, demo.httpApi.messages().size());
                assertEquals("", input.getText().toString());
                demo.repository.close();
            });
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
                for (ChatSurface surface : surfaces) {
                    EditText input = surface.view().findViewById(R.id.chat_message_input);
                    assertEquals("", input.getText().toString());
                    assertFalse(input.isEnabled());
                }
                assertTrue(visible.isEmpty());
                host[0].lifecycle.setCurrentState(Lifecycle.State.DESTROYED);
                for (ChatSurface surface : surfaces) assertNull(surface.view().getParent());
            });
        } finally {
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
                for (ChatSurface surface : surfaces) if (surface != null) surface.close();
                if (host[0] != null) host[0].models.clear();
                demo.close();
            });
        }
    }
}
