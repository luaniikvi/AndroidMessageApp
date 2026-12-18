package com.example.androidmessageapp.feature.chat;

import android.content.Intent;
import android.widget.FrameLayout;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.androidmessageapp.R;
import com.example.androidmessageapp.feature.chat.data.*;
import com.example.androidmessageapp.feature.chat.demo.ChatDemo;
import com.example.androidmessageapp.feature.chat.ui.*;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.Test;
import static org.junit.Assert.*;
import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.action.ViewActions.longClick;
import static androidx.test.espresso.matcher.ViewMatchers.withId;
import static org.hamcrest.Matchers.allOf;
import static androidx.test.espresso.matcher.ViewMatchers.withText;

/** Popup interaction in a real Window; transport failures are deterministic fakes. */
public class ChatActionPopupAndroidTest {
    private static void awaitStatus(ActivityScenario<HostActivity> scenario, int expected) {
        long deadline = android.os.SystemClock.uptimeMillis() + 5000;
        boolean[] ready = {false};
        do {
            scenario.onActivity(activity -> {
                android.widget.TextView status = activity.findViewById(R.id.chat_status);
                ready[0] = status.isShown() && activity.getString(expected).contentEquals(status.getText());
            });
            if (ready[0]) return;
            android.os.SystemClock.sleep(25);
        } while (android.os.SystemClock.uptimeMillis() < deadline);
        fail("Chat action did not publish the expected status: " + expected);
    }

