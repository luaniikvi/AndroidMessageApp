package com.example.androidmessageapp.chat;

import android.app.Application;
import com.example.androidmessageapp.chat.demo.ChatDemo;
import com.example.androidmessageapp.chat.view.ChatSurfaceSession;
import com.example.androidmessageapp.chat.view.HostedChatSurfaceFactory;
import com.example.androidmessageapp.foundation.contracts.ChatSurfaceFactory;
import com.example.member3.device.DeviceHost;
import com.example.member3.network.Api;
import com.example.member3.network.SessionStore;
import com.example.member3.network.HostTestSession;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class ChatHostTestApplication extends Application implements DeviceHost {
    ChatDemo.Harness demo;
    final Map<String, String> visible = new HashMap<>();
    final java.util.List<ChatSurfaceFactory.Host> created = new java.util.ArrayList<>();
    private SessionStore store;
    private ChatSurfaceFactory factory;

    void prepare() throws Exception {
        String user = UUID.randomUUID().toString();
        demo = ChatDemo.create(user, UUID.randomUUID().toString());
        store = HostTestSession.create(user);
        store.addCleanup(demo::close);
        visible.clear(); created.clear();
        HostedChatSurfaceFactory delegate = new HostedChatSurfaceFactory(
                id -> new HostedChatSurfaceFactory.Binding(demo.conversation, demo.realtime, null),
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
    @Override public void themeChanged(int mode) { }
    @Override public void openConversation(String id) { throw new AssertionError("Unexpected navigation"); }
    @Override public void incomingCall(Map<String, String> payload) { throw new AssertionError("Unexpected call"); }
}
