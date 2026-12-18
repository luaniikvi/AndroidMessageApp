package com.example.androidmessageapp.feature.chat;

import android.widget.EditText;
import android.os.SystemClock;
import androidx.recyclerview.widget.RecyclerView;
import com.example.androidmessageapp.feature.device.data.DeviceSettings;
import com.example.androidmessageapp.feature.device.platform.DeviceCoordinator;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.LifecycleOwner;
import androidx.lifecycle.LifecycleRegistry;
import androidx.lifecycle.ViewModelStore;
import androidx.lifecycle.ViewModelStoreOwner;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.androidmessageapp.R;
import com.example.androidmessageapp.core.contracts.ChatSurfaceFactory;
import com.example.androidmessageapp.feature.device.ChatRoute;
import com.example.androidmessageapp.feature.device.ui.DeviceChatActivity;
import com.example.androidmessageapp.di.SocialFeature;
import com.example.androidmessageapp.feature.social.demo.SocialDemoActivity;
import com.example.androidmessageapp.feature.conversations.ConversationsRuntime;
import java.util.Collections;
import org.junit.Test;
import static org.junit.Assert.*;

/** Real Activity recreation/stop/logout, with explicitly fake repository and socket. */
public class DeviceChatHostAndroidTest {
    private static final class Peer implements LifecycleOwner, ViewModelStoreOwner {
        final LifecycleRegistry lifecycle = new LifecycleRegistry(this);
        final ViewModelStore models = new ViewModelStore();
        @Override public Lifecycle getLifecycle() { return lifecycle; }
        @Override public ViewModelStore getViewModelStore() { return models; }
    }

    @Test public void expandedBubbleKeepsChatAndInboxInsidePanel() throws Exception {
        org.junit.Assume.assumeTrue("true".equals(InstrumentationRegistry.getArguments().getString("verifySystemBubble")));
        android.app.Instrumentation inst = InstrumentationRegistry.getInstrumentation();
        ChatHostTestApplication app = (ChatHostTestApplication) inst.getTargetContext().getApplicationContext();
        String id = "00000000-0000-4000-8000-000000000101";
        inst.runOnMainSync(() -> {
            try { app.prepare(id); } catch (Exception failure) { throw new AssertionError(failure); }
        });
        DeviceSettings prefs = new DeviceSettings(app);
        boolean previous = prefs.bubbles();
        prefs.set("bubbles", true);
        android.app.Instrumentation.ActivityMonitor monitor = inst.addMonitor(DeviceChatActivity.class.getName(), null, false);
        try (ActivityScenario<SocialDemoActivity> hub = ActivityScenario.launch(SocialDemoActivity.class);
                DeviceCoordinator device = new DeviceCoordinator(app, app)) {
            long until = SystemClock.uptimeMillis() + 12000;
            while (ConversationsRuntime.current() == null && SystemClock.uptimeMillis() < until) SystemClock.sleep(50);
            assertNotNull(ConversationsRuntime.current());
            inst.runOnMainSync(() -> assertEquals(DeviceCoordinator.BubbleResult.POSTED, device.openBubble(id, "An")));
            DeviceChatActivity chat = (DeviceChatActivity) inst.waitForMonitorWithTimeout(monitor, 12000);
            assertNotNull("System bubble must host chat directly", chat);
            inst.waitForIdleSync();
            until = SystemClock.uptimeMillis() + 6000;
            java.util.concurrent.atomic.AtomicBoolean ready = new java.util.concurrent.atomic.AtomicBoolean();
            while (!ready.get() && SystemClock.uptimeMillis() < until) {
                inst.runOnMainSync(() -> ready.set(chat.hasWindowFocus()
                        && chat.findViewById(R.id.chat_composer).isLaidOut()));
                if (!ready.get()) SystemClock.sleep(100);
            }
            assertTrue("The expanded bubble must accept input", ready.get());
            assertTrue(device.isBubble(id));
            inst.runOnMainSync(() -> {
                if (android.os.Build.VERSION.SDK_INT >= 31) assertTrue(chat.isLaunchedFromBubble());
                android.graphics.Rect display = chat.getWindowManager().getMaximumWindowMetrics().getBounds();
                android.graphics.Rect panel = chat.getWindowManager().getCurrentWindowMetrics().getBounds();
                assertTrue("Keep space for the floating icons", panel.height() < display.height());
                assertTrue("Use the lower part of the display: " + panel, panel.bottom > display.height() * .8);
                assertTrue(chat.findViewById(R.id.chat_composer).isShown());
                assertEquals(ChatSurfaceFactory.Host.BUBBLE, app.created.get(0));
                chat.findViewById(R.id.chat_back).performClick();
                assertTrue(app.visible.isEmpty());
                assertTrue(chat.findViewById(R.id.threads).isShown());
            });
            java.util.concurrent.atomic.AtomicBoolean selected = new java.util.concurrent.atomic.AtomicBoolean();
            until = SystemClock.uptimeMillis() + 10000;
            while (!selected.get() && SystemClock.uptimeMillis() < until) {
                SystemClock.sleep(100);
                inst.runOnMainSync(() -> {
                    RecyclerView list = chat.findViewById(R.id.list);
                    if (list.getChildCount() < 2) return;
                    for (int i = 0; i < list.getChildCount(); i++) {
                        android.view.View row = list.getChildAt(i);
                        if (row.isSelected()) continue;
                        row.performClick();
                        selected.set(true);
                        break;
                    }
                });
            }
            assertTrue("A different conversation should be selectable", selected.get());
            inst.runOnMainSync(() -> {
                assertEquals(1, app.visible.size());
                assertFalse(app.visible.containsValue(id));
                assertTrue(chat.findViewById(R.id.chat_message_input).isShown());
                chat.getOnBackPressedDispatcher().onBackPressed();
                assertTrue(chat.findViewById(R.id.threads).isShown());
                chat.getOnBackPressedDispatcher().onBackPressed();
            });
        } finally {
            inst.removeMonitor(monitor);
            prefs.set("bubbles", previous);
            inst.runOnMainSync(() -> { SocialFeature.uninstall(); app.sessionStore().clear(); });
        }
    }

