package com.example.androidmessageapp.di;

import com.example.androidmessageapp.navigation.ShellActivity;
import com.example.androidmessageapp.navigation.ShellNavigator;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.Observer;
import com.example.androidmessageapp.core.contracts.*;
import com.example.androidmessageapp.feature.conversations.groups.data.PeopleSource;
import com.example.androidmessageapp.di.SocialFeature;
import com.example.androidmessageapp.di.SocialGraph;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Social composition root. The host calls install from Application on the main thread
 * with the real N3/N5 ports. Session restoration may finish after install. No fake
 * session, HTTP, realtime or media is created by this production shell.
 */
public final class ShellBootstrap implements AutoCloseable {
    public enum State { NEEDS_SESSION, READY, INTEGRATION_UNAVAILABLE }
    public enum LogoutState { IDLE, PENDING, FAILED }
    private static ShellBootstrap current;
    private final Context context;
    private final Dependencies dependencies;
    private final ShellNavigator navigator;
    private final MutableLiveData<State> state = new MutableLiveData<>(State.NEEDS_SESSION);
    private final MutableLiveData<RuntimeException> logoutFailure = new MutableLiveData<>();
    private final MutableLiveData<LogoutState> logout = new MutableLiveData<>(LogoutState.IDLE);
    private final Observer<SessionProvider.SessionState> sessionObserver;
    private SocialGraph graph;
    private SocialFeature feature;
    private Observer<Boolean> graphObserver;
    private String sessionKey;
    private boolean initialized;
    private boolean closed;

    /** Entries must use application scope and may not retain a destroyed Activity. */
    public static final class Dependencies {
        public final SessionProvider session;
        public final HttpTransport transport;
        public final RealtimeClient realtime;
        public final AttachmentGateway attachments;
        public final PeopleSource people;
        private final Map<Route.Name, RouteRegistry.Entry> entries;

        public Dependencies(SessionProvider session, HttpTransport transport, RealtimeClient realtime,
                            AttachmentGateway attachments, PeopleSource people,
                            Map<Route.Name, RouteRegistry.Entry> externalEntries) {
            this.session = Objects.requireNonNull(session, "session");
            this.transport = Objects.requireNonNull(transport, "transport");
            this.realtime = Objects.requireNonNull(realtime, "realtime");
            this.attachments = Objects.requireNonNull(attachments, "attachments");
            this.people = Objects.requireNonNull(people, "people");
            Map<Route.Name, RouteRegistry.Entry> copy = new EnumMap<>(Route.Name.class);
            for (Map.Entry<Route.Name, RouteRegistry.Entry> entry : Objects.requireNonNull(externalEntries, "externalEntries").entrySet()) {
                Route.Name name = entry.getKey();
                if (name != Route.Name.Auth && name != Route.Name.Profile && name != Route.Name.People
                        && name != Route.Name.Settings && name != Route.Name.Chat) {
                    throw new IllegalArgumentException("External entry must belong to identity/device/chat");
                }
                copy.put(name, Objects.requireNonNull(entry.getValue(), "entry"));
            }
            entries = Collections.unmodifiableMap(copy);
        }
    }

    private ShellBootstrap(Context context, Dependencies dependencies) {
        this.context = context.getApplicationContext();
        this.dependencies = dependencies;
        Handler main = new Handler(Looper.getMainLooper());
        navigator = new ShellNavigator(route -> this.context.startActivity(ShellActivity.placeholder(this.context, route)), main::post);
        dependencies.entries.forEach(navigator::register);
        sessionObserver = this::sessionChanged;
    }

    public static ShellBootstrap install(Context context, Dependencies dependencies) {
        mainThread();
        if (current != null && !current.closed) throw new IllegalStateException("Shell already installed");
        ShellBootstrap value = new ShellBootstrap(Objects.requireNonNull(context, "context"), Objects.requireNonNull(dependencies, "dependencies"));
        current = value;
        // Installation can run inside this LiveData's login notification. An observer added
        // during dispatch receives its baseline only after this call returns, so initialize
        // from the current snapshot before the caller checks READY. sessionKey deduplicates it.
        value.sessionChanged(value.dependencies.session.observeSession().getValue());
        value.dependencies.session.observeSession().observeForever(value.sessionObserver);
        return value;
    }

    public static ShellBootstrap current() { return current; }
    public ShellNavigator navigator() { return navigator; }
    public LiveData<State> state() { return state; }

    /** Durable-clear failure after the account was already fenced; never silently dropped. */
    public LiveData<RuntimeException> logoutFailure() { return logoutFailure; }

    /** PENDING while the durable credential wipe runs off-main; FAILED when it must be retried. */
    public LiveData<LogoutState> logoutState() { return logout; }

