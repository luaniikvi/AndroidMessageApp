package com.example.androidmessageapp.feature.device.platform;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.os.SystemClock;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.androidmessageapp.feature.device.ui.BubbleLauncher;
import java.util.UUID;
import org.junit.Test;
import static org.junit.Assert.*;

public class ConversationBubbleAndroidTest {
    @Test public void onlyExplicitOpenExpandsAndIncomingMessagesRespectPreference() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        DeviceCoordinator device = ((BubbleLauncher.Host) context.getApplicationContext()).bubbleCoordinator();
        String id = UUID.randomUUID().toString();
        String channel = "bubble_test";
        try {
            Notification plain = device.conversationNotification(id, "An", channel, false, false);
            assertNull(plain.getBubbleMetadata());
            Notification incoming = device.conversationNotification(id, "An", channel, true, false);
            assertNotNull(incoming.getBubbleMetadata());
            assertFalse(incoming.getBubbleMetadata().getAutoExpandBubble());
            assertFalse(incoming.getBubbleMetadata().isNotificationSuppressed());
            Notification manual = device.conversationNotification(id, "An", channel, true, true);
            assertTrue(manual.getBubbleMetadata().getAutoExpandBubble());
            assertTrue(manual.getBubbleMetadata().isNotificationSuppressed());
            assertEquals("member3_" + id, manual.getShortcutId());
            assertNotEquals(manual.contentIntent, manual.getBubbleMetadata().getIntent());
            assertEquals(Notification.CATEGORY_MESSAGE, manual.category);
            if ("true".equals(InstrumentationRegistry.getArguments().getString("verifySystemBubble"))) {
                verifySystemBubble(context, device, id, incoming);
            }
        } finally {
            device.closeBubble(id);
        }
    }

    private void verifySystemBubble(Context context, DeviceCoordinator device, String id, Notification notification) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        String channel = notification.getChannelId();
        manager.createNotificationChannel(new NotificationChannel(channel, "Bubble test",
                NotificationManager.IMPORTANCE_DEFAULT));
        try {
            manager.notify(id, 0, notification);
            long deadline = SystemClock.elapsedRealtime() + 5000;
            while (!device.isBubble(id) && SystemClock.elapsedRealtime() < deadline) SystemClock.sleep(100);
            assertTrue("Android did not promote the conversation to a bubble", device.isBubble(id));
        } finally {
            manager.cancel(id, 0);
            manager.deleteNotificationChannel(channel);
        }
    }
}
