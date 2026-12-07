package com.example.androidmessageapp.feature.n4;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.os.Handler;
import android.os.Looper;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.*;
import com.example.androidmessageapp.foundation.contracts.*;
import com.example.androidmessageapp.feature.calls.core.CallController;
import com.example.androidmessageapp.feature.calls.data.CallRepository;
import com.example.androidmessageapp.feature.calls.media.*;
import com.example.androidmessageapp.feature.calls.platform.*;
import com.example.androidmessageapp.feature.conversations.data.ConversationRepository;
import com.example.androidmessageapp.feature.groups.data.*;
import com.example.androidmessageapp.feature.n4.core.InputRules;
import com.example.androidmessageapp.feature.n4.data.*;
import com.example.androidmessageapp.feature.polls.data.PollRepository;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** N4 composition root. Host owns the implementations of all shared ports. */
public final class N4Graph implements AutoCloseable {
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
    public final N4Events events;
    public final CallController calls;
    public final VerifiedIncomingCalls incoming;
    public final CallNotifications notifications;
    public final MutableLiveData<Boolean> valid = new MutableLiveData<>(true);
    private final N4Api api;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Observer<SessionProvider.SessionState> sessionObserver;
    private final Observer<RealtimeClient.ConnectionState> connectionObserver;
    private final Observer<org.json.JSONObject> eventObserver;
    private int visibleHosts;
    private boolean closed;
    private N4Graph(Context context, SessionProvider session, HttpTransport transport, RealtimeClient realtime,
                    Navigator navigator, AttachmentGateway attachments, PeopleSource people, boolean demo, MediaEngine.Factory factory) {
        SessionProvider.SessionState initial = Objects.requireNonNull(session.observeSession().getValue(), "Session baseline");
        if (!initial.authenticated) throw new IllegalStateException("AUTH_REQUIRED");
        actorId = InputRules.id(initial.userId); InputRules.id(initial.sessionId);
        this.demo = demo; this.session = session; this.realtime = realtime; this.navigator = navigator;
        this.attachments = attachments; this.people = people;
        Handler main = new Handler(Looper.getMainLooper());
        api = new N4Api(transport, worker, main::post);
        conversations = new ConversationRepository(api); groups = new GroupRepository(api, actorId);
        polls = new PollRepository(api); callRepository = new CallRepository(api); events = new N4Events(realtime, main::post);
        notifications = new CallNotifications(context);
        Context app = context.getApplicationContext();
        calls = new CallController(actorId, callRepository, realtime, events, factory, new CallController.Host() {
            public boolean foreground() { return visibleHosts > 0; }
            public void startService(String mode) {
                ContextCompat.startForegroundService(app, new Intent(app, N4CallService.class).putExtra("mode", mode));
            }
            public void stopService() { app.stopService(new Intent(app, N4CallService.class)); }
            public void dismissIncoming(String id) { notifications.dismiss(id); }
        });
        incoming = new VerifiedIncomingCalls(actorId, callRepository, notifications, events);
        sessionObserver = state -> {
            if (state == null || !state.authenticated || !actorId.equals(state.userId) || !initial.sessionId.equals(state.sessionId)) close();
        };
        connectionObserver = state -> { if (state == RealtimeClient.ConnectionState.CONNECTED) events.reconnect(); };
        eventObserver = e -> { if (e != null && "session.revoked".equals(e.optString("type")) && initial.sessionId.equals(e.optJSONObject("data").optString("sessionId"))) close(); };
        session.observeSession().observeForever(sessionObserver); realtime.connectionState().observeForever(connectionObserver); events.changes().observeForever(eventObserver);
    }
    public static N4Graph integration(Context context, SessionProvider session, HttpTransport transport, RealtimeClient realtime,
                                      Navigator navigator, AttachmentGateway attachments, PeopleSource people) {
        Context app = context.getApplicationContext();
        return new N4Graph(app, session, transport, realtime, navigator, attachments, people, false, () -> new WebRtcMediaEngine(app));
    }
    public static N4Graph demo(Context context, SessionProvider session, HttpTransport transport, RealtimeClient realtime,
                               Navigator navigator, AttachmentGateway attachments, PeopleSource people, MediaEngine.Factory media) {
        if ((context.getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) == 0) throw new IllegalStateException("Demo requires debug build");
        return new N4Graph(context, session, transport, realtime, navigator, attachments, people, true, media);
    }
    public void hostVisible(boolean visible) { visibleHosts = Math.max(0, visibleHosts + (visible ? 1 : -1)); }
    public boolean isClosed() { return closed; }
    @Override public void close() {
        if (closed) return; closed = true;
        session.observeSession().removeObserver(sessionObserver); realtime.connectionState().removeObserver(connectionObserver); events.changes().removeObserver(eventObserver);
        incoming.close(); calls.close(); events.close(); api.close(); worker.shutdown(); valid.setValue(false); N4Feature.graphClosed(this);
    }
}
