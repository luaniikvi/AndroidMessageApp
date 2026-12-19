package com.example.androidmessageapp.di;

import android.content.Context;
import android.os.Looper;
import com.example.androidmessageapp.data.local.AppDatabase;
import com.example.androidmessageapp.feature.chat.data.offline.FileOfflineChatStore;
import com.example.androidmessageapp.feature.chat.data.ChatSession;
import com.example.androidmessageapp.feature.chat.ui.HostedChatSurfaceFactory;
import com.example.androidmessageapp.feature.conversations.groups.data.HttpPeopleSource;
import com.example.androidmessageapp.data.social.SocialApi;
import com.example.androidmessageapp.core.contracts.*;
import com.example.androidmessageapp.core.network.*;
import java.time.Clock;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;

/** One authenticated application's feature binding. Close before retry or replacement.
 * The Application owns the HTTP client/executors and installs a new shell for each binding.
 */
public final class ProductionSession implements AutoCloseable {
    private static final java.util.concurrent.ConcurrentHashMap<SessionStore, ProductionSession> ACTIVE =
            new java.util.concurrent.ConcurrentHashMap<>();
    private final SessionStore sessions;
    private final long identity;
    private final AtomicBoolean closed = new AtomicBoolean();
    private final Runnable cleanup = this::close;
    private final HttpTransportAdapter transport;
    private final SocialApi peopleApi;
    private final HttpPeopleSource people;
    public final ChatSession chat;
    public final AvatarGateway avatars;

    public ProductionSession(Context context, SessionStore sessions, HttpApi api,
            Executor io, Executor main) {
        if (Looper.myLooper() != Looper.getMainLooper())
            throw new IllegalStateException("Feature binding requires main thread");
        this.sessions = sessions;
        api.sessionOrigin(sessions);
        synchronized (sessions) {
            if (!sessions.snapshot().authenticated) throw new IllegalStateException("No session");
            if (ACTIVE.containsKey(sessions)) throw new IllegalStateException("Feature binding already open");
            identity = sessions.identityEpoch();
            transport = new HttpTransportAdapter(api).forCurrentSession();
            peopleApi = new SocialApi(transport, io, main);
            people = new HttpPeopleSource(peopleApi);
            avatars = new AvatarGateway(context, api, sessions);
            try { chat = ChatSession.open(sessions, api, io, main, Clock.systemUTC(),
                    new FileOfflineChatStore(new java.io.File(context.getNoBackupFilesDir(), "chat-offline"),
                            AppDatabase.getInstance(context)), context); }
            catch (RuntimeException failure) {
                peopleApi.close(); avatars.close(); throw failure;
            }
            if (com.example.androidmessageapp.BuildConfig.DEBUG) {
                chat.realtime.addConnectionListener(state -> android.util.Log.d("ChatConnection", state.name()));
            }
            sessions.addCleanup(cleanup);
            ACTIVE.put(sessions, this);
        }
    }

    public boolean isActive() {
        return !closed.get() && sessions.identityEpoch() == identity && chat.isActive();
    }

    /** Current owned binding, resolved on each route/surface rather than cached across accounts. */
    public static ProductionSession current(SessionStore sessions) {
        ProductionSession value = ACTIVE.get(sessions);
        if (value == null) throw new IllegalStateException("Feature binding unavailable");
        value.requireActive();
        return value;
    }

    public ShellBootstrap.Dependencies dependencies(SessionProvider provider,
            Map<Route.Name, RouteRegistry.Entry> entries) {
        requireActive();
        return new ShellBootstrap.Dependencies(provider, transport, chat.client, avatars, people, entries);
    }

    /** Resolve per surface; never keep an Activity or reuse an earlier account's binding. */
    public HostedChatSurfaceFactory.Binding chatBinding(String conversationId) {
        requireActive();
        return new HostedChatSurfaceFactory.Binding(
                chat.repository.conversation(chat.scope, conversationId), chat.realtime, chat);
    }

    private void requireActive() {
        if (!isActive()) throw new IllegalStateException("Feature binding closed");
    }

    @Override public void close() {
        if (!closed.compareAndSet(false, true)) return;
        sessions.removeCleanup(cleanup);
        ACTIVE.remove(sessions, this);
        // Fence people callbacks and view work as well as the shared socket/repository.
        try { peopleApi.close(); }
        finally { try { avatars.close(); } finally { chat.close(); } }
    }
}
