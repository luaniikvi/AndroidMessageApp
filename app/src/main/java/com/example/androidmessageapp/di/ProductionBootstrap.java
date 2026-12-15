package com.example.androidmessageapp.di;

import android.content.Context;
import android.os.Looper;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.Observer;
import com.example.androidmessageapp.core.contracts.*;
import com.example.androidmessageapp.core.network.*;
import java.util.Map;
import java.util.concurrent.Executor;

/** Application-owned startup. Restore on storage worker; bind and dispose shells on main.
 * Anonymous authentication is owned by the Application, outside the authenticated shell.
 */
public final class ProductionBootstrap implements AutoCloseable {
    public enum State { RESTORING, ANONYMOUS, READY, FAILED, CLOSED }
    public interface Restore { void run() throws Exception; }
    public interface Binding { void close(); }
    public interface Factory { Binding open(); }
    private final SessionStore sessions;
    private final Executor storage;
    private final Executor main;
    private final Restore restore;
    private final Factory factory;
    private final MutableLiveData<State> state = new MutableLiveData<>(State.RESTORING);
    private final Observer<SessionProvider.SessionState> observer = ignored -> reconcile();
    private Binding binding;
    private long identity = -1;
    private long attempt;
    private boolean started;
    private boolean restored;
    private boolean observing;
    private volatile boolean closed;

    public ProductionBootstrap(Context context, SessionStore sessions, HttpApi api,
            SessionProviderAdapter provider,
            Executor storage, Executor io, Executor main,
            Map<Route.Name, RouteRegistry.Entry> entries) {
        this(context, sessions, api, provider, storage, io, main, entries, () -> { });
    }

    public ProductionBootstrap(Context context, SessionStore sessions, HttpApi api,
            SessionProviderAdapter provider,
            Executor storage, Executor io, Executor main,
            Map<Route.Name, RouteRegistry.Entry> entries, Runnable beforeRestore) {
        this(sessions, storage, main, () -> { beforeRestore.run(); sessions.restore(); }, () -> {
            ProductionSession scope = new ProductionSession(context.getApplicationContext(), sessions, api, io, main);
            try {
                ShellBootstrap shell = ShellBootstrap.install(context, scope.dependencies(provider, entries));
                provider.onLogoutFailure(shell::logoutFailed);
                if (shell.state().getValue() != ShellBootstrap.State.READY) {
                    shell.close();
                    throw new IllegalStateException("Shell integration unavailable");
                }
                return () -> { try { shell.close(); } finally { scope.close(); } };
            } catch (RuntimeException failure) { scope.close(); throw failure; }
        });
    }

    public ProductionBootstrap(SessionStore sessions, Executor storage, Executor main, Restore restore, Factory factory) {
        this.sessions = java.util.Objects.requireNonNull(sessions);
        this.storage = java.util.Objects.requireNonNull(storage);
        this.main = java.util.Objects.requireNonNull(main);
        this.restore = java.util.Objects.requireNonNull(restore);
        this.factory = java.util.Objects.requireNonNull(factory);
    }

    public LiveData<State> state() { return state; }

    public void start() {
        requireMain();
        if (closed || started) return;
        started = true;
        restoreSession();
    }

    private void restoreSession() {
        state.setValue(State.RESTORING);
        long expected = ++attempt;
        long generation = sessions.generation();
        try {
            storage.execute(() -> {
                boolean success;
                try {
                    synchronized (sessions) {
                        if (closed) return;
                        // Login/logout may win while restore is still queued.
                        if (sessions.generation() == generation) restore.run();
                    }
                    success = true;
                }
                catch (Exception failure) { success = false; }
                boolean result = success;
                main.execute(() -> {
                    if (closed || attempt != expected) return;
                    if (!result) { state.setValue(State.FAILED); return; }
                    restored = true;
                    observing = true;
                    sessions.observeState().observeForever(observer);
                });
            });
        } catch (RuntimeException rejected) { state.setValue(State.FAILED); }
    }

    private void reconcile() {
        requireMain();
        if (closed || !restored) return;
        long current = sessions.identityEpoch();
        if (binding != null && current == identity) return;
        if (state.getValue() == State.FAILED && current == identity) return;
        detach();
        identity = current;
        if (!sessions.snapshot().authenticated) { state.setValue(State.ANONYMOUS); return; }
        try { binding = factory.open(); state.setValue(State.READY); }
        catch (RuntimeException failure) { state.setValue(State.FAILED); }
    }

    /** Explicit retry; never log out or silently replay a command after an integration failure. */
    public void retry() {
        requireMain();
        if (closed || !started || state.getValue() != State.FAILED) return;
        if (!restored) restoreSession();
        else { identity = -1; reconcile(); }
    }

    private void detach() {
        Binding old = binding;
        binding = null;
        if (old != null) old.close();
    }

    @Override public void close() {
        requireMain();
        if (closed) return;
        closed = true; attempt++;
        if (observing) sessions.observeState().removeObserver(observer);
        try { detach(); } finally { state.setValue(State.CLOSED); }
    }

    private static void requireMain() {
        if (Looper.myLooper() != Looper.getMainLooper()) throw new IllegalStateException("Startup requires main thread");
    }
}
