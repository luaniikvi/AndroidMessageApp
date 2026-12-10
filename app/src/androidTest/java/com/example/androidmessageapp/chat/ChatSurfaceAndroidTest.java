package com.example.androidmessageapp.chat;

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
import com.example.androidmessageapp.chat.demo.ChatDemo;
import com.example.androidmessageapp.chat.view.ChatEntry;
import com.example.androidmessageapp.chat.view.ChatSurface;
import com.example.androidmessageapp.chat.view.ChatSurfaceSession;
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
