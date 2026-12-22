package com.example.androidmessageapp.di;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.os.Handler;
import android.os.Looper;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.*;
import com.example.androidmessageapp.core.contracts.*;
import com.example.androidmessageapp.feature.calls.core.CallController;
import com.example.androidmessageapp.feature.calls.data.CallRepository;
import com.example.androidmessageapp.feature.calls.data.CallHistoryCache;
import com.example.androidmessageapp.data.local.AppDatabase;
import com.example.androidmessageapp.data.local.dao.ChatCacheDao;
import com.example.androidmessageapp.feature.calls.media.*;
import com.example.androidmessageapp.feature.calls.platform.*;
import com.example.androidmessageapp.feature.conversations.data.ConversationRepository;
import com.example.androidmessageapp.feature.conversations.ConversationsHost;
import com.example.androidmessageapp.feature.conversations.ConversationsRuntime;
import com.example.androidmessageapp.feature.calls.CallsHost;
import com.example.androidmessageapp.feature.calls.CallsRuntime;
import com.example.androidmessageapp.navigation.SocialActivity;
import com.example.androidmessageapp.navigation.SocialViewModelFactory;
import com.example.androidmessageapp.feature.conversations.groups.data.*;
import com.example.androidmessageapp.data.social.rules.InputRules;
import com.example.androidmessageapp.data.social.*;
import com.example.androidmessageapp.feature.conversations.polls.data.PollRepository;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Social composition root. Host owns the implementations of all shared ports. */
public final class SocialGraph implements AutoCloseable, ConversationsHost, CallsHost {
    public final String actorId;
    public final boolean demo;
    public final SessionProvider session;
    public final Navigator navigator;
    public final AttachmentGateway attachments;
    public final PeopleSource people;
    public final RealtimeClient realtime;
    public final ConversationRepository conversations;
    public final GroupRepository groups;
    public final PollRepository polls;
    public final CallRepository callRepository;
    public final CallHistoryCache callHistoryCache;
    public final SocialEvents events;
    public final CallController calls;
    public final VerifiedIncomingCalls incoming;
    public final CallNotifications notifications;
    public final MutableLiveData<Boolean> valid = new MutableLiveData<>(true);
    private final SocialApi api;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Observer<SessionProvider.SessionState> sessionObserver;
    private final Observer<RealtimeClient.ConnectionState> connectionObserver;
    private final Observer<org.json.JSONObject> eventObserver;
    private int visibleHosts;
    private boolean closed;
    private SocialGraph(Context context, SessionProvider session, HttpTransport transport, RealtimeClient realtime,
                    Navigator navigator, AttachmentGateway attachments, PeopleSource people, boolean demo, MediaEngine.Factory factory) {
        SessionProvider.SessionState initial = Objects.requireNonNull(session.observeSession().getValue(), "Session baseline");
        if (!initial.authenticated) throw new IllegalStateException("AUTH_REQUIRED");
        actorId = InputRules.id(initial.userId); InputRules.id(initial.sessionId);
        this.demo = demo; this.session = session; this.realtime = realtime; this.navigator = navigator;
        this.attachments = attachments; this.people = people;
        Handler main = new Handler(Looper.getMainLooper());
        api = new SocialApi(transport, worker, main::post);
        java.net.URI endpoint = java.net.URI.create(com.example.androidmessageapp.BuildConfig.API_BASE_URL);
        String server = endpoint.getScheme() + "://" + endpoint.getRawAuthority();
        ChatCacheDao cache = demo ? null : AppDatabase.getInstance(context).chatCacheDao();
        conversations = new ConversationRepository(api, cache, server, actorId, worker);
        callHistoryCache = demo ? null : new CallHistoryCache(cache, server, actorId, worker);
        groups = new GroupRepository(api, actorId);
        polls = new PollRepository(api); callRepository = new CallRepository(api); events = new SocialEvents(realtime, main::post);
        conversations.timeline = new com.example.androidmessageapp.feature.conversations.data.TimelineDetails(
                actorId, server, cache, callHistoryCache, groups, callRepository, worker);
        notifications = new CallNotifications(context);
        Context app = context.getApplicationContext();
        calls = new CallController(actorId, callRepository, realtime, events, factory, new CallController.Host() {
            public boolean foreground() { return visibleHosts > 0; }
            public void startService(String mode) {
                ContextCompat.startForegroundService(app, new Intent(app, CallService.class).putExtra("mode", mode));
            }
            public void stopService() { app.stopService(new Intent(app, CallService.class)); }
            public void dismissIncoming(String id) { notifications.dismiss(id); }
        });
        incoming = new VerifiedIncomingCalls(actorId, callRepository, notifications, events);
        sessionObserver = state -> {
            if (state == null || !state.authenticated || !actorId.equals(state.userId) || !initial.sessionId.equals(state.sessionId)) close();
        };
        connectionObserver = state -> { if (state == RealtimeClient.ConnectionState.CONNECTED) events.reconnect(); };
        eventObserver = e -> {
            if (e == null) return;
            org.json.JSONObject data = e.optJSONObject("data");
            if (data == null) return;
            if ("session.revoked".equals(e.optString("type")) && initial.sessionId.equals(data.optString("sessionId"))) close();
            if ("membership.changed".equals(e.optString("type")) && actorId.equals(data.optString("userId"))
                    && "REMOVED".equals(data.optString("action"))) {
                conversations.invalidateInbox();
                conversations.timeline.forget(data.optString("conversationId"));
            } else if ("membership.changed".equals(e.optString("type")) || "call.updated".equals(e.optString("type"))) {
                conversations.timeline.changed(data.optString("conversationId", e.optString("conversationId")));
            }
        };
        session.observeSession().observeForever(sessionObserver); realtime.connectionState().observeForever(connectionObserver); events.changes().observeForever(eventObserver);
    }
    public static SocialGraph integration(Context context, SessionProvider session, HttpTransport transport, RealtimeClient realtime,
                                      Navigator navigator, AttachmentGateway attachments, PeopleSource people) {
        Context app = context.getApplicationContext();
        return new SocialGraph(app, session, transport, realtime, navigator, attachments, people, false, () -> new WebRtcMediaEngine(app));
    }
    public static SocialGraph demo(Context context, SessionProvider session, HttpTransport transport, RealtimeClient realtime,
                               Navigator navigator, AttachmentGateway attachments, PeopleSource people, MediaEngine.Factory media) {
        if ((context.getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) == 0) throw new IllegalStateException("Demo requires debug build");
        return new SocialGraph(context, session, transport, realtime, navigator, attachments, people, true, media);
    }
    public void hostVisible(boolean visible) { visibleHosts = Math.max(0, visibleHosts + (visible ? 1 : -1)); }
    @Override public String actorId() { return actorId; }
    @Override public boolean demo() { return demo; }
    @Override public SessionProvider session() { return session; }
    @Override public Navigator navigator() { return navigator; }
    @Override public AttachmentGateway attachments() { return attachments; }
    @Override public PeopleSource people() { return people; }
    @Override public RealtimeClient realtime() { return realtime; }
    @Override public ConversationRepository conversations() { return conversations; }
    @Override public GroupRepository groups() { return groups; }
    @Override public PollRepository polls() { return polls; }
    @Override public SocialEvents events() { return events; }
    @Override public CallRepository callRepository() { return callRepository; }
    @Override public CallController calls() { return calls; }
    @Override public CallNotifications notifications() { return notifications; }
    @Override public LiveData<Boolean> valid() { return valid; }
    @Override public ViewModelProvider.Factory factory(androidx.savedstate.SavedStateRegistryOwner owner, Route route) {
        return new SocialViewModelFactory(owner, this, route);
    }
    @Override public void deliverPicker(String requestId, String conversationIdOrNull) { SocialFeature.deliverPicker(requestId, conversationIdOrNull); }
    @Override public Intent routeIntent(Context context, Route route) { return SocialActivity.intent(context, route); }
    public boolean isClosed() { return closed; }
    @Override public void close() {
        if (closed) return; closed = true;
        session.observeSession().removeObserver(sessionObserver); realtime.connectionState().removeObserver(connectionObserver); events.changes().removeObserver(eventObserver);
        conversations.timeline.close();
        incoming.close(); calls.close(); events.close(); api.close(); worker.shutdown(); valid.setValue(false); SocialFeature.graphClosed(this);
        ConversationsRuntime.clear(this); CallsRuntime.clear(this);
    }
}
