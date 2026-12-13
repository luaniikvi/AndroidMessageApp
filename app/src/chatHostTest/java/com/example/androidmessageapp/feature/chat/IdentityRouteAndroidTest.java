package com.example.androidmessageapp.feature.chat;

import androidx.lifecycle.Lifecycle;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.androidmessageapp.core.contracts.Route;
import com.example.androidmessageapp.feature.identity.ui.IdentityFragment;
import com.example.androidmessageapp.feature.identity.IdentityRoute;
import com.example.androidmessageapp.feature.identity.IdentityRouteActivity;
import org.junit.Test;
import static org.junit.Assert.*;

/** Real route Activity with explicitly offline session/network fixtures. */
public class IdentityRouteAndroidTest {
    private final android.app.Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();

    private ChatHostTestApplication prepare(boolean authenticated) {
        ChatHostTestApplication app = (ChatHostTestApplication) instrumentation.getTargetContext().getApplicationContext();
        instrumentation.runOnMainSync(() -> {
            try { app.prepareIdentity(authenticated); } catch (Exception failure) { throw new AssertionError(failure); }
        });
        return app;
    }

    @Test public void authRecreationRetainsFormAndDelegatesCompletion() {
        ChatHostTestApplication app = prepare(false);
        try (ActivityScenario<IdentityRouteActivity> scenario = ActivityScenario.launch(
                IdentityRoute.intent(app, Route.of(Route.Name.Auth, null)))) {
            scenario.onActivity(activity -> {
                assertEquals("login", fragment(activity).requireArguments().getString("screen"));
                ((android.widget.EditText) activity.findViewById(com.example.androidmessageapp.R.id.input0))
                        .setText("synthetic@example.test");
            });
            scenario.recreate();
            scenario.onActivity(activity -> {
                assertEquals("synthetic@example.test", ((android.widget.EditText) activity.findViewById(
                        com.example.androidmessageapp.R.id.input0)).getText().toString());
                activity.authenticated();
                assertEquals(1, app.authenticatedCount);
                assertTrue(activity.isFinishing());
            });
        }
    }

    @Test public void profileAndPeopleUseBackendScreensAndShowConnectionFailure() {
        ChatHostTestApplication app = prepare(true);
        String peer = java.util.UUID.randomUUID().toString();
        for (Route route : new Route[] { Route.of(Route.Name.Profile, app.sessionStore().userId()),
                Route.of(Route.Name.Profile, peer),
                Route.of(Route.Name.People, null) }) {
            try (ActivityScenario<IdentityRouteActivity> scenario = ActivityScenario.launch(IdentityRoute.intent(app, route))) {
                instrumentation.waitForIdleSync();
                scenario.onActivity(activity -> {
                    assertEquals(route.name == Route.Name.People ? "users" : route.id.equals(peer) ? "profile" : "self",
                            fragment(activity).requireArguments().getString("screen"));
                    assertEquals(android.view.View.VISIBLE,
                            activity.findViewById(com.example.androidmessageapp.R.id.retry).getVisibility());
                });
            }
        }
        assertEquals(java.util.Arrays.asList("GET me", "GET users/" + peer, "GET users?q=&limit=30"), app.identityRequests);
    }

    @Test public void logoutFinishesProtectedHostAndUnauthenticatedLaunchIsRejected() throws Exception {
        ChatHostTestApplication app = prepare(true);
        try (ActivityScenario<IdentityRouteActivity> scenario = ActivityScenario.launch(
                IdentityRoute.intent(app, Route.of(Route.Name.People, null)))) {
            java.util.concurrent.CountDownLatch destroyed = new java.util.concurrent.CountDownLatch(1);
            android.app.Application.ActivityLifecycleCallbacks callback = new android.app.Application.ActivityLifecycleCallbacks() {
                @Override public void onActivityDestroyed(android.app.Activity activity) {
                    if (activity instanceof IdentityRouteActivity) destroyed.countDown();
                }
                @Override public void onActivityCreated(android.app.Activity a, android.os.Bundle b) { }
                @Override public void onActivityStarted(android.app.Activity a) { }
                @Override public void onActivityResumed(android.app.Activity a) { }
                @Override public void onActivityPaused(android.app.Activity a) { }
                @Override public void onActivityStopped(android.app.Activity a) { }
                @Override public void onActivitySaveInstanceState(android.app.Activity a, android.os.Bundle b) { }
            };
            app.registerActivityLifecycleCallbacks(callback);
            try {
                scenario.onActivity(IdentityRouteActivity::logout);
                assertTrue(destroyed.await(10, java.util.concurrent.TimeUnit.SECONDS));
                assertEquals(Lifecycle.State.DESTROYED, scenario.getState());
            } finally { app.unregisterActivityLifecycleCallbacks(callback); }
        }
        try (ActivityScenario<IdentityRouteActivity> rejected = ActivityScenario.launch(
                IdentityRoute.intent(app, Route.of(Route.Name.People, null)))) {
            assertEquals(Lifecycle.State.DESTROYED, rejected.getState());
        }
    }

    @Test public void entryUsesApplicationScopeAndRejectsForeignRoutes() {
        ChatHostTestApplication app = prepare(false);
        android.content.Intent[] launched = new android.content.Intent[1];
        android.content.Context application = new android.content.ContextWrapper(app) {
            @Override public android.content.Context getApplicationContext() { return this; }
            @Override public void startActivity(android.content.Intent intent) { launched[0] = intent; }
        };
        android.content.Context wrapper = new android.content.ContextWrapper(app) {
            @Override public android.content.Context getApplicationContext() { return application; }
            @Override public void startActivity(android.content.Intent intent) { fail("Activity context retained"); }
        };
        new IdentityRoute(wrapper).open(Route.of(Route.Name.Auth, null));
        assertEquals(IdentityRouteActivity.class.getName(), launched[0].getComponent().getClassName());
        assertTrue((launched[0].getFlags() & android.content.Intent.FLAG_ACTIVITY_NEW_TASK) != 0);
        // Wrong routes fail before starting an Activity.
        try { new IdentityRoute(wrapper).open(Route.of(Route.Name.Settings, null)); fail(); }
        catch (IllegalArgumentException expected) { }
        assertEquals(IdentityRouteActivity.class.getName(), IdentityRoute.intent(app,
                Route.of(Route.Name.Auth, null)).getComponent().getClassName());
    }

    private static IdentityFragment fragment(IdentityRouteActivity activity) {
        return (IdentityFragment) activity.getSupportFragmentManager().findFragmentById(
                com.example.androidmessageapp.R.id.identity_route_content);
    }
}
