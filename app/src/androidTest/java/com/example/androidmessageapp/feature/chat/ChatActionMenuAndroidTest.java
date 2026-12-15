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
import com.example.androidmessageapp.feature.chat.model.*;
import com.example.androidmessageapp.feature.chat.ui.*;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.Test;
import static org.junit.Assert.*;

/**
 * Verifies action-retry UI controls: status text, click-to-retry, immutable command identity
 * and ACCESS_DENIED gating. Actions are injected via ViewModel because PopupMenu dismissal
 * requires Espresso/UIAutomator; the goal is the View/LiveData binding path.
 */
public class ChatActionMenuAndroidTest {
    private static final class Host implements LifecycleOwner, ViewModelStoreOwner {
        final LifecycleRegistry lifecycle = new LifecycleRegistry(this);
        final ViewModelStore models = new ViewModelStore();
        @Override public Lifecycle getLifecycle() { return lifecycle; }
        @Override public ViewModelStore getViewModelStore() { return models; }
    }

    private static void main(Runnable action) {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(action);
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
    }

    private static ChatFeatureApi failingApi(String code, List<ChatActions.Command> log) {
        return new ChatFeatureApi() {
            @Override public Subscription execute(SessionScope scope, ChatActions.Command command,
                    ChatApi.Callback<ChatMessage> callback) {
                log.add(command);
                callback.onFailure(new ChatFailure(code));
                return Subscription.NONE;
            }
            @Override public Subscription sendFile(SessionScope scope, String id,
                    SendFileRequest request, ChatApi.Callback<ChatMessage> callback) {
                throw new AssertionError("Unexpected sendFile");
            }
            @Override public Subscription upload(SessionScope scope,
                    AttachmentModels.UploadRequest request, AttachmentTransfer.Source source,
                    AttachmentApi.ProgressCallback progress,
                    ChatApi.Callback<AttachmentModels.Metadata> callback) {
                throw new AssertionError("Unexpected upload");
            }
            @Override public Subscription download(SessionScope scope, String id,
                    AttachmentTransfer.Destination destination,
                    AttachmentApi.ProgressCallback progress,
                    ChatApi.Callback<AttachmentModels.DownloadResult> callback) {
                throw new AssertionError("Unexpected download");
            }
        };
    }

    private ChatSurface attach(Host host, ChatViewModel model, ChatDemo.Harness demo,
            ChatFeatureApi features, ChatDemoNavigation navigation) {
        ContextThemeWrapper context = new ContextThemeWrapper(
                InstrumentationRegistry.getInstrumentation().getTargetContext(),
                androidx.appcompat.R.style.Theme_AppCompat);
        demo.startRealtime();
        return ChatEntry.attach(context, new FrameLayout(context), demo.conversation.id,
                ChatSurfaceSession.Host.MAIN, host, host, demo.conversation, demo.realtime,
                new ChatSurfaceSession.Visibility() {
                    @Override public void setVisible(String id, String room) { }
                    @Override public void remove(String id) { }
                }, navigation, features);
    }

    @Test public void accessDeniedDisablesRetryClickAndVmRetry() {
        ChatDemo.Harness demo = ChatDemo.create(UUID.randomUUID().toString(), UUID.randomUUID().toString());
        Host[] host = new Host[1]; ChatSurface[] surface = new ChatSurface[1];
        ChatViewModel[] model = new ChatViewModel[1];
        List<ChatActions.Command> attempts = new ArrayList<>();
        ChatFeatureApi features = failingApi("ACCESS_DENIED", attempts);
        try {
            main(() -> {
                host[0] = new Host();
                host[0].lifecycle.setCurrentState(Lifecycle.State.STARTED);
                model[0] = new ChatViewModel(demo.conversation);
                host[0].models.put("chat:" + demo.conversation.id + ":session:"
                        + demo.conversation.sessionGeneration(), model[0]);
                surface[0] = attach(host[0], model[0], demo, features, null);
                demo.conversation.sendText("hello", null);
            });
            main(() -> model[0].performAction(features, ChatActions.command(
                    ChatActions.Kind.PIN, demo.httpApi.messages().get(0), null, null)));
            main(() -> {
                assertEquals(1, attempts.size());
                TextView status = (TextView) surface[0].view().findViewById(R.id.chat_status);
                // An action-level denial is not a revocation of membership.
                assertTrue(demo.conversation.snapshot().active);
                assertEquals(surface[0].view().getContext().getString(R.string.chat_action_denied),
                        status.getText().toString());
                assertFalse("Non-retryable click must do nothing", status.performClick());
                model[0].retryAction();
            });
            main(() -> assertEquals("ACCESS_DENIED must not retry", 1, attempts.size()));
        } finally {
            main(() -> {
                if (surface[0] != null) surface[0].close();
                if (host[0] != null) host[0].models.clear();
                demo.close();
            });
        }
    }

