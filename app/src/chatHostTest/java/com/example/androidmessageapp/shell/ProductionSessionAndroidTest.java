package com.example.androidmessageapp.shell;

import androidx.test.platform.app.InstrumentationRegistry;
import com.example.androidmessageapp.foundation.contracts.*;
import com.example.member3.network.*;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.UUID;
import org.junit.Test;
import static org.junit.Assert.*;

/** Real composition and store, queued worker prevents any network/provider traffic. */
public class ProductionSessionAndroidTest {
    private final android.app.Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
    private SessionStore store() {
        try { return HostTestSession.create(UUID.randomUUID().toString()); }
        catch (Exception failure) { throw new AssertionError(failure); }
    }
    private ShellBootstrap.Dependencies dependencies(ProductionSession scope, SessionStore store, HttpApi api) {
        return scope.dependencies(new SessionProviderAdapter(store, api), new EnumMap<>(Route.Name.class));
    }

    @Test public void bindsOneChatGraphAndRejectsDuplicateOwner() {
        instrumentation.runOnMainSync(() -> {
            SessionStore store = store(); List<Runnable> work = new ArrayList<>();
            try (HttpApi api = new HttpApi("https://fixture.invalid/api/v1/", store)) {
                try (ProductionSession scope = new ProductionSession(instrumentation.getTargetContext(),
                        store, api, work::add, Runnable::run)) {
                    assertTrue(scope.isActive());
                    assertSame(scope.chat.client, dependencies(scope, store, api).realtime);
                    assertSame(scope.avatars, dependencies(scope, store, api).attachments);
                    assertEquals(1, work.size());
                    try {
                        new ProductionSession(instrumentation.getTargetContext(), store, api, work::add, Runnable::run);
                        fail("duplicate owner accepted");
                    } catch (IllegalStateException expected) { }
                    assertTrue(scope.isActive()); assertEquals(1, work.size());
                } finally { store.clear(); }
            }
        });
    }

    @Test public void logoutCancelsPeopleAndSocketWorkBeforeQueuedStart() {
        instrumentation.runOnMainSync(() -> {
            SessionStore store = store(); List<Runnable> work = new ArrayList<>();
            try (HttpApi api = new HttpApi("https://fixture.invalid/api/v1/", store);
                 ProductionSession scope = new ProductionSession(instrumentation.getTargetContext(),
                         store, api, work::add, Runnable::run)) {
                dependencies(scope, store, api).people.search("fixture", null, new Callback<>() {
                    public void onSuccess(com.example.androidmessageapp.feature.n4.model.Page<
                            com.example.androidmessageapp.feature.n4.model.UserPublic> value) { fail("late result"); }
                    public void onError(ApiError error) { fail("late error"); }
                });
                store.clear(); assertFalse(scope.isActive()); assertFalse(scope.chat.isActive());
                for (Runnable action : new ArrayList<>(work)) action.run();
                assertFalse(scope.chat.realtime.isOnline());
                try { dependencies(scope, store, api); fail("closed binding accepted"); }
                catch (IllegalStateException expected) { }
            }
        });
    }

    @Test public void explicitRetryReplacesScopeWithoutLoggingOut() {
        instrumentation.runOnMainSync(() -> {
            SessionStore store = store(); List<Runnable> work = new ArrayList<>();
            try (HttpApi api = new HttpApi("https://fixture.invalid/api/v1/", store)) {
                ProductionSession old = new ProductionSession(instrumentation.getTargetContext(), store, api,
                        work::add, Runnable::run);
                old.close(); old.close(); assertTrue(store.snapshot().authenticated);
                try (ProductionSession current = new ProductionSession(instrumentation.getTargetContext(),
                        store, api, work::add, Runnable::run)) {
                    assertNotSame(old.chat, current.chat); assertTrue(current.isActive());
                    old.close(); assertTrue(current.isActive());
                } finally { store.clear(); }
            }
        });
    }

    @Test public void anonymousSessionCannotAllocateFeatureGraph() {
        instrumentation.runOnMainSync(() -> {
            SessionStore store = store(); store.clear(); List<Runnable> work = new ArrayList<>();
            try (HttpApi api = new HttpApi("https://fixture.invalid/api/v1/", store)) {
                try {
                    new ProductionSession(instrumentation.getTargetContext(), store, api, work::add, Runnable::run);
                    fail("anonymous graph accepted");
                } catch (IllegalStateException expected) { }
                assertTrue(work.isEmpty());
            }
        });
    }

    private org.json.JSONObject credential(String user, String sid) throws Exception {
        String claims = new org.json.JSONObject().put("sub", user).put("sid", sid).toString();
        return new org.json.JSONObject().put("user", new org.json.JSONObject().put("id", user))
                .put("accessToken", "test." + java.util.Base64.getUrlEncoder().withoutPadding()
                        .encodeToString(claims.getBytes(java.nio.charset.StandardCharsets.UTF_8)) + ".test")
                .put("refreshToken", "test-only").put("accessExpiresAt", "2099-01-01T00:00:00Z")
                .put("refreshExpiresAt", "2099-01-01T00:00:00Z");
    }

    @Test public void refreshRetainsBindingButAccountReplacementDisposesIt() {
        instrumentation.runOnMainSync(() -> {
            SessionStore store = store(); List<Runnable> work = new ArrayList<>();
            try (HttpApi api = new HttpApi("https://fixture.invalid/api/v1/", store);
                 ProductionSession old = new ProductionSession(instrumentation.getTargetContext(),
                         store, api, work::add, Runnable::run)) {
                assertTrue(store.replaceRefresh(store.generation(), store.identityEpoch(),
                        credential(store.userId(), store.sessionId())));
                assertTrue(old.isActive()); assertEquals(1, work.size());
                store.save(credential(UUID.randomUUID().toString(), UUID.randomUUID().toString()));
                assertFalse(old.isActive()); assertFalse(old.chat.isActive());
                try (ProductionSession current = new ProductionSession(instrumentation.getTargetContext(),
                        store, api, work::add, Runnable::run)) {
                    assertNotSame(old.chat, current.chat); assertNotSame(old.avatars, current.avatars);
                    assertEquals(store.userId(), current.chat.scope.userId);
                    old.close(); assertTrue(current.isActive());
                }
            } catch (Exception failure) { throw new AssertionError(failure); }
            finally { store.clear(); }
        });
    }
}
