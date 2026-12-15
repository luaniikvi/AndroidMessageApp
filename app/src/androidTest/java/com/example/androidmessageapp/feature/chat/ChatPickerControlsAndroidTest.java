package com.example.androidmessageapp.feature.chat;

import android.net.Uri;
import android.view.ContextThemeWrapper;
import android.widget.FrameLayout;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.LifecycleOwner;
import androidx.lifecycle.LifecycleRegistry;
import androidx.lifecycle.ViewModelStore;
import androidx.lifecycle.ViewModelStoreOwner;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.androidmessageapp.R;
import com.example.androidmessageapp.feature.chat.data.*;
import com.example.androidmessageapp.feature.chat.model.*;
import com.example.androidmessageapp.feature.chat.data.AttachmentModels;
import com.example.androidmessageapp.feature.chat.demo.ChatDemo;
import com.example.androidmessageapp.feature.chat.ui.*;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import org.junit.Test;
import static org.junit.Assert.*;

/** Deliberately delivers callbacks even after cancellation, as a racing host could. */
public class ChatPickerControlsAndroidTest {
    private static final class Host implements LifecycleOwner, ViewModelStoreOwner {
        final LifecycleRegistry lifecycle = new LifecycleRegistry(this);
        final ViewModelStore models = new ViewModelStore();
        @Override public Lifecycle getLifecycle() { return lifecycle; }
        @Override public ViewModelStore getViewModelStore() { return models; }
    }
    private static final class Navigation implements ChatNavigation {
        final List<Consumer<String>> callbacks = new ArrayList<>();
        final List<Boolean> cancelled = new ArrayList<>();
        final List<String> selected = new ArrayList<>();
        final List<Consumer<Uri>> files = new ArrayList<>();
        final List<Boolean> filesCancelled = new ArrayList<>();
        @Override public Subscription pickConversation(String id, Consumer<String> result) {
            int index = callbacks.size();
            callbacks.add(result); cancelled.add(false);
            return () -> cancelled.set(index, true);
        }
        @Override public void conversationPicked(String id, String conversation) { selected.add(conversation); }
        @Override public void openGroup(String id) { }
        @Override public void openPoll(String id) { }
        @Override public void startCall(String id, CallMode mode) { }
        @Override public Subscription pickAttachment(String id, Consumer<Uri> result) {
            int index = files.size();
            files.add(result); filesCancelled.add(false);
            return () -> filesCancelled.set(index, true);
        }
        @Override public void openAttachment(File file, AttachmentModels.Metadata metadata) { }
    }
    private static void main(Runnable action) {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(action);
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
    }
    /** Invalid stale URI would create failure state if it crossed the picker identity guard. */
    @Test public void attachmentPickerReplacementCloseAndLogoutDoNotStartTransfers() {
        ChatDemo.Harness demo = ChatDemo.create(UUID.randomUUID().toString(), UUID.randomUUID().toString());
        Host[] host = new Host[1];
        ChatSurface[] surface = new ChatSurface[1];
        ChatViewModel[] model = new ChatViewModel[1];
        Navigation navigation = new Navigation();
        ChatFeatureApi features = new ChatFeatureApi() {
            @Override public Subscription execute(SessionScope scope, ChatActions.Command command,
                    ChatApi.Callback<ChatMessage> callback) { throw new AssertionError("Unexpected action"); }
            @Override public Subscription sendFile(SessionScope scope, String id, SendFileRequest request,
                    ChatApi.Callback<ChatMessage> callback) { throw new AssertionError("Unexpected send"); }
            @Override public Subscription upload(SessionScope scope, AttachmentModels.UploadRequest request,
                    AttachmentTransfer.Source source, ProgressCallback progress,
                    ChatApi.Callback<AttachmentModels.Metadata> callback) { throw new AssertionError("Unexpected upload"); }
            @Override public Subscription download(SessionScope scope, String id,
                    AttachmentTransfer.Destination destination, ProgressCallback progress,
                    ChatApi.Callback<AttachmentModels.DownloadResult> callback) { throw new AssertionError("Unexpected download"); }
        };
        Runnable attach = () -> {
            ContextThemeWrapper context = new ContextThemeWrapper(
                    InstrumentationRegistry.getInstrumentation().getTargetContext(),
                    androidx.appcompat.R.style.Theme_AppCompat);
            surface[0] = ChatEntry.attach(context, new FrameLayout(context), demo.conversation.id,
                    ChatSurfaceSession.Host.MAIN, host[0], host[0], demo.conversation, demo.realtime,
                    new ChatSurfaceSession.Visibility() {
                        @Override public void setVisible(String id, String room) { }
                        @Override public void remove(String id) { }
                    }, navigation, features);
        };
        Uri invalid = Uri.parse("file:///rejected-stale-selection");
        try {
            main(() -> {
                host[0] = new Host();
                host[0].lifecycle.setCurrentState(Lifecycle.State.STARTED);
                model[0] = new ChatViewModel(demo.conversation);
                host[0].models.put("chat:" + demo.conversation.id + ":session:"
                        + demo.conversation.sessionGeneration(), model[0]);
                attach.run();
                surface[0].view().findViewById(R.id.chat_attach).performClick();
                surface[0].view().findViewById(R.id.chat_attach).performClick();
                assertEquals(2, navigation.files.size());
                assertTrue(navigation.filesCancelled.get(0));
                navigation.files.get(0).accept(invalid);
            });
            main(() -> {
                assertNull(model[0].transferState().getValue());
                assertFalse(navigation.filesCancelled.get(1));
                navigation.files.get(1).accept(null); // User cancels current selection.
                navigation.files.get(1).accept(invalid); // Duplicate result is ignored.
            });
            main(() -> {
                assertNull(model[0].transferState().getValue());
                assertTrue(navigation.filesCancelled.get(1));
                surface[0].view().findViewById(R.id.chat_attach).performClick();
                surface[0].close();
                navigation.files.get(2).accept(invalid);
                attach.run();
                surface[0].view().findViewById(R.id.chat_attach).performClick();
                demo.repository.close();
            });
            main(() -> navigation.files.get(3).accept(invalid));
            main(() -> {
                assertTrue(navigation.filesCancelled.get(2));
                assertTrue(navigation.filesCancelled.get(3));
                assertNull(model[0].transferState().getValue());
            });
        } finally {
            main(() -> {
                if (surface[0] != null) surface[0].close();
                if (host[0] != null) host[0].models.clear();
                demo.close();
            });
        }
    }