    @Test public void logoutClearsActionFailureAndStatusControl() {
        ChatDemo.Harness demo = ChatDemo.create(UUID.randomUUID().toString(), UUID.randomUUID().toString());
        Host[] host = new Host[1]; ChatSurface[] surface = new ChatSurface[1];
        ChatViewModel[] model = new ChatViewModel[1];
        List<ChatActions.Command> attempts = new ArrayList<>();
        ChatFeatureApi features = failingApi("TIMEOUT", attempts);
        try {
            main(() -> {
                host[0] = new Host();
                host[0].lifecycle.setCurrentState(Lifecycle.State.STARTED);
                model[0] = new ChatViewModel(demo.conversation);
                host[0].models.put("chat:" + demo.conversation.id + ":session:"
                        + demo.conversation.sessionGeneration(), model[0]);
                surface[0] = attach(host[0], model[0], demo, features, null);
                demo.conversation.sendText("hello", null);
            });
            main(() -> model[0].performAction(features, ChatActions.command(
                    ChatActions.Kind.RECALL, demo.httpApi.messages().get(0), null, null)));
            main(() -> {
                assertEquals(surface[0].view().getContext().getString(R.string.chat_action_retry),
                        ((TextView) surface[0].view().findViewById(R.id.chat_status)).getText().toString());
                assertNotNull(model[0].actionFailure().getValue());
                demo.repository.close();
            });
            main(() -> {
                assertNull("Logout must clear actionFailure", model[0].actionFailure().getValue());
                assertEquals(surface[0].view().getContext().getString(R.string.chat_session_ended),
                        ((TextView) surface[0].view().findViewById(R.id.chat_status)).getText().toString());
                assertFalse(surface[0].view().findViewById(R.id.chat_message_input).isEnabled());
                model[0].retryAction();
            });
            main(() -> assertEquals("No retry after logout", 1, attempts.size()));
        } finally {
            main(() -> {
                if (surface[0] != null) surface[0].close();
                if (host[0] != null) host[0].models.clear();
                demo.close();
            });
        }
    }

    @Test public void recallRetryShowsStatusAndRetainsImmutableCommand() {
        ChatDemo.Harness demo = ChatDemo.create(UUID.randomUUID().toString(), UUID.randomUUID().toString());
        Host[] host = new Host[1]; ChatSurface[] surface = new ChatSurface[1];
        ChatViewModel[] model = new ChatViewModel[1];
        List<ChatActions.Command> attempts = new ArrayList<>();
        ChatFeatureApi features = failingApi("TIMEOUT", attempts);
        try {
            main(() -> {
                host[0] = new Host();
                host[0].lifecycle.setCurrentState(Lifecycle.State.STARTED);
                model[0] = new ChatViewModel(demo.conversation);
                host[0].models.put("chat:" + demo.conversation.id + ":session:"
                        + demo.conversation.sessionGeneration(), model[0]);
                surface[0] = attach(host[0], model[0], demo, features, new ChatDemoNavigation());
                demo.conversation.sendText("hello", null);
                demo.socket.disconnect();
            });
            main(() -> model[0].performAction(features, ChatActions.command(
                    ChatActions.Kind.RECALL, demo.httpApi.messages().get(0), null, null)));
            main(() -> {
                assertEquals(1, attempts.size());
                TextView status = (TextView) surface[0].view().findViewById(R.id.chat_status);
                assertEquals(surface[0].view().getContext().getString(R.string.chat_action_retry),
                        status.getText().toString());
                assertEquals(View.VISIBLE, status.getVisibility());
                assertEquals(View.VISIBLE, surface[0].view().findViewById(R.id.chat_sync_status).getVisibility());
                assertTrue("Status click must trigger retry", status.performClick());
            });
            main(() -> {
                assertEquals(2, attempts.size());
                assertSame("Retry must reuse immutable command", attempts.get(0), attempts.get(1));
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

