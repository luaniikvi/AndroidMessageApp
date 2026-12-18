package com.example.androidmessageapp.feature.chat;

import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.TextView;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ActivityScenario;
import com.example.androidmessageapp.R;
import com.example.androidmessageapp.feature.chat.data.ChatActions;
import com.example.androidmessageapp.feature.chat.data.ChatFeatureApi;
import com.example.androidmessageapp.feature.chat.data.Subscription;
import com.example.androidmessageapp.feature.chat.demo.ChatDemo;
import com.example.androidmessageapp.feature.chat.demo.ChatDemoNavigation;
import com.example.androidmessageapp.feature.chat.model.ChatMessage;
import com.example.androidmessageapp.feature.chat.ui.ChatEntry;
import com.example.androidmessageapp.feature.chat.ui.ChatSurfaceSession;
import java.lang.reflect.Proxy;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import static org.junit.Assert.*;

public class MessageSwipeAndroidTest {
    private static String id() { return UUID.randomUUID().toString(); }
    private final ChatDemo.Harness demo = ChatDemo.create(id(), id());
    private final ChatDemoNavigation navigation = new ChatDemoNavigation();
    private final List<ChatActions.Command> forwarded = new ArrayList<>();
    private ActivityScenario<HostActivity> screen;
    private RecyclerView list;
    private TextView reply;

    private void add(String sender, long seq, String text, boolean poll, boolean recalled) {
        demo.conversation.acceptRemote(new ChatMessage(id(), id(), demo.conversation.id, sender, seq,
                poll ? ChatMessage.Type.POLL : ChatMessage.Type.TEXT, text, Collections.emptyList(),
                poll ? id() : null, null, false, recalled, Collections.emptyList(), false,
                new ChatMessage.ReceiptCounts(1, 0, 0), Instant.now(), 1));
    }

