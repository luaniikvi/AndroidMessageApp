package com.example.androidmessageapp.feature.chat;

import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import androidx.lifecycle.Lifecycle;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.androidmessageapp.core.contracts.Route;
import com.example.androidmessageapp.feature.device.data.DeviceSettings;
import com.example.androidmessageapp.feature.device.ui.DeviceSettingsActivity;
import com.example.androidmessageapp.feature.device.ui.DeviceSettingsFragment;
import com.example.androidmessageapp.feature.device.SettingsRoute;
import org.junit.Test;
import static org.junit.Assert.*;

/** Offline host acceptance; no notifications, permission dialogs or backend traffic. */
public class SettingsRouteAndroidTest {
    private final android.app.Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();

    private ChatHostTestApplication prepare(boolean authenticated) {
        ChatHostTestApplication app = (ChatHostTestApplication) instrumentation.getTargetContext().getApplicationContext();
        instrumentation.runOnMainSync(() -> {
            try { app.prepareIdentity(authenticated); } catch (Exception failure) { throw new AssertionError(failure); }
            app.preferencesChangedCount = 0; app.closeBubblesCount = 0; app.themeMode = 0;
        });
        return app;
    }

    @Test public void settingsPersistAcrossRecreationAndDelegateActions() {
        ChatHostTestApplication app = prepare(true);
        DeviceSettings original = new DeviceSettings(app);
        boolean sound = original.sound();
        int theme = original.theme();
        try (ActivityScenario<DeviceSettingsActivity> scenario = ActivityScenario.launch(
                SettingsRoute.intent(app, Route.of(Route.Name.Settings, null)))) {
            scenario.onActivity(activity -> {
                assertTrue(activity.getSupportFragmentManager().findFragmentById(
                        com.example.androidmessageapp.R.id.device_settings_content) instanceof DeviceSettingsFragment);
                ((android.widget.CompoundButton) activity.findViewById(com.example.androidmessageapp.R.id.sound)).setChecked(!sound);
                assertEquals(1, app.preferencesChangedCount);
                activity.findViewById(com.example.androidmessageapp.R.id.closeBubbles).performClick();
                assertEquals(1, app.closeBubblesCount);
                int button = theme == 1 ? com.example.androidmessageapp.R.id.dark : com.example.androidmessageapp.R.id.light;
                activity.findViewById(button).performClick();
                assertEquals(theme == 1 ? 2 : 1, app.themeMode);
            });
            scenario.recreate();
            scenario.onActivity(activity -> {
                assertEquals(!sound, ((android.widget.CompoundButton) activity.findViewById(
                        com.example.androidmessageapp.R.id.sound)).isChecked());
                assertEquals(theme == 1 ? 2 : 1, new DeviceSettings(activity).theme());
            });
        } finally {
            original.set("sound", sound); original.theme(theme);
        }
    }

    @Test public void logoutClosesHostAndUnauthenticatedLaunchIsRejected() throws Exception {
        ChatHostTestApplication app = prepare(true);
        try (ActivityScenario<DeviceSettingsActivity> scenario = ActivityScenario.launch(
                SettingsRoute.intent(app, Route.of(Route.Name.Settings, null)))) {
            java.util.concurrent.CountDownLatch destroyed = new java.util.concurrent.CountDownLatch(1);
            android.app.Application.ActivityLifecycleCallbacks callback = new android.app.Application.ActivityLifecycleCallbacks() {
                @Override public void onActivityDestroyed(android.app.Activity activity) {
                    if (activity instanceof DeviceSettingsActivity) destroyed.countDown();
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
                scenario.onActivity(activity -> app.logout());
                assertTrue(destroyed.await(10, java.util.concurrent.TimeUnit.SECONDS));
                assertEquals(Lifecycle.State.DESTROYED, scenario.getState());
            } finally { app.unregisterActivityLifecycleCallbacks(callback); }
        }
        try (ActivityScenario<DeviceSettingsActivity> rejected = ActivityScenario.launch(
                SettingsRoute.intent(app, Route.of(Route.Name.Settings, null)))) {
            assertEquals(Lifecycle.State.DESTROYED, rejected.getState());
        }
    }

    @Test public void entryRetainsApplicationAndRejectsForeignRoutes() {
        ChatHostTestApplication app = prepare(false);
        Intent[] launched = new Intent[1];
        Context application = new ContextWrapper(app) {
            @Override public Context getApplicationContext() { return this; }
            @Override public void startActivity(Intent intent) { launched[0] = intent; }
        };
        Context activity = new ContextWrapper(app) {
            @Override public Context getApplicationContext() { return application; }
            @Override public void startActivity(Intent intent) { fail("Activity retained"); }
        };
        SettingsRoute entry = new SettingsRoute(activity);
        entry.open(Route.of(Route.Name.Settings, null));
        assertEquals(DeviceSettingsActivity.class.getName(), launched[0].getComponent().getClassName());
        assertTrue((launched[0].getFlags() & Intent.FLAG_ACTIVITY_NEW_TASK) != 0);
        launched[0] = null;
        try { entry.open(Route.of(Route.Name.Auth, null)); fail(); }
        catch (IllegalArgumentException expected) { }
        assertNull(launched[0]);
    }
}
