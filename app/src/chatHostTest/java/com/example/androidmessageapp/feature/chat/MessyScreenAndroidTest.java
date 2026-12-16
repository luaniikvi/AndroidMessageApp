package com.example.androidmessageapp.feature.chat;

import android.app.Instrumentation;
import android.graphics.Bitmap;
import android.os.SystemClock;
import android.widget.EditText;
import android.widget.TextView;
import com.example.androidmessageapp.R;
import com.example.androidmessageapp.feature.conversations.ConversationsRuntime;
import com.example.androidmessageapp.di.SocialFeature;
import com.example.androidmessageapp.feature.social.demo.SocialDemoActivity;
import com.example.androidmessageapp.feature.chat.model.ChatMessage;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.androidmessageapp.core.contracts.Route;
import com.example.androidmessageapp.feature.device.ChatRoute;
import com.example.androidmessageapp.feature.device.ui.DeviceChatActivity;
import com.example.androidmessageapp.feature.device.ui.DeviceSettingsActivity;
import com.example.androidmessageapp.feature.device.SettingsRoute;
import com.example.androidmessageapp.feature.identity.IdentityRoute;
import com.example.androidmessageapp.feature.identity.IdentityRouteActivity;
import java.io.File;
import java.io.FileOutputStream;
import org.junit.Test;
import static org.junit.Assert.*;

/** Offline visual regression samples. Uses only the isolated test application and synthetic messages. */
public class MessyScreenAndroidTest {
    private final Instrumentation inst = InstrumentationRegistry.getInstrumentation();

    @Test public void loginChatAndSettingsRenderInBothThemes() throws Exception {
        ChatHostTestApplication app = (ChatHostTestApplication) inst.getTargetContext().getApplicationContext();
        int original = AppCompatDelegate.getDefaultNightMode();
        try {
            for (int mode : new int[]{AppCompatDelegate.MODE_NIGHT_NO, AppCompatDelegate.MODE_NIGHT_YES}) {
                String prefix = mode == AppCompatDelegate.MODE_NIGHT_NO ? "light-" : "dark-";
                inst.runOnMainSync(() -> {
                    AppCompatDelegate.setDefaultNightMode(mode);
                    try { app.prepareIdentity(false); } catch (Exception e) { throw new AssertionError(e); }
                });
                try (ActivityScenario<IdentityRouteActivity> login = ActivityScenario.launch(
                        IdentityRoute.intent(app, Route.of(Route.Name.Auth, null)))) {
                    login.onActivity(a -> assertTrue(a.findViewById(com.example.androidmessageapp.R.id.brandMark).isShown()));
                    capture(prefix + "login");
                    login.onActivity(a -> a.findViewById(com.example.androidmessageapp.R.id.forgot).performClick());
                    capture(prefix + "forgot");
                    login.onActivity(a -> ((android.view.ViewGroup)a.findViewById(
                            com.example.androidmessageapp.R.id.actions)).getChildAt(0).performClick());
                    capture(prefix + "reset");
                    login.onActivity(a -> {
                        assertTrue(a.getSupportFragmentManager().popBackStackImmediate());
                        assertTrue(a.getSupportFragmentManager().popBackStackImmediate());
                    });
                    login.onActivity(a -> a.findViewById(com.example.androidmessageapp.R.id.register).performClick());
                    capture(prefix + "register");
                }
                captureRoom(app, prefix, false);
                inst.runOnMainSync(() -> app.sessionStore().clear());
                captureRoom(app, prefix, true);
                try (ActivityScenario<DeviceSettingsActivity> settings = ActivityScenario.launch(
                        SettingsRoute.intent(app, Route.of(Route.Name.Settings, null)))) {
                    settings.onActivity(a -> assertTrue(a.findViewById(com.example.androidmessageapp.R.id.themes).isShown()));
                    capture(prefix + "settings");
                }
                inst.runOnMainSync(() -> app.sessionStore().clear());
            }
        } finally {
            inst.runOnMainSync(() -> AppCompatDelegate.setDefaultNightMode(original));
        }
    }

