package com.example.androidmessageapp.feature.chat;

import android.app.Application;
import com.example.androidmessageapp.feature.chat.demo.ChatDemo;
import com.example.androidmessageapp.feature.chat.ui.ChatSurfaceSession;
import com.example.androidmessageapp.feature.chat.ui.HostedChatSurfaceFactory;
import com.example.androidmessageapp.core.contracts.ChatSurfaceFactory;
import com.example.androidmessageapp.feature.device.DeviceHost;
import com.example.androidmessageapp.core.network.Api;
import com.example.androidmessageapp.core.network.SessionStore;
import com.example.androidmessageapp.core.network.HostTestSession;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class ChatHostTestApplication extends Application implements DeviceHost,
        com.example.androidmessageapp.feature.identity.IdentityHost, com.example.androidmessageapp.feature.identity.AvatarHost,
        com.example.androidmessageapp.feature.device.ui.DeviceSettingsFragment.SettingsHost {
    ChatDemo.Harness demo;
    final Map<String, String> visible = new HashMap<>();
    final java.util.List<ChatSurfaceFactory.Host> created = new java.util.ArrayList<>();
    private SessionStore store;
    private ChatSurfaceFactory factory;
    final java.util.List<String> identityRequests = new java.util.ArrayList<>();
    Api identityBackend;
    java.util.function.BiFunction<String, Api.Callback, Api.Task> avatarBackend;
    int authenticatedCount;
    int preferencesChangedCount;
    int closeBubblesCount;
    int themeMode;

    void prepareIdentity(boolean authenticated) throws Exception {
        store = HostTestSession.create(UUID.randomUUID().toString());
        if (!authenticated) store.clear();
        identityRequests.clear(); authenticatedCount = 0; identityBackend = null; avatarBackend = null;
    }

    @Override public Api identityApi() {
        return (method, path, body, authenticated, callback) -> {
            identityRequests.add(method + " " + path);
            if (identityBackend != null) return identityBackend.request(method, path, body, authenticated, callback);
            java.util.concurrent.atomic.AtomicBoolean cancelled = new java.util.concurrent.atomic.AtomicBoolean();
            new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
                if (!cancelled.get()) callback.complete(null, new com.example.androidmessageapp.core.network.ApiFailure("NETWORK"));
            });
            return () -> cancelled.set(true);
        };
    }
    @Override public void authenticated() { authenticatedCount++; }
    @Override public void openChat(String id) { throw new AssertionError("Unexpected navigation"); }
    @Override public void openSettings() { throw new AssertionError("Unexpected navigation"); }
    @Override public void openProfile() { throw new AssertionError("Unexpected navigation"); }
    @Override public void logout() { store.clear(); }
    @Override public Api.Task loadAvatar(String id, Api.Callback callback) {
        if (avatarBackend == null) throw new AssertionError("Unexpected avatar");
        return avatarBackend.apply(id, callback);
    }
    @Override public Api.Task uploadAvatar(android.net.Uri uri, Api.Callback callback) { throw new AssertionError("Unexpected avatar"); }

    void prepare() throws Exception {
        prepare(UUID.randomUUID().toString());
    }

    void prepare(String firstRoom) throws Exception {
        String user = UUID.randomUUID().toString();
        demo = ChatDemo.create(user, firstRoom);
        Map<String, ChatDemo.Harness> rooms = new HashMap<>();
        rooms.put(firstRoom, demo);
        store = HostTestSession.create(user);
        store.addCleanup(demo::close);
        visible.clear(); created.clear();
        HostedChatSurfaceFactory delegate = new HostedChatSurfaceFactory(
                id -> {
                    ChatDemo.Harness room = rooms.computeIfAbsent(id, key -> {
                        ChatDemo.Harness extra = ChatDemo.create(user, key);
                        store.addCleanup(extra::close);
                        extra.startRealtime();
                        return extra;
                    });
                    return new HostedChatSurfaceFactory.Binding(room.conversation, room.realtime, null);
                },
                new ChatSurfaceSession.Visibility() {
                    @Override public void setVisible(String surface, String room) { visible.put(surface, room); }
                    @Override public void remove(String surface) { visible.remove(surface); }
                }, context -> null);
        factory = (context, id, host, lifecycle, models) -> {
            created.add(host);
            return delegate.create(context, id, host, lifecycle, models);
        };
        demo.startRealtime();
    }
    @Override public ChatSurfaceFactory chatSurfaces() { return factory; }
    @Override public SessionStore sessionStore() { return store; }
    @Override public Api deviceApi() { throw new AssertionError("Host lifecycle must not send network requests"); }
    @Override public void themeChanged(int mode) { themeMode = mode; }
    @Override public void devicePreferencesChanged() { preferencesChangedCount++; }
    @Override public void closeBubbles() { closeBubblesCount++; }
    @Override public void openConversation(String id) { throw new AssertionError("Unexpected navigation"); }
    @Override public void incomingCall(Map<String, String> payload) { throw new AssertionError("Unexpected call"); }
}
