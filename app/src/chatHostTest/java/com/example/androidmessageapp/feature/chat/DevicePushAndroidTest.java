package com.example.androidmessageapp.feature.chat;

import com.example.androidmessageapp.feature.device.data.DeviceSettings;
import com.example.androidmessageapp.feature.device.platform.DeviceCoordinator;
import android.app.NotificationManager;
import android.content.Context;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.androidmessageapp.core.contracts.ChatSurfaceFactory;
import com.example.androidmessageapp.feature.device.*;
import com.example.androidmessageapp.core.network.*;
import java.util.*;
import org.json.JSONObject;
import org.junit.Test;
import static org.junit.Assert.*;

/** Synthetic provider/API only; exercises actual notification manager and coordinator. */
public class DevicePushAndroidTest {
    private final android.app.Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
    private final Context context = instrumentation.getTargetContext();
    private final List<Api.Callback> requests = new ArrayList<>();
    private final List<Map<String,String>> calls = new ArrayList<>();
    private SessionStore store;
    private DeviceCoordinator device;
    private String actor;
    private final String conversation = UUID.randomUUID().toString();
    private Map<String,String> message() {
        Map<String,String> payload = new HashMap<>();
        payload.put("version", "1"); payload.put("type", "message");
        payload.put("eventId", UUID.randomUUID().toString()); payload.put("messageId", UUID.randomUUID().toString());
        payload.put("conversationId", conversation); payload.put("senderId", UUID.randomUUID().toString());
        return payload;
    }
    private void main(Runnable action) { instrumentation.runOnMainSync(action); }
    private void start() throws Exception {
        instrumentation.getUiAutomation().executeShellCommand("pm grant " + context.getPackageName()
                + " android.permission.POST_NOTIFICATIONS").close();
        actor = UUID.randomUUID().toString();
        main(() -> {
            try { store = HostTestSession.create(actor); }
            catch (Exception failure) { throw new AssertionError(failure); }
        });
        new DeviceSettings(context).set("notifications", true);
        main(() -> device = new DeviceCoordinator(context, new DeviceHost() {
            public SessionStore sessionStore() { return store; }
            public Api deviceApi() { return (method,path,body,auth,callback) -> { requests.add(callback); return () -> {}; }; }
            public void logout() { store.clear(); }
            public void themeChanged(int mode) { }
            public void openConversation(String id) { }
            public ChatSurfaceFactory chatSurfaces() { return null; }
            public void incomingCall(Map<String,String> payload) { calls.add(payload); }
        }));
    }
    private void response(int index, boolean muted) throws Exception {
        JSONObject conv = new JSONObject().put("id", conversation).put("title", "Synthetic push")
                .put("preferences", new JSONObject().put("muted", muted));
        main(() -> requests.get(index).complete(conv, null)); instrumentation.waitForIdleSync();
    }
    private int notifications() { return context.getSystemService(NotificationManager.class).getActiveNotifications().length; }
    @Test public void messageBoundaryChecksMuteVisibilityDedupAndLogout() throws Exception {
        start();
        try {
            Map<String,String> malformed = message(); malformed.put("senderId", "invalid");
            main(() -> device.dispatch(malformed)); assertTrue(requests.isEmpty());
            Map<String,String> self = message(); self.put("senderId", actor);
            main(() -> device.dispatch(self)); assertTrue(requests.isEmpty());
            Map<String,String> muted = message(); main(() -> device.dispatch(muted)); response(0, true);
            assertEquals(0, notifications());
            Map<String,String> visible = message();
            main(() -> { device.setVisibleConversations(List.of(conversation)); device.dispatch(visible); }); response(1, false);
            assertEquals(0, notifications());
            main(() -> { device.setVisibleConversations(List.of()); device.dispatch(visible); }); response(2, false);
            assertEquals("visible message remains deduplicated", 0, notifications());
            Map<String,String> background = message(); main(() -> device.dispatch(background)); response(3, false);
            assertEquals(1, notifications());
            main(() -> device.dispatch(background)); response(4, false); assertEquals(1, notifications());
            Map<String,String> pending = message(); main(() -> device.dispatch(pending));
            main(store::clear); instrumentation.waitForIdleSync(); response(5, false);
            assertEquals(0, notifications());
            main(() -> device.dispatch(message())); assertEquals(6, requests.size());
        } finally { main(device::close); main(store::clear); }
    }
    @Test public void onlyValidCallsReachVerifiedHandler() throws Exception {
        start();
        try {
            Map<String,String> call = message(); call.put("type", "call.incoming");
            main(() -> device.dispatch(call)); assertTrue(calls.isEmpty());
            call.put("callId", UUID.randomUUID().toString());
            main(() -> device.dispatch(call)); assertEquals(1, calls.size()); assertTrue(requests.isEmpty());
            call.put("type", "call.ended"); main(() -> device.dispatch(call)); assertEquals(2, calls.size());
            main(store::clear); main(() -> device.dispatch(call)); assertEquals(2, calls.size());
        } finally { main(device::close); main(store::clear); }
    }
}
