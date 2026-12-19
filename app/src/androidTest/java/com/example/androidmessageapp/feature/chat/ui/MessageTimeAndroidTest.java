package com.example.androidmessageapp.feature.chat.ui;

import android.view.View;
import android.widget.TextView;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.androidmessageapp.R;
import com.example.androidmessageapp.feature.chat.HostActivity;
import com.example.androidmessageapp.feature.chat.model.ChatMessage;
import com.example.androidmessageapp.feature.chat.model.MessageRow;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.Collections;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.Test;
import static org.junit.Assert.*;

public class MessageTimeAndroidTest {
    private final String sender = UUID.randomUUID().toString();
    private final String conversation = UUID.randomUUID().toString();

    private MessageRow message(long seq, int minute) {
        return MessageRow.sent(new ChatMessage(UUID.randomUUID().toString(), UUID.randomUUID().toString(),
                conversation, sender, seq, ChatMessage.Type.TEXT, "Tin " + seq, Collections.emptyList(),
                null, null, false, false, Collections.emptyList(), false, new ChatMessage.ReceiptCounts(1, 0, 0),
                LocalDate.now().atTime(9, minute).atZone(ZoneId.systemDefault()).toInstant(), 1));
    }

    @Test public void prependingHistoryRemovesTheOldFirstMarkerAndKeepsTheGap() throws Exception {
        try (ActivityScenario<HostActivity> screen = ActivityScenario.launch(HostActivity.class)) {
            ChatMessageAdapter adapter = new ChatMessageAdapter();
            MessageRow first = message(1, 1), second = message(2, 3), third = message(3, 18);
            CountDownLatch committed = new CountDownLatch(1);
            screen.onActivity(activity -> {
                RecyclerView list = new RecyclerView(activity);
                list.setId(R.id.chat_messages);
                list.setLayoutManager(new LinearLayoutManager(activity));
                list.setItemAnimator(null);
                list.setAdapter(adapter);
                activity.setContentView(list);
                adapter.setTimeline(true);
                adapter.setParticipants(true, Collections.emptyMap());
                adapter.submitList(Arrays.asList(second, third));
            });
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            screen.onActivity(activity -> {
                RecyclerView list = activity.findViewById(R.id.chat_messages);
                assertEquals("09:03", marker(list, 0).getText().toString());
                adapter.submitList(Arrays.asList(first, second, third), committed::countDown);
            });
            assertTrue(committed.await(5, TimeUnit.SECONDS));
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            screen.onActivity(activity -> {
                RecyclerView list = activity.findViewById(R.id.chat_messages);
                assertEquals("09:01", marker(list, 0).getText().toString());
                assertEquals(View.GONE, marker(list, 1).getVisibility());
                assertEquals("09:18", marker(list, 2).getText().toString());
            });
        }
    }

    @Test public void receiptsMoveWhenSendingAndWhenTheReaderCatchesUp() throws Exception {
        try (ActivityScenario<HostActivity> screen = ActivityScenario.launch(HostActivity.class)) {
            ChatMessageAdapter adapter = new ChatMessageAdapter();
            screen.onActivity(activity -> {
                RecyclerView list = new RecyclerView(activity);
                list.setId(R.id.chat_messages);
                list.setLayoutManager(new LinearLayoutManager(activity));
                list.setItemAnimator(null);
                list.setAdapter(adapter);
                activity.setContentView(list);
                adapter.setSelfUserId(sender);
                adapter.setParticipants(true, Collections.emptyMap());
                adapter.setTimeline(true);
            });
            MessageRow one = seen(message(1, 1)), two = seen(message(2, 2));
            MessageRow three = message(3, 3), four = message(4, 4);
            submit(screen, adapter, one, two, three);
            checkReceipts(screen, null, R.string.chat_direct_seen, R.string.chat_message_sent);
            submit(screen, adapter, one, two, three, four);
            checkReceipts(screen, null, R.string.chat_direct_seen, null, R.string.chat_message_sent);
            submit(screen, adapter, one, two, seen(three), seen(four));
            checkReceipts(screen, null, null, null, R.string.chat_direct_seen);
        }
    }

    private static MessageRow seen(MessageRow row) {
        return MessageRow.sent(row.message.advanceReceipts(new ChatMessage.ReceiptCounts(1, 1, 1)));
    }

    private static void submit(ActivityScenario<HostActivity> screen, ChatMessageAdapter adapter,
                               MessageRow... rows) throws InterruptedException {
        CountDownLatch laidOut = new CountDownLatch(1);
        screen.onActivity(activity -> adapter.submitList(Arrays.asList(rows), () -> {
            View list = activity.findViewById(R.id.chat_messages);
            androidx.core.view.OneShotPreDrawListener.add(list, laidOut::countDown);
        }));
        assertTrue(laidOut.await(5, TimeUnit.SECONDS));
    }

    private static void checkReceipts(ActivityScenario<HostActivity> screen, Integer... labels) {
        screen.onActivity(activity -> {
            RecyclerView list = activity.findViewById(R.id.chat_messages);
            for (int i = 0; i < labels.length; i++) {
                TextView meta = list.findViewHolderForAdapterPosition(i).itemView.findViewById(R.id.chat_message_meta);
                assertEquals(labels[i] == null ? View.GONE : View.VISIBLE, meta.getVisibility());
                if (labels[i] != null) assertEquals(activity.getString(labels[i]), meta.getText().toString());
            }
        });
    }

    private static TextView marker(RecyclerView list, int position) {
        return list.findViewHolderForAdapterPosition(position).itemView.findViewById(R.id.chat_time_separator);
    }
}
