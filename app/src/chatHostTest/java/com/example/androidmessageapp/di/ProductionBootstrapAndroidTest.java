package com.example.androidmessageapp.di;

import androidx.test.platform.app.InstrumentationRegistry;
import com.example.androidmessageapp.core.network.*;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.Test;
import static org.junit.Assert.*;

/** Startup ordering only; synthetic credentials and no HTTP/provider traffic. */
public class ProductionBootstrapAndroidTest {
    private final android.app.Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
    private SessionStore store() {
        try { return HostTestSession.create(UUID.randomUUID().toString()); }
        catch (Exception failure) { throw new AssertionError(failure); }
    }

    @Test public void waitsForRestoreThenDetachesOnLogout() {
        instrumentation.runOnMainSync(() -> {
            SessionStore store = store();
            List<Runnable> work = new ArrayList<>(); List<String> events = new ArrayList<>();
            try (ProductionBootstrap startup = new ProductionBootstrap(store, work::add, Runnable::run,
                    () -> events.add("restore"), () -> {
                        events.add("open"); return () -> events.add("close");
                    })) {
                startup.start(); startup.start(); assertEquals(1, work.size());
                assertEquals(ProductionBootstrap.State.RESTORING, startup.state().getValue());
                assertTrue(events.isEmpty()); work.remove(0).run();
                assertEquals(java.util.Arrays.asList("restore", "open"), events);
                assertEquals(ProductionBootstrap.State.READY, startup.state().getValue());
                // A redundant session emission cannot install another graph.
                startup.retry(); assertEquals(2, events.size());
                store.clear();
                assertEquals(java.util.Arrays.asList("restore", "open", "close"), events);
                assertEquals(ProductionBootstrap.State.ANONYMOUS, startup.state().getValue());
                startup.close(); store.clear(); assertEquals(3, events.size());
            }
        });
    }

    @Test public void restoreFailureIsVisibleAndRequiresExplicitRetry() {
        instrumentation.runOnMainSync(() -> {
            SessionStore store = store(); List<Runnable> work = new ArrayList<>(); int[] calls = {0};
            try (ProductionBootstrap startup = new ProductionBootstrap(store, work::add, Runnable::run,
                    () -> { if (++calls[0] == 1) throw new java.io.IOException("fixture"); }, () -> () -> { })) {
                startup.start(); work.remove(0).run();
                assertEquals(ProductionBootstrap.State.FAILED, startup.state().getValue());
                assertTrue(work.isEmpty()); startup.retry(); work.remove(0).run();
                assertEquals(ProductionBootstrap.State.READY, startup.state().getValue());
                assertEquals(2, calls[0]);
            } finally { store.clear(); }
        });
    }

    @Test public void integrationFailureRetriesWithoutRestoringOrLoggingOut() {
        instrumentation.runOnMainSync(() -> {
            SessionStore store = store(); int[] restores = {0}, opens = {0};
            try (ProductionBootstrap startup = new ProductionBootstrap(store, Runnable::run, Runnable::run,
                    () -> restores[0]++, () -> {
                        if (++opens[0] == 1) throw new IllegalStateException("fixture");
                        return () -> { };
                    })) {
                startup.start(); assertEquals(ProductionBootstrap.State.FAILED, startup.state().getValue());
                startup.retry(); assertEquals(ProductionBootstrap.State.READY, startup.state().getValue());
                assertTrue(store.snapshot().authenticated); assertEquals(1, restores[0]); assertEquals(2, opens[0]);
            } finally { store.clear(); }
        });
    }

    @Test public void closeBeforeWorkerOrBeforeMainCompletionCannotBind() {
        instrumentation.runOnMainSync(() -> {
            for (boolean runWorker : new boolean[] {false, true}) {
                SessionStore store = store(); List<Runnable> work = new ArrayList<>(), main = new ArrayList<>();
                int[] restores = {0};
                ProductionBootstrap startup = new ProductionBootstrap(store, work::add, main::add,
                        () -> restores[0]++, () -> { throw new AssertionError("late binding"); });
                startup.start(); if (runWorker) work.remove(0).run(); startup.close();
                for (Runnable action : work) action.run();
                for (Runnable action : main) action.run();
                assertEquals(runWorker ? 1 : 0, restores[0]);
                assertEquals(ProductionBootstrap.State.CLOSED, startup.state().getValue()); store.clear();
            }
        });
    }

    @Test public void logoutWhileRestoreQueuedCannotResurrectCredentials() {
        instrumentation.runOnMainSync(() -> {
            SessionStore store = store(); List<Runnable> work = new ArrayList<>();
            try (ProductionBootstrap startup = new ProductionBootstrap(store, work::add, Runnable::run,
                    () -> { throw new AssertionError("stale restore"); },
                    () -> { throw new AssertionError("anonymous binding"); })) {
                startup.start(); store.clear(); work.remove(0).run();
                assertEquals(ProductionBootstrap.State.ANONYMOUS, startup.state().getValue());
                assertFalse(store.snapshot().authenticated);
            }
        });
    }
}