    @Test public void pinPopupAndStatusRetryKeepCommandAndRespectDeniedFailure() {
        ChatDemo.Harness demo = ChatDemo.create(UUID.randomUUID().toString(), UUID.randomUUID().toString());
        List<ChatActions.Command> commands = new ArrayList<>();
        ChatFeatureApi features = (ChatFeatureApi) Proxy.newProxyInstance(
                ChatFeatureApi.class.getClassLoader(), new Class<?>[] { ChatFeatureApi.class },
                (proxy, method, args) -> {
                    if (!method.getName().equals("execute"))
                        throw new AssertionError("Unexpected feature call: " + method.getName());
                    commands.add((ChatActions.Command) args[1]);
                    @SuppressWarnings("unchecked")
                    ChatApi.Callback<com.example.androidmessageapp.feature.chat.model.ChatMessage> callback =
                            (ChatApi.Callback<com.example.androidmessageapp.feature.chat.model.ChatMessage>) args[2];
                    callback.onFailure(new ChatFailure(commands.size() == 1 ? "TIMEOUT" : "ACCESS_DENIED"));
                    return Subscription.NONE;
                });
        ActivityScenario<HostActivity> scenario = ActivityScenario.launch(new Intent(
                InstrumentationRegistry.getInstrumentation().getTargetContext(), HostActivity.class));
        ChatSurface[] surface = new ChatSurface[1];
        RecyclerView[] list = new RecyclerView[1];
        try {
            demo.startRealtime();
            scenario.onActivity(activity -> {
                demo.conversation.sendText("Popup action test", null);
                FrameLayout container = new FrameLayout(activity);
                activity.setContentView(container);
                surface[0] = ChatEntry.attach(new android.view.ContextThemeWrapper(activity, androidx.appcompat.R.style.Theme_AppCompat), container, demo.conversation.id,
                        ChatSurfaceSession.Host.MAIN, activity, activity, demo.conversation,
                        demo.realtime, new ChatSurfaceSession.Visibility() {
                            @Override public void setVisible(String id, String room) { }
                            @Override public void remove(String id) { }
                        }, null, features);
                list[0] = surface[0].view().findViewById(R.id.chat_messages);
            });
            long deadline = android.os.SystemClock.uptimeMillis() + 5000;
            boolean[] ready = { false };
            do {
                InstrumentationRegistry.getInstrumentation().waitForIdleSync();
                scenario.onActivity(activity -> ready[0] = list[0].findViewHolderForAdapterPosition(0) != null);
                if (ready[0]) break;
                android.os.SystemClock.sleep(20);
            } while (android.os.SystemClock.uptimeMillis() < deadline);
            assertTrue("Message row did not appear", ready[0]);
            scenario.onActivity(activity -> assertTrue(list[0].findViewHolderForAdapterPosition(0)
                    .itemView.performLongClick()));
            onView(withText(R.string.chat_pin)).inRoot(androidx.test.espresso.matcher.RootMatchers.isDialog()).perform(click());
            awaitStatus(scenario, R.string.chat_action_retry);
            scenario.onActivity(activity -> {
                assertEquals(1, commands.size());
                assertEquals(ChatActions.Kind.PIN, commands.get(0).kind);
            });
            onView(withText(R.string.chat_action_retry)).perform(click());
            awaitStatus(scenario, R.string.chat_action_denied);
            scenario.onActivity(activity -> {
                assertEquals(2, commands.size());
                assertSame(commands.get(0), commands.get(1));
                assertTrue(demo.conversation.snapshot().active);
                assertEquals(activity.getString(R.string.chat_action_denied),
                        ((android.widget.TextView) surface[0].view().findViewById(R.id.chat_status))
                                .getText().toString());
                assertFalse(surface[0].view().findViewById(R.id.chat_status).performClick());
                assertEquals(2, commands.size());
            });
        } finally {
            scenario.onActivity(activity -> { if (surface[0] != null) surface[0].close(); demo.close(); });
            scenario.close();
        }
    }
    @Test public void downloadPopupStartsSelectedAttachmentAndCanCancel() throws Exception {
        ChatDemo.Harness demo = ChatDemo.create(UUID.randomUUID().toString(), UUID.randomUUID().toString());
        String attachmentId = UUID.randomUUID().toString();
        java.util.concurrent.LinkedBlockingQueue<String> downloads = new java.util.concurrent.LinkedBlockingQueue<>();
        java.util.concurrent.atomic.AtomicBoolean cancelled = new java.util.concurrent.atomic.AtomicBoolean();
        ChatFeatureApi features = (ChatFeatureApi) Proxy.newProxyInstance(
                ChatFeatureApi.class.getClassLoader(), new Class<?>[] { ChatFeatureApi.class },
                (proxy, method, args) -> {
                    if (!method.getName().equals("download"))
                        throw new AssertionError("Unexpected feature call: " + method.getName());
                    assertNotSame(android.os.Looper.getMainLooper(), android.os.Looper.myLooper());
                    downloads.add((String) args[1]);
                    return (Subscription) () -> cancelled.set(true);
                });
        ActivityScenario<HostActivity> scenario = ActivityScenario.launch(new Intent(
                InstrumentationRegistry.getInstrumentation().getTargetContext(), HostActivity.class));
        ChatSurface[] surface = new ChatSurface[1];
        RecyclerView[] list = new RecyclerView[1];
        try {
            scenario.onActivity(activity -> {
                com.example.androidmessageapp.feature.chat.model.ChatMessage message =
                        new com.example.androidmessageapp.feature.chat.model.ChatMessage(
                            UUID.randomUUID().toString(), UUID.randomUUID().toString(), demo.conversation.id,
                            demo.session.userId, 1,
                            com.example.androidmessageapp.feature.chat.model.ChatMessage.Type.FILE, null,
                            java.util.Collections.singletonList(new com.example.androidmessageapp.feature.chat.model.ChatMessage.Attachment(
                                attachmentId, com.example.androidmessageapp.feature.chat.model.ChatMessage.Purpose.CHAT,
                                "popup.txt", "text/plain", 3, java.time.Instant.now())),
                            null, null, false, false, java.util.Collections.emptyList(), false,
                            new com.example.androidmessageapp.feature.chat.model.ChatMessage.ReceiptCounts(1, 0, 0),
                            java.time.Instant.now(), 1);
                demo.conversation.acceptRemote(message);
                FrameLayout container = new FrameLayout(activity);
                activity.setContentView(container);
                surface[0] = ChatEntry.attach(new android.view.ContextThemeWrapper(activity, androidx.appcompat.R.style.Theme_AppCompat), container, demo.conversation.id,
                        ChatSurfaceSession.Host.MAIN, activity, activity, demo.conversation,
                        demo.realtime, new ChatSurfaceSession.Visibility() {
                            @Override public void setVisible(String id, String room) { }
                            @Override public void remove(String id) { }
                        }, null, features);
                list[0] = surface[0].view().findViewById(R.id.chat_messages);
            });
            long deadline = android.os.SystemClock.uptimeMillis() + 5000;
            boolean[] ready = { false };
            do {
                InstrumentationRegistry.getInstrumentation().waitForIdleSync();
                scenario.onActivity(activity -> ready[0] = list[0].findViewHolderForAdapterPosition(0) != null);
                if (ready[0]) break;
                android.os.SystemClock.sleep(20);
            } while (android.os.SystemClock.uptimeMillis() < deadline);
            assertTrue("File row did not appear", ready[0]);
            onView(allOf(withId(R.id.chat_message_text), withText(org.hamcrest.Matchers.containsString("popup.txt"))))
                    .perform(longClick());
            String label = InstrumentationRegistry.getInstrumentation().getTargetContext()
                    .getString(R.string.chat_download, "popup.txt");
            onView(withText(label)).inRoot(androidx.test.espresso.matcher.RootMatchers.isDialog()).perform(click());
            assertEquals(attachmentId, downloads.poll(5, java.util.concurrent.TimeUnit.SECONDS));
            onView(androidx.test.espresso.matcher.ViewMatchers.withId(R.id.chat_cancel_transfer)).perform(click());
            scenario.onActivity(activity -> assertTrue("Cancel closes download subscription", cancelled.get()));
            assertTrue("Only one download requested", downloads.isEmpty());
        } finally {
            scenario.onActivity(activity -> { if (surface[0] != null) surface[0].close(); demo.close(); });
            scenario.close();
        }
    }

}
