package com.example.androidmessageapp.shell.social;

import android.content.Context;
import android.content.Intent;
import com.example.androidmessageapp.foundation.contracts.*;
import com.example.androidmessageapp.shell.social.ui.SocialActivity;
import com.example.androidmessageapp.feature.conversations.ConversationsRuntime;
import com.example.androidmessageapp.feature.calls.CallsRuntime;
import java.util.EnumSet;

public final class SocialFeature implements CallEntry, IncomingCallHandler {
    private static SocialGraph graph;
    private static final java.util.Set<RouteRegistry> registered = java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());
    private static final java.util.Map<String, Navigator.PickResult> pickers = new java.util.HashMap<>();
    private SocialFeature() { }
    public static synchronized SocialFeature install(Context context, SocialGraph value, RouteRegistry registry) {
        if (graph != null && !graph.isClosed()) throw new IllegalStateException("Social is already installed for this session");
        graph = value;
        ConversationsRuntime.install(value); CallsRuntime.install(value);
        Context app = context.getApplicationContext();
        if (registered.add(registry)) for (Route.Name name : EnumSet.of(Route.Name.Conversations, Route.Name.GroupDetails,
                Route.Name.CreatePoll, Route.Name.PollDetails, Route.Name.PickConversation,
                Route.Name.StartCall, Route.Name.Call, Route.Name.CallHistory)) {
            registry.register(name, route -> {
                // Cancellation can remove the callback after routing was queued.
                if (route.name == Route.Name.PickConversation) synchronized (SocialFeature.class) {
                    if (!pickers.containsKey(route.id)) return;
                }
                try { app.startActivity(SocialActivity.intent(app, route).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
                catch (RuntimeException navigationFailure) {
                    if (route.name == Route.Name.PickConversation) deliverPicker(route.id, null);
                    throw navigationFailure;
                }
            });
        }
        return new SocialFeature();
    }
    public static synchronized SocialGraph current() { return graph; }
    public static synchronized void uninstall() { if (graph != null) graph.close(); graph = null; for (Navigator.PickResult cb : new java.util.ArrayList<>(pickers.values())) cb.complete(null); pickers.clear(); }
    public void pickConversation(String requestId, Navigator.PickResult callback) {
        com.example.androidmessageapp.feature.social.core.InputRules.id(requestId);
        java.util.Objects.requireNonNull(callback, "callback");
        SocialGraph owner = require();
        boolean duplicate;
        synchronized (SocialFeature.class) {
            if (graph != owner || owner.isClosed()) throw new IllegalStateException("Social not installed");
            duplicate = pickers.containsKey(requestId);
            if (!duplicate) pickers.put(requestId, callback);
        }
        if (duplicate) { callback.complete(null); return; }
        try { owner.navigator.open(Route.of(Route.Name.PickConversation, requestId)); }
        catch (RuntimeException navigationFailure) {
            boolean cancelled;
            synchronized (SocialFeature.class) {
                cancelled = pickers.get(requestId) == callback;
                if (cancelled) pickers.remove(requestId);
            }
            if (cancelled) callback.complete(null);
            throw navigationFailure;
        }
    }
    public static synchronized void deliverPicker(String requestId, String id) { Navigator.PickResult cb = pickers.remove(requestId); if (cb != null) cb.complete(id); }
    static synchronized void graphClosed(SocialGraph value) {
        if (graph != value) return;
        java.util.List<Navigator.PickResult> callbacks = new java.util.ArrayList<>(pickers.values()); pickers.clear();
        for (Navigator.PickResult callback : callbacks) callback.complete(null);
    }
    @Override public void start(String conversationId, String mode) { require().navigator.open(new Route(Route.Name.StartCall, conversationId, mode)); }
    @Override public void open(String callId) { require().navigator.open(Route.of(Route.Name.Call, callId)); }
    @Override public void handle(java.util.Map<String, String> pushPayload) { SocialGraph value = current(); if (value != null && !value.isClosed()) value.incoming.handle(pushPayload); }
    private SocialGraph require() { SocialGraph value = current(); if (value == null || value.isClosed()) throw new IllegalStateException("Social not installed"); return value; }
}
