package com.example.androidmessageapp.feature.chat;

import android.content.Intent;
import com.example.androidmessageapp.feature.chat.data.Subscription;
import com.example.androidmessageapp.feature.chat.data.SessionScope;
import com.example.androidmessageapp.feature.chat.data.ChatApi;
import com.example.androidmessageapp.feature.chat.model.ChatMessage;
import com.example.androidmessageapp.feature.chat.data.remote.RealtimePorts;
import com.example.androidmessageapp.feature.chat.data.remote.ChatRealtime;
import androidx.recyclerview.widget.RecyclerView;
import androidx.recyclerview.widget.LinearLayoutManager;
import java.time.Clock;
import java.util.List;
import java.util.ArrayList;
import android.view.View;
import android.widget.FrameLayout;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.core.app.ActivityScenario;
import androidx.lifecycle.Lifecycle;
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

/** Window-level acceptance with the existing app Activity and fake chat transports. */
public class ChatWindowAndroidTest {
    private static void main(Runnable action) {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(action);
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
    }

    @Test public void scrollingReportsOnlyRowsInTheWindowViewport() {
        ChatDemo.Harness demo = ChatDemo.create(UUID.randomUUID().toString(), UUID.randomUUID().toString());
        List<Long> reads = new ArrayList<>();
        List<Runnable> acknowledgements = new ArrayList<>();
        RealtimePorts.Http http =
                new RealtimePorts.Http() {
            @Override public Subscription conversation(
                    SessionScope scope, String id,
                    ChatApi.Callback<Boolean> cb) {
                cb.onSuccess(true); return Subscription.NONE;
            }
            @Override public Subscription message(
                    SessionScope scope, String id,
                    ChatApi.Callback<ChatMessage> cb) {
                throw new AssertionError("Unexpected message lookup");
            }
            @Override public Subscription receipts(
                    SessionScope scope, String id, long delivered,
                    long read, ChatApi.Callback<RealtimePorts.Receipt> cb) {
                // The first layout opens at the newest message. Once that receipt
                // is acknowledged, the monotonic cursor suppresses all earlier reads.
                // Simulate network latency so the scroll is observable before the ACK.
                Runnable complete = () -> cb.onSuccess(new RealtimePorts.Receipt(
                        id, scope.userId, delivered, read));
                if (read > 0) {
                    reads.add(read);
                    acknowledgements.add(complete);
                } else complete.run();
                return Subscription.NONE;
            }
        };
        ChatRealtime realtime = new ChatRealtime(
                demo.repository, demo.session, demo.httpApi, http, new ChatDemo.FakeSocket(),
                Runnable::run, Clock.systemUTC());
        ActivityScenario<HostActivity> scenario = ActivityScenario.launch(new Intent(
                InstrumentationRegistry.getInstrumentation().getTargetContext(), HostActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        ChatSurface[] surface = new ChatSurface[1];
        RecyclerView[] list = new RecyclerView[1];
        try {
            main(() -> {
                for (int i = 0; i < 80; i++) demo.conversation.sendText("Viewport row " + i, null);
                realtime.start();
            });
            scenario.onActivity(activity -> {
                FrameLayout container = new FrameLayout(activity);
                activity.setContentView(container);
                surface[0] = ChatEntry.attachMain(new android.view.ContextThemeWrapper(activity, androidx.appcompat.R.style.Theme_AppCompat), container, demo.conversation.id,
                        activity, activity, demo.conversation, realtime, new ChatSurfaceSession.Visibility() {
                            @Override public void setVisible(String id, String room) { }
                            @Override public void remove(String id) { }
                        }, null);
                list[0] = surface[0].view().findViewById(R.id.chat_messages);
            });
            // AsyncListDiffer and the first layout must finish before requesting a scroll.
            long deadline = android.os.SystemClock.uptimeMillis() + 5000;
            boolean[] ready = { false };
            do {
                main(() -> ready[0] = list[0].getAdapter().getItemCount() == 80
                        && !list[0].isLayoutRequested());
                if (ready[0]) break;
                android.os.SystemClock.sleep(20);
            } while (android.os.SystemClock.uptimeMillis() < deadline);
            assertTrue("Initial list did not settle", ready[0]);
            main(() -> ((LinearLayoutManager) list[0].getLayoutManager())
                    .scrollToPositionWithOffset(0, 0));
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            main(() -> {
                LinearLayoutManager manager =
                        (LinearLayoutManager) list[0].getLayoutManager();
                int last = manager.findLastVisibleItemPosition();
                assertEquals(0, manager.findFirstVisibleItemPosition());
                assertTrue(last >= 0 && last < 79);
                assertFalse(reads.isEmpty());
                // A separator or quote alone at the bottom does not expose the message.
                View lastRow = manager.findViewByPosition(last);
                if (lastRow.getTop() + lastRow.findViewById(R.id.chat_message_bubble).getTop()
                        >= list[0].getHeight() - list[0].getPaddingBottom()) last--;
                assertEquals(Long.valueOf(last + 1L), reads.get(reads.size() - 1));
                assertNull(manager.findViewByPosition(79));
                for (Runnable complete : new ArrayList<>(acknowledgements)) complete.run();
            });
        } finally {
            main(() -> { if (surface[0] != null) surface[0].close(); realtime.close(); demo.close(); });
            scenario.close();
        }
    }

    @Test public void mainSurfaceFitsWindowAndVisibilityFollowsActivityLifecycle() {
        ChatDemo.Harness demo = ChatDemo.create(UUID.randomUUID().toString(),
                UUID.randomUUID().toString());
        Intent intent = new Intent(InstrumentationRegistry.getInstrumentation().getTargetContext(),
                HostActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        ActivityScenario<HostActivity> scenario = ActivityScenario.launch(intent);
        HostActivity[] host = new HostActivity[1];
        scenario.onActivity(activity -> host[0] = activity);
        HostActivity activity = host[0];
        ChatSurface[] surface = new ChatSurface[1];
        FrameLayout[] container = new FrameLayout[1];
        Set<String> visible = new HashSet<>();
        try {
            main(() -> {
                container[0] = new FrameLayout(activity);
                activity.setContentView(container[0]);
                surface[0] = ChatEntry.attachMain(new android.view.ContextThemeWrapper(activity, androidx.appcompat.R.style.Theme_AppCompat), container[0], demo.conversation.id,
                        activity, activity, demo.conversation, demo.realtime,
                        new ChatSurfaceSession.Visibility() {
                            @Override public void setVisible(String id, String room) { visible.add(id); }
                            @Override public void remove(String id) { visible.remove(id); }
                        }, null);
            });
            main(() -> {
                View root = surface[0].view();
                View decor = activity.getWindow().getDecorView();
                View composer = root.findViewById(R.id.chat_message_input);
                assertTrue(root.isAttachedToWindow());
                assertTrue(root.getWidth() > 0);
                assertTrue(root.getHeight() > 0);
                assertTrue(root.getWidth() <= decor.getWidth());
                assertTrue(root.getHeight() <= decor.getHeight());
                assertTrue(composer.isShown());
                int[] rootLocation = new int[2];
                int[] composerLocation = new int[2];
                root.getLocationOnScreen(rootLocation);
                composer.getLocationOnScreen(composerLocation);
                assertTrue(composerLocation[1] >= rootLocation[1]);
                assertTrue(composerLocation[1] + composer.getHeight()
                        <= rootLocation[1] + root.getHeight());
                assertEquals(1, visible.size());
            });
            // Constrain the available height as a landscape IME would. A retry notice and
            // reply preview must not displace the entire compose row below the window.
            main(() -> {
                View root = surface[0].view();
                int height = Math.round(146 * root.getResources().getDisplayMetrics().density);
                root.setLayoutParams(new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, height));
                root.findViewById(R.id.chat_reply_panel).setVisibility(View.VISIBLE);
                for (int id : new int[]{R.id.chat_reply_label, R.id.chat_status}) {
                    android.widget.TextView line = root.findViewById(id);
                    line.setText("Một thông báo dài cần được hiển thị khi có bàn phím. ".repeat(6));
                    line.setVisibility(View.VISIBLE);
                }
            });
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            main(() -> {
                View root = surface[0].view();
                View row = root.findViewById(R.id.chat_composer);
                assertTrue(row.getHeight() > 0);
                assertEquals(root.getHeight(), row.getBottom());
                assertTrue(row.getTop() >= 0);
                assertEquals(1, root.<android.widget.EditText>findViewById(R.id.chat_message_input).getMaxLines());
                root.setLayoutParams(new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.MATCH_PARENT));
                root.findViewById(R.id.chat_reply_panel).setVisibility(View.GONE);
                root.findViewById(R.id.chat_status).setVisibility(View.GONE);
            });
            scenario.moveToState(Lifecycle.State.CREATED);
            main(() -> assertTrue(visible.isEmpty()));
            scenario.moveToState(Lifecycle.State.RESUMED);
            main(() -> assertEquals(1, visible.size()));
            main(() -> ((android.widget.EditText) surface[0].view()
                    .findViewById(R.id.chat_message_input)).setText("draft across recreation"));
            View oldRoot = surface[0].view();
            scenario.recreate();
            main(() -> {
                assertTrue(visible.isEmpty());
                assertFalse(oldRoot.isAttachedToWindow());
            });
            scenario.onActivity(recreated -> {
                assertNotSame(activity, recreated);
                FrameLayout replacement = new FrameLayout(recreated);
                recreated.setContentView(replacement);
                surface[0] = ChatEntry.attachMain(new android.view.ContextThemeWrapper(recreated, androidx.appcompat.R.style.Theme_AppCompat), replacement, demo.conversation.id,
                        recreated, recreated, demo.conversation, demo.realtime,
                        new ChatSurfaceSession.Visibility() {
                            @Override public void setVisible(String id, String room) { visible.add(id); }
                            @Override public void remove(String id) { visible.remove(id); }
                        }, null);
                assertEquals("draft across recreation", ((android.widget.EditText) surface[0]
                        .view().findViewById(R.id.chat_message_input)).getText().toString());
                assertEquals(1, visible.size());
            });
        } finally {
            main(() -> {
                if (surface[0] != null) surface[0].close();

                demo.close();
            });
            scenario.close();
        }
    }
}