    @Test public void pickerReplacementCloseAndLogoutRejectLateResults() {
        ChatDemo.Harness demo = ChatDemo.create(UUID.randomUUID().toString(), UUID.randomUUID().toString());
        Host[] host = new Host[1];
        ChatSurface[] surface = new ChatSurface[1];
        Navigation navigation = new Navigation();
        Runnable attach = () -> {
            ContextThemeWrapper context = new ContextThemeWrapper(
                    InstrumentationRegistry.getInstrumentation().getTargetContext(),
                    androidx.appcompat.R.style.Theme_AppCompat);
            surface[0] = ChatEntry.attachMain(context, new FrameLayout(context), demo.conversation.id,
                    host[0], host[0], demo.conversation, demo.realtime,
                    new ChatSurfaceSession.Visibility() {
                        @Override public void setVisible(String id, String room) { }
                        @Override public void remove(String id) { }
                    }, navigation);
        };
        try {
            main(() -> {
                host[0] = new Host();
                host[0].lifecycle.setCurrentState(Lifecycle.State.STARTED);
                attach.run();
                surface[0].view().findViewById(R.id.chat_picker).performClick();
                surface[0].view().findViewById(R.id.chat_picker).performClick();
                assertEquals(2, navigation.callbacks.size());
                assertTrue(navigation.cancelled.get(0));
                navigation.callbacks.get(0).accept("stale");
            });
            main(() -> {
                assertTrue(navigation.selected.isEmpty());
                assertFalse("Stale callback must not cancel current request", navigation.cancelled.get(1));
                navigation.callbacks.get(1).accept("current");
                navigation.callbacks.get(1).accept("duplicate");
            });
            main(() -> {
                assertEquals(java.util.Collections.singletonList("current"), navigation.selected);
                assertTrue(navigation.cancelled.get(1));
                surface[0].view().findViewById(R.id.chat_picker).performClick();
                surface[0].close();
                assertTrue(navigation.cancelled.get(2));
                navigation.callbacks.get(2).accept("closed");
                attach.run();
                surface[0].view().findViewById(R.id.chat_picker).performClick();
                demo.repository.close();
            });
            main(() -> navigation.callbacks.get(3).accept("logged-out"));
            main(() -> {
                assertTrue(navigation.cancelled.get(3));
                assertEquals(java.util.Collections.singletonList("current"), navigation.selected);
            });
        } finally {
            main(() -> {
                if (surface[0] != null) surface[0].close();
                if (host[0] != null) host[0].models.clear();
                demo.close();
            });
        }
    }
}