    @Test public void resumedSwitchIsolatesDraftsAndReusesCurrentSurface() {
        android.app.Instrumentation inst = InstrumentationRegistry.getInstrumentation();
        ChatHostTestApplication app = (ChatHostTestApplication) inst.getTargetContext().getApplicationContext();
        String a = "00000000-0000-4000-8000-000000000101";
        String b = "00000000-0000-4000-8000-000000000100";
        inst.runOnMainSync(() -> {
            try { app.prepare(a); } catch (Exception failure) { throw new AssertionError(failure); }
        });
        try (ActivityScenario<SocialDemoActivity> hub = ActivityScenario.launch(SocialDemoActivity.class)) {
            long until = android.os.SystemClock.uptimeMillis() + 12000;
            while (ConversationsRuntime.current() == null && android.os.SystemClock.uptimeMillis() < until)
                android.os.SystemClock.sleep(50);
            assertNotNull("Expected a real list graph backed by the demo transport", ConversationsRuntime.current());
            try (ActivityScenario<DeviceChatActivity> scenario = ActivityScenario.launch(
                    ChatRoute.intent(app, a).setAction("test.notification"))) {
                scenario.onActivity(activity -> {
                    assertEquals(Lifecycle.State.RESUMED, activity.getLifecycle().getCurrentState());
                    android.view.ViewGroup threads = activity.findViewById(com.example.androidmessageapp.R.id.threads);
                    if (threads.getVisibility() == android.view.View.GONE) assertEquals(0, threads.getChildCount());
                    else assertTrue(threads.getChildCount() > 0);
                    assertEquals("test.notification", activity.getIntent().getAction());
                    EditText first = activity.findViewById(R.id.chat_message_input);
                    first.setText("Mình mang laptop");
                    int count = app.created.size();
                    inst.callActivityOnNewIntent(activity, ChatRoute.intent(app, a));
                    assertSame(first, activity.findViewById(R.id.chat_message_input));
                    assertEquals(count, app.created.size());
                    inst.callActivityOnNewIntent(activity, ChatRoute.intent(app, b));
                    assertEquals(Collections.singletonList(b), new java.util.ArrayList<>(app.visible.values()));
                    EditText second = activity.findViewById(R.id.chat_message_input);
                    assertNotSame(first, second);
                    assertEquals("", second.getText().toString());
                    second.setText("Chốt lịch họp");
                    // Re-enter through the original notification so ActivityScenario can
                    // follow the same launch intent through recreation.
                    inst.callActivityOnNewIntent(activity, ChatRoute.intent(app, a).setAction("test.notification"));
                    assertEquals(count + 2, app.created.size());
                    assertEquals(Collections.singletonList(a), new java.util.ArrayList<>(app.visible.values()));
                    assertEquals("Mình mang laptop", activity.<EditText>findViewById(R.id.chat_message_input).getText().toString());
                    assertEquals(1, activity.<android.view.ViewGroup>findViewById(com.example.androidmessageapp.R.id.chat_detail).getChildCount());
                    assertTrue(app.demo.httpApi.messages().isEmpty());
                });
                scenario.recreate();
                scenario.onActivity(activity -> {
                    assertEquals(a, activity.getIntent().getStringExtra(ChatRoute.CONVERSATION_ID));
                    assertEquals("test.notification", activity.getIntent().getAction());
                    assertEquals("Mình mang laptop", activity.<EditText>findViewById(R.id.chat_message_input).getText().toString());
                    assertEquals(1, app.visible.size());
                });
            }
            inst.runOnMainSync(() -> assertTrue(app.visible.isEmpty()));
        } finally {
            inst.runOnMainSync(() -> { SocialFeature.uninstall(); app.sessionStore().clear(); });
        }
    }

