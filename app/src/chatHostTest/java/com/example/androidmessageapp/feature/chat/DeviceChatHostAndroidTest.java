package com.example.androidmessageapp.feature.chat;

import android.widget.EditText;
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
