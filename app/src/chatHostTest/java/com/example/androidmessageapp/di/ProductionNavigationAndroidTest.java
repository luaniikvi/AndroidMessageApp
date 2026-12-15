package com.example.androidmessageapp.di;

import com.example.androidmessageapp.navigation.ProductionChatNavigation;
import com.example.androidmessageapp.navigation.ShellActivity;
import android.app.Instrumentation;
import android.content.Intent;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.androidmessageapp.feature.chat.data.AttachmentModels;
import com.example.androidmessageapp.feature.chat.model.ChatMessage;
import com.example.androidmessageapp.core.contracts.Route;
import com.example.androidmessageapp.core.network.*;
import java.io.File;
import java.time.Instant;
import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

/** Actual shell/session/navigation; queued I/O and synthetic credentials, no backend traffic. */
public class ProductionNavigationAndroidTest {
    private final Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();

    private final class Fixture implements AutoCloseable {
        SessionStore store;
        HttpApi api;
        ProductionSession scope;
        ShellBootstrap shell;
        Fixture() {
            instrumentation.runOnMainSync(() -> {
                try { store = HostTestSession.create(UUID.randomUUID().toString()); }
                catch (Exception error) { throw new AssertionError(error); }
                api = new HttpApi("https://fixture.invalid/api/v1/", store);
                List<Runnable> queued = new ArrayList<>();
                scope = new ProductionSession(instrumentation.getTargetContext(), store, api, queued::add, Runnable::run);
                shell = ShellBootstrap.install(instrumentation.getTargetContext(), scope.dependencies(
                        new SessionProviderAdapter(store, api), new EnumMap<>(Route.Name.class)));
                assertEquals(ShellBootstrap.State.READY, shell.state().getValue());
            });
        }
        public void close() {
            instrumentation.runOnMainSync(() -> { shell.close(); scope.close(); store.clear(); api.close(); });
        }
    }

    @Test public void immediateCancellationDoesNotRegisterPickerAfterReturn() {
        try (Fixture fixture = new Fixture();
             ActivityScenario<ShellActivity> scenario = ActivityScenario.launch(ShellActivity.class)) {
            String request = UUID.randomUUID().toString();
            int[] registrations = {0};
            instrumentation.runOnMainSync(() -> fixture.shell.navigator().picker((id, callback) -> registrations[0]++));
            scenario.onActivity(activity -> {
                ProductionChatNavigation navigation = new ProductionChatNavigation(activity, fixture.store);
                navigation.pickConversation(request, id -> fail("cancelled callback")).close();
            });
            instrumentation.waitForIdleSync();
            instrumentation.runOnMainSync(() -> {
                assertEquals(0, registrations[0]);
            });
        }
    }

    @Test public void switchingRoomFencesPendingPickerBeforeActivityDestruction() {
        try (Fixture fixture = new Fixture();
             ActivityScenario<ShellActivity> scenario = ActivityScenario.launch(ShellActivity.class)) {
            List<com.example.androidmessageapp.core.contracts.Navigator.PickResult> callbacks = new ArrayList<>();
            instrumentation.runOnMainSync(() -> fixture.shell.navigator().picker((id, cb) -> callbacks.add(cb)));
            ProductionChatNavigation[] nav = new ProductionChatNavigation[1];
            scenario.onActivity(a -> {
                nav[0] = new ProductionChatNavigation(a, fixture.store);
                nav[0].pickConversation(UUID.randomUUID().toString(), id -> fail("callback from closed surface"));
            });
            instrumentation.waitForIdleSync();
            assertEquals(1, callbacks.size());
            scenario.onActivity(a -> {
                nav[0].onSurfaceClosed();
                nav[0].onSurfaceClosed();
                callbacks.get(0).complete(UUID.randomUUID().toString());
                assertFalse(a.isFinishing());
            });
        }
    }