    public void logoutFailed(RuntimeException failure) {
        if (failure == null) return;
        new Handler(Looper.getMainLooper()).post(() -> {
            android.util.Log.e("ShellBootstrap", "Logout persistence failed");
            if (!closed) logoutFailure.setValue(failure);
        });
    }
    public SessionProvider.SessionState session() { return dependencies.session.observeSession().getValue(); }

    /** Retry a failed composition only; logout and session revocation remain blocked. */
    public boolean retryIntegration() {
        mainThread();
        if (closed || state.getValue() != State.INTEGRATION_UNAVAILABLE) return false;
        initialized = false;
        sessionChanged(dependencies.session.observeSession().getValue());
        return true;
    }

    private void sessionChanged(SessionProvider.SessionState value) {
        if (closed) return;
        String key = key(value);
        if (initialized && Objects.equals(sessionKey, key)) return;
        // A fresh authenticated session supersedes a previously failed logout UI.
        if (key != null && logout.getValue() != LogoutState.IDLE) logout.setValue(LogoutState.IDLE);
        initialized = true; sessionKey = key;
        detachFeature(); navigator.sessionChanged(false);
        if (key == null) { state.setValue(State.NEEDS_SESSION); return; }
        SocialGraph existing = SocialFeature.current();
        if (existing != null && !existing.isClosed()) { state.setValue(State.INTEGRATION_UNAVAILABLE); return; }
        try {
            graph = SocialGraph.integration(context, dependencies.session, dependencies.transport,
                    dependencies.realtime, navigator, dependencies.attachments, dependencies.people);
            feature = SocialFeature.install(context, graph, navigator);
            navigator.sessionChanged(true); navigator.picker(feature::pickConversation);
            SocialGraph installed = graph;
            graphObserver = valid -> {
                if (Boolean.TRUE.equals(valid) || graph != installed || closed) return;
                detachFeature(); navigator.sessionChanged(false); state.setValue(State.NEEDS_SESSION);
            };
            installed.valid.observeForever(graphObserver);
            if (graph == installed && !installed.isClosed()) state.setValue(State.READY);
        } catch (RuntimeException integrationFailure) {
            detachFeature(); navigator.sessionChanged(false); state.setValue(State.INTEGRATION_UNAVAILABLE);
        }
    }

    public void logout() {
        mainThread();
        if (closed) return;
        // Keep this session key blocked even if an asynchronous provider briefly emits it again.
        detachFeature(); navigator.sessionChanged(false); state.setValue(State.NEEDS_SESSION);
        if (logout.getValue() == LogoutState.PENDING) return;
        runLogout();
    }

    /** Retry the durable credential wipe after a reported failure; never reopens the session. */
    public void retryLogout() {
        mainThread();
        if (closed || logout.getValue() != LogoutState.FAILED) return;
        runLogout();
    }

    private void runLogout() {
        logout.setValue(LogoutState.PENDING);
        dependencies.session.logout(failure -> new Handler(Looper.getMainLooper()).post(() -> {
            if (closed) return;
            if (failure == null) { logout.setValue(LogoutState.IDLE); return; }
            logout.setValue(LogoutState.FAILED);
            logoutFailed(failure);
        }));
    }

    public void incoming(Map<String, String> payload) {
        mainThread();
        if (!closed && feature != null && graph != null && !graph.isClosed()) feature.handle(payload);
    }

    private void detachFeature() {
        SocialGraph previous = graph; graph = null; feature = null;
        if (previous == null) return;
        if (graphObserver != null) previous.valid.removeObserver(graphObserver);
        graphObserver = null;
        if (SocialFeature.current() == previous) SocialFeature.uninstall();
        else previous.close();
    }

    @Override public void close() {
        mainThread();
        if (closed) return;
        closed = true;
        dependencies.session.observeSession().removeObserver(sessionObserver);
        detachFeature(); navigator.close(); state.setValue(State.NEEDS_SESSION);
        if (current == this) current = null;
    }

    private static String key(SessionProvider.SessionState value) {
        if (value == null || !value.authenticated || !uuid(value.userId) || !uuid(value.sessionId)) return null;
        return value.userId.toLowerCase(java.util.Locale.ROOT) + "/" + value.sessionId.toLowerCase(java.util.Locale.ROOT);
    }

    private static boolean uuid(String value) {
        try { return value != null && UUID.fromString(value).toString().equalsIgnoreCase(value); }
        catch (IllegalArgumentException malformed) { return false; }
    }

    private static void mainThread() {
        if (Looper.myLooper() != Looper.getMainLooper()) throw new IllegalStateException("Shell must run on the main thread");
    }
}