    @Test public void recreationStopAndLogoutPreserveOtherLease() throws Exception {
        android.app.Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
        assertTrue("Run with -PchatHostRunner=com.example.androidmessageapp.feature.chat.ChatHostTestRunner",
                instrumentation.getTargetContext().getApplicationContext() instanceof ChatHostTestApplication);
        ChatHostTestApplication app = (ChatHostTestApplication) instrumentation.getTargetContext().getApplicationContext();
        Peer[] peer = new Peer[1];
        ChatSurfaceFactory.ChatSurface[] surface = new ChatSurfaceFactory.ChatSurface[1];
        instrumentation.runOnMainSync(() -> {
            try { app.prepare(); } catch (Exception failure) { throw new AssertionError(failure); }
            peer[0] = new Peer();
            peer[0].lifecycle.setCurrentState(Lifecycle.State.STARTED);
            surface[0] = app.chatSurfaces().create(new android.view.ContextThemeWrapper(app,
                    androidx.appcompat.R.style.Theme_AppCompat), app.demo.conversation.id,
                    ChatSurfaceFactory.Host.BUBBLE, peer[0], peer[0]);
        });
        try (ActivityScenario<DeviceChatActivity> scenario = ActivityScenario.launch(
                ChatRoute.intent(app, app.demo.conversation.id))) {
            java.util.concurrent.CountDownLatch destroyed = new java.util.concurrent.CountDownLatch(1);
            android.app.Application.ActivityLifecycleCallbacks callback = new android.app.Application.ActivityLifecycleCallbacks() {
                @Override public void onActivityCreated(android.app.Activity a, android.os.Bundle state) { }
                @Override public void onActivityStarted(android.app.Activity a) { }
                @Override public void onActivityResumed(android.app.Activity a) { }
                @Override public void onActivityPaused(android.app.Activity a) { }
                @Override public void onActivityStopped(android.app.Activity a) { }
                @Override public void onActivitySaveInstanceState(android.app.Activity a, android.os.Bundle state) { }
                @Override public void onActivityDestroyed(android.app.Activity a) {
                    if (a instanceof DeviceChatActivity && a.isFinishing()) destroyed.countDown();
                }
            };
            app.registerActivityLifecycleCallbacks(callback);
            try {
                scenario.onActivity(activity -> {
                    assertEquals(2, app.visible.size());
                    assertEquals(ChatSurfaceFactory.Host.MAIN, app.created.get(1));
                    ((EditText) activity.findViewById(R.id.chat_message_input)).setText("draft after rotate");
                });
                scenario.recreate();
                scenario.onActivity(activity -> {
                    assertEquals("draft after rotate", ((EditText) activity.findViewById(R.id.chat_message_input)).getText().toString());
                    assertEquals("Old surface must be removed", 2, app.visible.size());
                });
                scenario.moveToState(Lifecycle.State.CREATED);
                instrumentation.runOnMainSync(() -> {
                    assertEquals(1, app.visible.size());
                    ((EditText) surface[0].view().findViewById(R.id.chat_message_input)).setText("peer survives stop");
                    surface[0].view().findViewById(R.id.chat_send).performClick();
                    assertEquals(1, app.demo.httpApi.messages().size());
                });
                scenario.moveToState(Lifecycle.State.RESUMED);
                scenario.onActivity(activity -> {
                    assertEquals(2, app.visible.size());
                    app.sessionStore().clear();
                });
                assertTrue("Logout must finish the Activity", destroyed.await(10, java.util.concurrent.TimeUnit.SECONDS));
                instrumentation.waitForIdleSync();
                assertEquals(Lifecycle.State.DESTROYED, scenario.getState());
                instrumentation.runOnMainSync(() -> {
                    assertTrue(app.visible.isEmpty());
                    assertFalse(surface[0].view().findViewById(R.id.chat_message_input).isEnabled());
                });
            } finally { app.unregisterActivityLifecycleCallbacks(callback); }
        } finally {
            instrumentation.runOnMainSync(() -> {
                surface[0].close(); peer[0].lifecycle.setCurrentState(Lifecycle.State.DESTROYED);
                peer[0].models.clear(); app.demo.close();
            });
        }
    }

    @Test public void bubbleDestinationUsesTheSameHostFactoryAndClosesOnLogout() throws Exception {
        android.app.Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
        assertTrue(instrumentation.getTargetContext().getApplicationContext() instanceof ChatHostTestApplication);
        ChatHostTestApplication app = (ChatHostTestApplication) instrumentation.getTargetContext().getApplicationContext();
        instrumentation.runOnMainSync(() -> {
            try { app.prepare(); } catch (Exception failure) { throw new AssertionError(failure); }
        });
        try (ActivityScenario<DeviceChatActivity> scenario = ActivityScenario.launch(
                ChatRoute.intent(app, app.demo.conversation.id).putExtra("bubble", true))) {
            assertEquals(Collections.singleton(app.demo.conversation.id),
                    new java.util.HashSet<>(app.visible.values()));
            assertEquals(ChatSurfaceFactory.Host.BUBBLE, app.created.get(0));
            scenario.onActivity(activity -> app.sessionStore().clear());
            instrumentation.waitForIdleSync();
            assertTrue(app.visible.isEmpty());
        } finally {
            instrumentation.runOnMainSync(() -> app.demo.close());
        }
    }
}
