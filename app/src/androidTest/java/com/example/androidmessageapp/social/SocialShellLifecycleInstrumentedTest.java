package com.example.androidmessageapp.social;

import android.content.Context;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.androidmessageapp.foundation.contracts.*;
import com.example.androidmessageapp.feature.groups.data.PeopleSource;
import com.example.androidmessageapp.shell.social.SocialFeature;
import com.example.androidmessageapp.shell.social.SocialGraph;
import com.example.androidmessageapp.shell.ShellBootstrap;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.Assert.*;

/** Uses real shell/graph lifecycle with injected inert ports; never starts capture or a network request. */
@RunWith(AndroidJUnit4.class)
public final class SocialShellLifecycleInstrumentedTest {
    private static final String ACTOR = "00000000-0000-4000-8000-000000000001";
    private static final String SESSION = "00000000-0000-4000-8000-000000000010";
    private static final String REQUEST = "00000000-0000-4000-8000-000000000020";

    @Before public void reset() { cleanup(); }
    @After public void cleanup() {
        main(() -> {
            if (ShellBootstrap.current() != null) ShellBootstrap.current().close();
            SocialFeature.uninstall();
        });
    }

    @Test public void explicitRetryRecoversOnceTheCompetingGraphCloses() {
        main(() -> {
            Ports ports = new Ports(route -> { });
            SocialFeature.install(context(), ports.graph(), (name, entry) -> { });
            ShellBootstrap shell = ShellBootstrap.install(context(), ports.dependencies());
            assertEquals(ShellBootstrap.State.INTEGRATION_UNAVAILABLE, shell.state().getValue());
            SocialFeature.uninstall();
            assertTrue(shell.retryIntegration());
            assertEquals(ShellBootstrap.State.READY, shell.state().getValue());
            assertNotNull(SocialFeature.current());
            assertFalse(SocialFeature.current().isClosed());
            assertFalse(shell.retryIntegration());
        });
    }

    @Test public void retryCannotReopenTheSessionAfterLogoutEvenBeforeProviderClearsIt() {
        main(() -> {
            Ports ports = new Ports(route -> { });
            ShellBootstrap shell = ShellBootstrap.install(context(), ports.dependencies());
            assertEquals(ShellBootstrap.State.READY, shell.state().getValue());
            shell.logout();
            assertTrue(ports.sessionState.getValue().authenticated);
            assertEquals(ShellBootstrap.State.NEEDS_SESSION, shell.state().getValue());
            assertFalse(shell.retryIntegration());
            assertNull(SocialFeature.current());
        });
    }

    @Test public void retryCannotReopenARevokedGraph() {
        main(() -> {
            Ports ports = new Ports(route -> { });
            ShellBootstrap shell = ShellBootstrap.install(context(), ports.dependencies());
            assertEquals(ShellBootstrap.State.READY, shell.state().getValue());
            SocialFeature.current().close();
            assertEquals(ShellBootstrap.State.NEEDS_SESSION, shell.state().getValue());
            assertFalse(shell.retryIntegration());
            assertNull(SocialFeature.current());
        });
    }

    @Test public void duplicatePickerCancelsOnlyTheNewCallerAndStaleEntryRetainsNothing() {
        main(() -> {
            AtomicInteger opens = new AtomicInteger();
            Ports ports = new Ports(route -> opens.incrementAndGet());
            SocialFeature feature = SocialFeature.install(context(), ports.graph(), (name, entry) -> { });
            List<String> first = new ArrayList<>(), duplicate = new ArrayList<>();
            feature.pickConversation(REQUEST, first::add);
            feature.pickConversation(REQUEST, duplicate::add);
            assertEquals(1, opens.get());
            assertTrue(first.isEmpty());
            assertEquals(1, duplicate.size()); assertNull(duplicate.get(0));
            SocialFeature.deliverPicker(REQUEST, ACTOR);
            assertEquals(Collections.singletonList(ACTOR), first);
            SocialFeature.uninstall();
            AtomicInteger late = new AtomicInteger();
            assertThrows(IllegalStateException.class, () -> feature.pickConversation(REQUEST, value -> late.incrementAndGet()));
            SocialFeature.deliverPicker(REQUEST, ACTOR);
            assertEquals(0, late.get());
        });
    }