    private void captureRoom(ChatHostTestApplication app, String prefix, boolean group) throws Exception {
        String room = group ? "00000000-0000-4000-8000-000000000100" : "00000000-0000-4000-8000-000000000101";
        inst.runOnMainSync(() -> {
            try { app.prepare(room); } catch (Exception e) { throw new AssertionError(e); }
        });
        try (ActivityScenario<SocialDemoActivity> hub = ActivityScenario.launch(SocialDemoActivity.class)) {
            long until = SystemClock.uptimeMillis() + 12000;
            while (ConversationsRuntime.current() == null && SystemClock.uptimeMillis() < until)
                SystemClock.sleep(50);
            assertNotNull(ConversationsRuntime.current());
            try (ActivityScenario<DeviceChatActivity> chat = ActivityScenario.launch(
                    ChatRoute.intent(app, app.demo.conversation.id))) {
                chat.onActivity(a -> {
                    EditText input = a.findViewById(R.id.chat_message_input);
                    for (String line : new String[]{"Chiều mình họp ở thư viện nhé.",
                            "Mình đã đặt phòng tự học tầng 2, lúc 15 giờ. Hẹn mọi người ở đó!"}) {
                        input.setText(line);
                        a.findViewById(R.id.chat_send).performClick();
                    }
                    assertEquals(2, app.demo.httpApi.messages().size());
                    String peer = "00000000-0000-4000-8000-000000000002";
                    app.demo.conversation.acceptRemote(new ChatMessage(
                            java.util.UUID.randomUUID().toString(), java.util.UUID.randomUUID().toString(),
                            app.demo.conversation.id, peer, 3,
                            ChatMessage.Type.TEXT,
                            "Mình sẽ mang bản in. Bạn mang máy tính nhé!", java.util.Collections.emptyList(),
                            null, null, false, false, java.util.Collections.emptyList(), false,
                            new ChatMessage.ReceiptCounts(1, 0, 0),
                            java.time.Instant.now(), 1));
                    input.setText("Mình mang laptop");
                });
                capture(prefix + (group ? "group" : "chat"));
                chat.onActivity(a -> {
                    androidx.recyclerview.widget.RecyclerView messages =
                            a.findViewById(R.id.chat_messages);
                    assertEquals(group ? "Đồ án Lập trình Mobile" : "Quốc Bảo",
                            a.<TextView>findViewById(R.id.chat_title).getText().toString());
                    assertEquals(!group, a.findViewById(R.id.chat_audio_call).isShown());
                    assertEquals(!group, a.findViewById(R.id.chat_video_call).isShown());
                    assertEquals(3, messages.getAdapter().getItemCount());
                    androidx.recyclerview.widget.RecyclerView.ViewHolder last = messages.findViewHolderForAdapterPosition(2);
                    assertNotNull(last);
                    android.view.View bubble = last.itemView.findViewById(
                            R.id.chat_message_bubble);
                    assertTrue(bubble.getWidth() <= messages.getWidth() * 0.79f);
                    TextView author = last.itemView.findViewById(R.id.chat_message_author);
                    assertEquals(group, author.isShown());
                    if (group) assertEquals("Quốc Bảo", author.getText().toString());

                });
                if (!group) {
                    int[] location = new int[4];
                    chat.onActivity(a -> {
                        androidx.recyclerview.widget.RecyclerView messages = a.findViewById(R.id.chat_messages);
                        android.view.View row = messages.findViewHolderForAdapterPosition(2).itemView;
                        row.getLocationOnScreen(location);
                        location[2] = row.getWidth();
                        location[3] = row.getHeight();
                    });
                    int y = location[1] + location[3] / 2;
                    inst.getUiAutomation().executeShellCommand("input swipe " + (location[0] + location[2] * 3 / 4)
                            + " " + y + " " + (location[0] + location[2] / 4) + " " + y + " 260").close();
                    Thread.sleep(450);
                    capture(prefix + "reply");
                    chat.onActivity(a -> {
                        assertTrue(a.findViewById(R.id.chat_reply_label).isShown());
                        android.view.View send = a.findViewById(R.id.chat_send);
                        android.graphics.Rect visible = new android.graphics.Rect();
                        assertTrue(send.getGlobalVisibleRect(visible));
                        assertEquals(send.getHeight(), visible.height());
                        assertTrue(send.performClick());
                        assertEquals(3, app.demo.httpApi.messages().size());
                        assertFalse(a.findViewById(R.id.chat_reply_label).isShown());
                    });
                }
            }
        } finally {
            inst.runOnMainSync(SocialFeature::uninstall);
        }
    }

    private void capture(String name) throws Exception {
        inst.waitForIdleSync();
        SystemClock.sleep(500);
        Bitmap bitmap = inst.getUiAutomation().takeScreenshot();
        assertNotNull(bitmap);
        File dir = new File(inst.getTargetContext().getExternalFilesDir(null), "social-device-qa");
        assertTrue(dir.isDirectory() || dir.mkdirs());
        try (FileOutputStream stream = new FileOutputStream(new File(dir, name + ".png"))) {
            assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream));
        } finally { bitmap.recycle(); }
    }
}