    @Before public void setUp() {
        ChatFeatureApi api = (ChatFeatureApi) Proxy.newProxyInstance(ChatFeatureApi.class.getClassLoader(),
                new Class<?>[] { ChatFeatureApi.class }, (proxy, method, args) -> {
                    assertEquals("execute", method.getName());
                    forwarded.add((ChatActions.Command) args[1]);
                    return Subscription.NONE;
                });
        screen = ActivityScenario.launch(HostActivity.class);
        screen.onActivity(a -> {
            a.getWindow().addFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM);
            String peer = id();
            add(peer, 1, "Message from another person", false, false);
            add(demo.session.userId, 2, "Message from this account", false, false);
            add(peer, 3, null, true, false);
            add(peer, 4, null, false, true);
            FrameLayout container = new FrameLayout(a);
            a.setContentView(container);
            container.requestApplyInsets();
            ChatEntry.attach(a, container, demo.conversation.id, ChatSurfaceSession.Host.MAIN,
                    a, a, demo.conversation, demo.realtime, new ChatSurfaceSession.Visibility() {
                        @Override public void setVisible(String id, String room) { }
                        @Override public void remove(String id) { }
                    }, navigation, api).showDetails("Chat", true, () -> { }, () -> { });
            list = a.findViewById(R.id.chat_messages);
            reply = a.findViewById(R.id.chat_reply_label);
        });
        awaitRest();
    }

    @After public void tearDown() {
        screen.close();
        demo.close();
    }

    private void awaitRest() {
        long deadline = SystemClock.uptimeMillis() + 4000;
        AtomicBoolean ready = new AtomicBoolean();
        do {
            screen.onActivity(a -> {
                if (list.isLayoutRequested() || list.getChildCount() != 4) return;
                for (int i = 0; i < 4; i++) {
                    RecyclerView.ViewHolder holder = list.findViewHolderForAdapterPosition(i);
                    if (holder == null || !holder.itemView.isShown() || holder.itemView.getTranslationX() != 0
                            || holder.itemView.getAlpha() != 1) return;
                }
                ready.set(true);
            });
            if (ready.get()) return;
            SystemClock.sleep(16);
        } while (SystemClock.uptimeMillis() < deadline);
        fail("All four rows must be visible at their original horizontal positions");
    }

    private void touch(long down, int action, float x, float y) {
        MotionEvent event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0);
        list.dispatchTouchEvent(event);
        event.recycle();
    }

    private void swipe(int index, int distanceDp, int releaseDp, boolean cancel) {
        screen.onActivity(a -> {
            View row = list.findViewHolderForAdapterPosition(index).itemView;
            View bubble = row.findViewById(R.id.chat_message_bubble);
            float x = bubble.getLeft() + bubble.getWidth() / 2f;
            float y = row.getTop() + row.getHeight() / 2f;
            float density = list.getResources().getDisplayMetrics().density;
            long down = SystemClock.uptimeMillis();
            touch(down, MotionEvent.ACTION_DOWN, x, y);
            touch(down, MotionEvent.ACTION_MOVE, x + Math.signum(distanceDp) * 16 * density, y);
            touch(down, MotionEvent.ACTION_MOVE, x + distanceDp * density, y);
            assertTrue("Swipe must never dismiss a row", Math.abs(row.getTranslationX()) <= 76 * density);
            if (index < 2) assertTrue("Row should track finger", row.getTranslationX() * distanceDp > 0);
            touch(down, cancel ? MotionEvent.ACTION_CANCEL : MotionEvent.ACTION_UP, x + releaseDp * density, y);
        });
        awaitRest();
    }

    @Test public void inwardSwipeRepliesAndOutwardSwipeForwardsForBothSenders() {
        for (int i = 0; i < 2; i++) {
            int position = i;
            int inward = i == 0 ? 1 : -1;
            swipe(i, inward * 235, inward * 235, false);
            screen.onActivity(a -> {
                assertTrue(reply.isShown());
                assertTrue(reply.getText().toString().contains(position == 0 ? "another person" : "this account"));
                assertTrue(navigation.pendingRequestIds().isEmpty());
                reply.performClick();
            });
            swipe(i, -inward * 90, -inward * 90, false);
            screen.onActivity(a -> {
                assertFalse(reply.isShown());
                assertEquals(1, navigation.pendingRequestIds().size());
                navigation.choose(navigation.pendingRequestIds().get(0), id());
            });
            screen.onActivity(a -> {
                assertEquals(position + 1, forwarded.size());
                assertEquals(ChatActions.Kind.FORWARD, forwarded.get(position).kind);
                assertEquals(demo.conversation.snapshot().messages.get(position).message.id,
                        forwarded.get(position).messageId);
            });
        }
    }

    @Test public void verticalDragDoesNotTurnIntoAnActionAndRepeatedSwipesReset() {
        screen.onActivity(a -> {
            View row = list.findViewHolderForAdapterPosition(1).itemView;
            float x = row.getWidth() * .7f;
            float y = row.getTop() + row.getHeight() / 2f;
            float density = list.getResources().getDisplayMetrics().density;
            long down = SystemClock.uptimeMillis();
            touch(down, MotionEvent.ACTION_DOWN, x, y);
            touch(down, MotionEvent.ACTION_MOVE, x - 5 * density, y - 40 * density);
            touch(down, MotionEvent.ACTION_MOVE, x - 80 * density, y - 140 * density);
            touch(down, MotionEvent.ACTION_UP, x - 80 * density, y - 140 * density);
            assertEquals(0f, row.getTranslationX(), 0f);
            assertFalse(reply.isShown());
            assertTrue(navigation.pendingRequestIds().isEmpty());
        });
        awaitRest();
        for (int i = 0; i < 3; i++) {
            swipe(1, 100, 100, false);
            screen.onActivity(a -> {
                assertEquals(1, navigation.pendingRequestIds().size());
                navigation.choose(navigation.pendingRequestIds().get(0), null);
                assertFalse(reply.isShown());
            });
        }
        assertTrue(forwarded.isEmpty());
    }

    @Test public void cancelledShortReversedAndUnsupportedSwipesKeepMessagesInPlace() {
        swipe(0, 90, 90, true);
        swipe(1, -23, -23, false);
        swipe(0, 100, 5, false);
        swipe(2, -85, -85, false);
        swipe(3, 100, 100, false);
        screen.onActivity(a -> {
            assertFalse(reply.isShown());
            assertTrue(navigation.pendingRequestIds().isEmpty());
        });
        swipe(2, 90, 90, false);
        screen.onActivity(a -> assertTrue(reply.isShown()));
    }
}
