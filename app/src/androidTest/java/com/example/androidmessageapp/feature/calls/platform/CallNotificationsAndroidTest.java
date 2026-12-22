package com.example.androidmessageapp.feature.calls.platform;

import android.app.Notification;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.service.notification.StatusBarNotification;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.androidmessageapp.R;
import org.junit.Test;
import java.util.UUID;
import static org.junit.Assert.*;

public class CallNotificationsAndroidTest {
    private final Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
    private final CallNotifications calls = new CallNotifications(context);
    private final String id = UUID.randomUUID().toString();
    private final Intent intent = new Intent().setClassName(context, context.getPackageName() + ".navigation.SocialActivity")
            .setData(Uri.parse("call:" + id));

    @Test public void standaloneCallStyleAlwaysHasFullScreenIntent() {
        Notification n = calls.incomingNotification(intent, true, 20000, true);
        assertEquals(n.contentIntent, n.fullScreenIntent);
        assertNotNull(n.fullScreenIntent);
        assertEquals(Notification.CATEGORY_CALL, n.category);
        assertEquals(20000, n.getTimeoutAfter());
    }

    @Test public void deniedFullScreenUsesTwoDistinctActionsWithoutCallStyle() {
        Notification n = calls.incomingNotification(intent, false, 10000, false);
        assertNull(n.fullScreenIntent);
        assertFalse(String.valueOf(n.extras.getString(Notification.EXTRA_TEMPLATE)).contains("CallStyle"));
        assertEquals(Notification.CATEGORY_CALL, n.category);
        assertEquals(2, n.actions.length);
        assertEquals(context.getString(R.string.social_reject), n.actions[0].title.toString());
        assertEquals(context.getString(R.string.social_accept), n.actions[1].title.toString());
        assertNotEquals(n.actions[0].actionIntent, n.actions[1].actionIntent);
        assertNotEquals(n.contentIntent, n.actions[1].actionIntent);
    }

    @Test public void systemAcceptsIncomingCallWithCurrentPermissions() throws Exception {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        org.junit.Assume.assumeTrue(manager.areNotificationsEnabled()
                && manager.getNotificationChannel("calls_incoming_v1").getImportance() > 0);
        try {
            assertTrue(calls.postIncoming(id, intent, false, 5000));
            for (int i = 0; i < 30; i++) {
                for (StatusBarNotification n : manager.getActiveNotifications()) {
                    if (("call_incoming_" + id).equals(n.getTag())) {
                        assertEquals(Notification.CATEGORY_CALL, n.getNotification().category);
                        assertTrue(n.getNotification().actions.length >= 2);
                        return;
                    }
                }
                Thread.sleep(100);
            }
            fail("Android did not post the incoming notification");
        } finally {
            calls.dismiss(id);
        }
    }
}