    @Test public void registeredPickerRemovedOnDestroyAndLogout() {
        for (boolean logout : new boolean[] {false, true}) {
            try (Fixture fixture = new Fixture();
                 ActivityScenario<ShellActivity> scenario = ActivityScenario.launch(ShellActivity.class)) {
                String request = UUID.randomUUID().toString();
                List<com.example.androidmessageapp.core.contracts.Navigator.PickResult> callbacks = new ArrayList<>();
                instrumentation.runOnMainSync(() -> fixture.shell.navigator().picker((id, cb) -> callbacks.add(cb)));
                scenario.onActivity(activity -> new ProductionChatNavigation(activity, fixture.store)
                        .pickConversation(request, id -> fail("stale callback")));
                instrumentation.waitForIdleSync();
                assertEquals(1, callbacks.size());
                if (logout) instrumentation.runOnMainSync(fixture.store::clear);
                else scenario.close();
                instrumentation.runOnMainSync(() -> callbacks.get(0).complete(UUID.randomUUID().toString()));
            }
        }
    }

    @Test public void cancellationAfterRegistrationPreventsQueuedSelectorLaunch() {
        int[] launches = {0};
        Instrumentation.ActivityMonitor monitor = new Instrumentation.ActivityMonitor() {
            @Override public Instrumentation.ActivityResult onStartActivity(Intent intent) {
                if (intent.getComponent() == null || !intent.getComponent().getClassName().endsWith(".SocialActivity"))
                    return null;
                launches[0]++;
                return new Instrumentation.ActivityResult(0, null);
            }
        };
        instrumentation.addMonitor(monitor);
        try (Fixture fixture = new Fixture();
             ActivityScenario<ShellActivity> scenario = ActivityScenario.launch(ShellActivity.class)) {
            scenario.onActivity(activity -> {
                ProductionChatNavigation navigation = new ProductionChatNavigation(activity, fixture.store);
                com.example.androidmessageapp.feature.chat.data.Subscription subscription = navigation.pickConversation(
                        UUID.randomUUID().toString(), id -> fail("cancelled callback"));
                // Registration runs first, then cancel, then the route posted by registration.
                new android.os.Handler(android.os.Looper.getMainLooper()).post(subscription::close);
            });
            instrumentation.waitForIdleSync();
            assertEquals(0, launches[0]);
        } finally { instrumentation.removeMonitor(monitor); }
    }

    @Test public void attachmentUsesPrivateReadOnlyGrantAndRejectsOtherFiles() throws Exception {
        List<Intent> opened = new ArrayList<>();
        Instrumentation.ActivityMonitor monitor = new Instrumentation.ActivityMonitor() {
            @Override public Instrumentation.ActivityResult onStartActivity(Intent intent) {
                if (!Intent.ACTION_VIEW.equals(intent.getAction())) return null;
                opened.add(new Intent(intent));
                return new Instrumentation.ActivityResult(0, null);
            }
        };
        instrumentation.addMonitor(monitor);
        File cache = instrumentation.getTargetContext().getCacheDir();
        File completed = File.createTempFile(".attachment-", ".txt", cache);
        File unrelated = File.createTempFile("unrelated-", ".txt", cache);
        try (Fixture fixture = new Fixture();
             ActivityScenario<ShellActivity> scenario = ActivityScenario.launch(ShellActivity.class)) {
            AttachmentModels.Metadata metadata = new AttachmentModels.Metadata(UUID.randomUUID().toString(),
                    ChatMessage.Purpose.CHAT, "fixture.txt", "text/plain", 0, Instant.now());
            scenario.onActivity(activity -> {
                ProductionChatNavigation navigation = new ProductionChatNavigation(activity, fixture.store);
                assertThrows(IllegalArgumentException.class, () -> navigation.openAttachment(unrelated, metadata));
                navigation.openAttachment(completed, metadata);
                assertEquals(1, opened.size());
                Intent intent = opened.get(0);
                assertEquals("content", intent.getData().getScheme());
                assertEquals(activity.getPackageName() + ".attachments", intent.getData().getAuthority());
                assertEquals("text/plain", intent.getType());
                assertEquals(Intent.FLAG_GRANT_READ_URI_PERMISSION, intent.getFlags());
                fixture.store.clear();
                navigation.openAttachment(completed, metadata);
                assertEquals(1, opened.size());
            });
        } finally {
            instrumentation.removeMonitor(monitor);
            assertTrue(completed.delete()); assertTrue(unrelated.delete());
        }
    }
}
