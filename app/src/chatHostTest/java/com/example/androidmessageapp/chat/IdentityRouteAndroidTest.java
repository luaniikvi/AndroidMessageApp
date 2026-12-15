package com.example.androidmessageapp.chat;

import android.content.res.Configuration;
import android.text.method.PasswordTransformationMethod;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;
import androidx.lifecycle.Lifecycle;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.androidmessageapp.foundation.contracts.Route;
import com.example.member3.identity.IdentityFragment;
import com.example.member3.identity.IdentityRoute;
import com.example.member3.identity.IdentityRouteActivity;
import com.example.member3.identity.R;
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

    @Test public void loginResourcesFitBothOrientationsAndThemes() {
        ChatHostTestApplication app = prepare(false);
        try (ActivityScenario<IdentityRouteActivity> scenario = ActivityScenario.launch(
                IdentityRoute.intent(app, Route.of(Route.Name.Auth, null)))) {
            scenario.onActivity(activity -> {
                for (int mode : new int[]{Configuration.UI_MODE_NIGHT_NO, Configuration.UI_MODE_NIGHT_YES}) {
                    for (float scale : new float[]{1f, 1.5f}) {
                        checkLoginLayout(activity, mode, scale, 390, 844);
                        checkLoginLayout(activity, mode, scale, 844, 390);
                    }
                }
            });
        }
    }

    private static void checkLoginLayout(IdentityRouteActivity activity, int mode, float scale, int w, int h) {
        Configuration config = new Configuration(activity.getResources().getConfiguration());
        config.orientation = w > h ? Configuration.ORIENTATION_LANDSCAPE : Configuration.ORIENTATION_PORTRAIT;
        config.uiMode = (config.uiMode & ~Configuration.UI_MODE_NIGHT_MASK) | mode;
        config.fontScale = scale;
        config.screenWidthDp = w;
        config.screenHeightDp = h;
        android.content.Context themed = new androidx.appcompat.view.ContextThemeWrapper(
                activity.createConfigurationContext(config), com.google.android.material.R.style.Theme_Material3_DayNight_NoActionBar);
        float density = themed.getResources().getDisplayMetrics().density;
        View root = LayoutInflater.from(themed).inflate(R.layout.id_login_screen, null);
        root.measure(View.MeasureSpec.makeMeasureSpec(Math.round(w * density), View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(Math.round(h * density), View.MeasureSpec.EXACTLY));
        root.layout(0, 0, root.getMeasuredWidth(), root.getMeasuredHeight());
        assertEquals(w < h, root instanceof android.widget.ScrollView);
        android.widget.ImageView mark = root.findViewById(R.id.brandMark);
        assertNotNull(mark.getDrawable());
        assertEquals(Math.round(72 * density), mark.getWidth());
        assertEquals(mark.getWidth(), mark.getHeight());
        for (int id : new int[]{R.id.input0, R.id.input1, R.id.primary, R.id.forgot, R.id.register}) {
            TextView control = root.findViewById(id);
            assertTrue(control.getWidth() >= Math.round(48 * density));
            assertTrue(control.getHeight() >= Math.round(48 * density));
            assertTrue(control.getLayout().getHeight() <= control.getHeight());
        }
    }

    @Test public void authRecreationRetainsFormAndDelegatesCompletion() {
        ChatHostTestApplication app = prepare(false);
        try (ActivityScenario<IdentityRouteActivity> scenario = ActivityScenario.launch(
                IdentityRoute.intent(app, Route.of(Route.Name.Auth, null)))) {
            scenario.onActivity(activity -> {
                assertEquals("login", fragment(activity).requireArguments().getString("screen"));
                activity.<EditText>findViewById(R.id.input0).setText("synthetic@example.test");
                EditText password = activity.findViewById(R.id.input1);
                password.setText("synthetic-only");
                assertTrue(password.getTransformationMethod() instanceof PasswordTransformationMethod);
                activity.findViewById(R.id.field1)
                        .findViewById(com.google.android.material.R.id.text_input_end_icon).performClick();
                assertFalse(password.getTransformationMethod() instanceof PasswordTransformationMethod);
            });
            scenario.recreate();
            scenario.onActivity(activity -> {
                assertEquals("synthetic@example.test", activity.<EditText>findViewById(R.id.input0).getText().toString());
                EditText password = activity.findViewById(R.id.input1);
                assertEquals("", password.getText().toString());
                assertTrue(password.getTransformationMethod() instanceof PasswordTransformationMethod);
                activity.authenticated();
                assertEquals(1, app.authenticatedCount);
                assertTrue(activity.isFinishing());
            });
        }
    }

    @Test public void loginValidatesLocallyAndOpensExistingRoutes() {
        ChatHostTestApplication app = prepare(false);
        try (ActivityScenario<IdentityRouteActivity> scenario = ActivityScenario.launch(
                IdentityRoute.intent(app, Route.of(Route.Name.Auth, null)))) {
            scenario.onActivity(activity -> {
                activity.findViewById(R.id.primary).performClick();
                TextView status = activity.findViewById(R.id.status);
                assertEquals(View.VISIBLE, status.getVisibility());
                assertEquals(activity.getString(R.string.id_invalid), status.getText().toString());
                assertEquals(activity.getString(R.string.id_invalid_email),
                        activity.<com.google.android.material.textfield.TextInputLayout>findViewById(R.id.field0).getError());
                activity.<EditText>findViewById(R.id.input0).setText("minh@example.test");
                activity.findViewById(R.id.primary).performClick();
                assertNull(activity.<com.google.android.material.textfield.TextInputLayout>findViewById(R.id.field0).getError());
                assertEquals(activity.getString(R.string.id_invalid_password),
                        activity.<com.google.android.material.textfield.TextInputLayout>findViewById(R.id.field1).getError());
                assertTrue(app.identityRequests.isEmpty());
                activity.findViewById(R.id.forgot).performClick();
            });
            instrumentation.waitForIdleSync();
            scenario.onActivity(activity -> {
                assertEquals("reset", fragment(activity).requireArguments().getString("screen"));
                assertTrue(activity.getSupportFragmentManager().popBackStackImmediate());
                activity.findViewById(R.id.register).performClick();
            });
            instrumentation.waitForIdleSync();
            scenario.onActivity(activity ->
                    assertEquals("register", fragment(activity).requireArguments().getString("screen")));
        }
    }

    @Test public void resetDoesNotKeepSecretsAndOfflineRetryPreservesEmail() {
        ChatHostTestApplication app = prepare(false);
        try (ActivityScenario<IdentityRouteActivity> scenario = ActivityScenario.launch(
                IdentityRoute.intent(app, Route.of(Route.Name.Auth, null)))) {
            scenario.onActivity(a -> a.findViewById(R.id.forgot).performClick());
            instrumentation.waitForIdleSync();
            scenario.onActivity(a -> {
                a.<EditText>findViewById(R.id.input0).setText("minh@example.test");
                a.findViewById(R.id.primary).performClick();
                assertFalse(a.findViewById(R.id.primary).isEnabled());
            });
            instrumentation.waitForIdleSync();
            scenario.onActivity(a -> {
                assertEquals("minh@example.test", a.<EditText>findViewById(R.id.input0).getText().toString());
                assertEquals(View.VISIBLE, a.findViewById(R.id.retry).getVisibility());
                assertTrue(a.findViewById(R.id.primary).isEnabled());
                ((android.view.ViewGroup)a.findViewById(R.id.actions)).getChildAt(0).performClick();
            });
            instrumentation.waitForIdleSync();
            scenario.onActivity(a -> {
                assertEquals("confirm-reset", fragment(a).requireArguments().getString("screen"));
                a.<EditText>findViewById(R.id.input0).setText("local-test-code");
                a.<EditText>findViewById(R.id.input1).setText("local-test-only");
            });
            scenario.recreate();
            scenario.onActivity(a -> {
                assertEquals("", a.<EditText>findViewById(R.id.input0).getText().toString());
                assertEquals("", a.<EditText>findViewById(R.id.input1).getText().toString());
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
                            activity.findViewById(com.example.member3.identity.R.id.retry).getVisibility());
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
                com.example.member3.identity.R.id.identity_route_content);
    }
}