    @Test public void navigationFailureCancelsAndReleasesThePickerRequest() {
        main(() -> {
            AtomicBoolean fails = new AtomicBoolean(true);
            Ports ports = new Ports(route -> { if (fails.get()) throw new IllegalStateException("Launch unavailable"); });
            SocialFeature feature = SocialFeature.install(context(), ports.graph(), (name, entry) -> { });
            List<String> failed = new ArrayList<>();
            assertThrows(IllegalStateException.class, () -> feature.pickConversation(REQUEST, failed::add));
            assertEquals(1, failed.size()); assertNull(failed.get(0));
            SocialFeature.deliverPicker(REQUEST, ACTOR);
            assertEquals(1, failed.size());
            fails.set(false);
            List<String> retried = new ArrayList<>();
            feature.pickConversation(REQUEST, retried::add);
            assertTrue(retried.isEmpty());
            SocialFeature.deliverPicker(REQUEST, ACTOR);
            assertEquals(Collections.singletonList(ACTOR), retried);
        });
    }

    private static final class Ports {
        final MutableLiveData<SessionProvider.SessionState> sessionState = new MutableLiveData<>(new SessionProvider.SessionState(ACTOR, SESSION, true));
        final SessionProvider session = new SessionProvider() {
            public LiveData<SessionState> observeSession() { return sessionState; }
            public String getAccessToken() { return null; }
            public Subscription refreshOnce(Callback<SessionState> callback) { return Subscription.NONE; }
            // Deliberately asynchronous: a logged-out shell must not depend on immediate provider emission.
            public void logout() { }
        };
        final RealtimeClient realtime = new RealtimeClient() {
            final MutableLiveData<ConnectionState> connection = new MutableLiveData<>(ConnectionState.DISCONNECTED);
            public LiveData<ConnectionState> connectionState() { return connection; }
            public Subscription addEventListener(Listener listener) { return Subscription.NONE; }
            public Subscription subscribe(String id, Callback<Void> callback) { return Subscription.NONE; }
            public Subscription unsubscribe(String id, Callback<Void> callback) { return Subscription.NONE; }
            public Subscription typing(String id, boolean value, Callback<Void> callback) { return Subscription.NONE; }
            public Subscription sendCallSignal(JSONObject signal, Callback<Void> callback) { return Subscription.NONE; }
        };
        final HttpTransport transport = (request, policy, callback) -> Subscription.NONE;
        final AttachmentGateway attachments = new AttachmentGateway() {
            public Subscription uploadGroupAvatar(android.net.Uri uri, String conversationId, Callback<String> callback) { return Subscription.NONE; }
            public Subscription loadAvatar(String id, android.widget.ImageView target) { return Subscription.NONE; }
        };
        final PeopleSource people = (query, cursor, callback) -> Subscription.NONE;
        final Navigator navigator;

        Ports(java.util.function.Consumer<Route> open) {
            navigator = new Navigator() {
                public void open(Route route) { open.accept(route); }
                public void pickConversation(String requestId, PickResult callback) { callback.complete(null); }
            };
        }

        SocialGraph graph() { return SocialGraph.integration(context(), session, transport, realtime, navigator, attachments, people); }
        ShellBootstrap.Dependencies dependencies() {
            return new ShellBootstrap.Dependencies(session, transport, realtime, attachments, people, Collections.emptyMap());
        }
    }

    private static Context context() { return InstrumentationRegistry.getInstrumentation().getTargetContext(); }
    private static void main(Runnable action) { InstrumentationRegistry.getInstrumentation().runOnMainSync(action); }
}
