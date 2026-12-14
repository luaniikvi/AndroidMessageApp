package com.example.androidmessageapp.feature.device;

import com.example.androidmessageapp.feature.device.ui.DeviceChatActivity;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.androidmessageapp.core.contracts.Route;
import java.util.UUID;
import org.junit.Test;
import static org.junit.Assert.*;

/** Records launches without posting notifications or starting an authenticated session. */
public class ChatRouteTest {
    @Test public void routeUsesApplicationAndSharedNotificationDestination() {
        Context target = InstrumentationRegistry.getInstrumentation().getTargetContext();
        Intent[] launched = new Intent[1];
        Context application = new ContextWrapper(target) {
            @Override public void startActivity(Intent intent) { launched[0] = intent; }
        };
        Context activity = new ContextWrapper(target) {
            @Override public Context getApplicationContext() { return application; }
            @Override public void startActivity(Intent intent) { fail("Activity must not be retained"); }
        };
        String id = UUID.randomUUID().toString();
        new ChatRoute(activity).open(Route.of(Route.Name.Chat, id));
        Intent notification = ChatRoute.intent(target, id);
        assertNotNull(launched[0]);
        assertEquals(notification.getComponent(), launched[0].getComponent());
        assertEquals(DeviceChatActivity.class.getName(), launched[0].getComponent().getClassName());
        assertEquals(notification.getAction(), launched[0].getAction());
        assertEquals(id, launched[0].getStringExtra(ChatRoute.CONVERSATION_ID));
        assertTrue((launched[0].getFlags() & Intent.FLAG_ACTIVITY_NEW_TASK) != 0);
        assertFalse(launched[0].getBooleanExtra("bubble", false));
    }

    @Test public void chatOpensInTheApplicationTask() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        android.content.pm.ActivityInfo info = context.getPackageManager().getActivityInfo(
                ChatRoute.intent(context, UUID.randomUUID().toString()).getComponent(), 0);
        assertEquals(android.content.pm.ActivityInfo.DOCUMENT_LAUNCH_NONE, info.documentLaunchMode);
        assertEquals(info.applicationInfo.taskAffinity, info.taskAffinity);
    }

    @Test public void wrongRouteNeverLaunches() {
        Context context = new ContextWrapper(InstrumentationRegistry.getInstrumentation().getTargetContext()) {
            @Override public Context getApplicationContext() { return this; }
            @Override public void startActivity(Intent intent) { fail("Wrong route launched"); }
        };
        try {
            new ChatRoute(context).open(Route.of(Route.Name.Settings, null));
            fail("Wrong route accepted");
        } catch (IllegalArgumentException expected) { }
    }

    @Test public void malformedConversationNeverCreatesDestination() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        try {
            ChatRoute.intent(context, "1-1-1-1-1");
            fail("Noncanonical UUID accepted");
        } catch (IllegalArgumentException expected) { }
    }
}
