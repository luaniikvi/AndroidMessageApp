package com.example.androidmessageapp.di;

import com.example.androidmessageapp.App;
import com.example.androidmessageapp.R;
import com.example.androidmessageapp.navigation.ShellActivity;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.androidmessageapp.BuildConfig;
import com.example.androidmessageapp.feature.device.DeviceHost;
import com.example.androidmessageapp.feature.identity.IdentityHost;
import com.example.androidmessageapp.feature.identity.AvatarHost;
import java.util.concurrent.TimeUnit;
import org.junit.Test;
import static org.junit.Assert.*;

/** Uses the manifest Application, with no replacement runner or HTTP fixture. */
public class ProductionApplicationAndroidTest {
    @Test public void mainApkOwnsStartupAndExposesConfigurationFailure() throws Exception {
        android.app.Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
        Object application = instrumentation.getTargetContext().getApplicationContext();
        assertTrue(application instanceof App);
        App app = (App) application;
        if (!BuildConfig.FCM_ENABLED && !BuildConfig.API_BASE_URL.isEmpty())
            assertEquals("disabled", app.pushState());
        assertSame(((IdentityHost) app).sessionStore(), ((DeviceHost) app).sessionStore());
        assertTrue(app instanceof AvatarHost);
        java.util.concurrent.CountDownLatch settled = new java.util.concurrent.CountDownLatch(1);
        ProductionBootstrap.State[] state = {null};
        androidx.lifecycle.Observer<ProductionBootstrap.State> observer = value -> {
            if (value != ProductionBootstrap.State.RESTORING) { state[0] = value; settled.countDown(); }
        };
        instrumentation.runOnMainSync(() -> app.startup().state().observeForever(observer));
        try { assertTrue("Startup did not settle", settled.await(10, TimeUnit.SECONDS)); }
        finally { instrumentation.runOnMainSync(() -> app.startup().state().removeObserver(observer)); }
        if (BuildConfig.API_BASE_URL.isEmpty()) {
            assertEquals(ProductionBootstrap.State.FAILED, state[0]);
            assertNull(ShellBootstrap.current());
            try (ActivityScenario<ShellActivity> scenario = ActivityScenario.launch(ShellActivity.class)) {
                scenario.onActivity(activity -> {
                    assertEquals(android.view.View.VISIBLE, activity.findViewById(
                            com.example.androidmessageapp.R.id.shell_welcome_retry).getVisibility());
                    assertEquals(android.view.View.GONE, activity.findViewById(
                            com.example.androidmessageapp.R.id.shell_welcome_auth).getVisibility());
                    assertEquals(0, ((android.view.ViewGroup) activity.findViewById(
                            com.example.androidmessageapp.R.id.shell_tab_content)).getChildCount());
                });
            }
        } else {
            // A clean test install must restore to anonymous, never fabricate a backend identity.
            assertEquals(ProductionBootstrap.State.ANONYMOUS, state[0]);
            assertNotNull(app.identityApi());
            assertSame(app.identityApi(), app.deviceApi());
            assertNotNull(app.chatSurfaces());
            assertNull(ShellBootstrap.current());
            try (ActivityScenario<ShellActivity> scenario = ActivityScenario.launch(ShellActivity.class)) {
                scenario.onActivity(activity -> {
                    assertTrue(activity.findViewById(R.id.input0).isShown());
                    assertTrue(activity.findViewById(R.id.input1).isShown());
                    assertTrue(activity.findViewById(R.id.primary).isEnabled());
                    assertFalse(activity.findViewById(R.id.shell_tab_welcome).isShown());
                });
                scenario.recreate();
                scenario.onActivity(activity -> {
                    assertTrue(activity.findViewById(R.id.input0).isShown());
                    assertTrue(activity.findViewById(R.id.input1).isShown());
                    assertTrue(activity.findViewById(R.id.primary).isEnabled());
                    assertFalse(activity.findViewById(R.id.shell_tab_welcome).isShown());
                });
            }
        }
    }
}
