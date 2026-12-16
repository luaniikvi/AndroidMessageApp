package com.example.androidmessageapp.di;

import com.example.androidmessageapp.navigation.ShellActivity;
import android.view.View;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.androidmessageapp.R;
import com.example.androidmessageapp.core.network.HostTestSession;
import com.example.androidmessageapp.core.network.SessionStore;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class StartupLauncherAndroidTest {
    @Test public void launcherWaitsRetriesAndSurvivesRecreationWithoutAShell() throws Exception {
        android.app.Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
        StartupTestApplication app = (StartupTestApplication) instrumentation.getTargetContext().getApplicationContext();
        List<Runnable> storage = new ArrayList<>();
        int[] attempts = {0};
        instrumentation.runOnMainSync(() -> {
            try {
                SessionStore sessions = HostTestSession.create(java.util.UUID.randomUUID().toString());
                sessions.clear(); app.authOpens = 0;
                app.bootstrap = new ProductionBootstrap(sessions, storage::add, Runnable::run, () -> {
                    if (++attempts[0] == 1) throw new java.io.IOException("fixture restore failure");
                }, () -> { throw new AssertionError("anonymous binding"); });
                app.bootstrap.start();
            } catch (Exception failure) { throw new AssertionError(failure); }
        });
        try (ActivityScenario<ShellActivity> scenario = ActivityScenario.launch(ShellActivity.class)) {
            scenario.onActivity(activity -> {
                assertNull(ShellBootstrap.current());
                // No session: no tab surface is attached and the welcome page offers the way in.
                assertEquals(View.GONE, activity.findViewById(R.id.shell_welcome_auth).getVisibility());
                assertEquals(0, ((android.view.ViewGroup) activity.findViewById(R.id.shell_tab_content))
                        .getChildCount());
                storage.remove(0).run();
                assertEquals(View.VISIBLE, activity.findViewById(R.id.shell_welcome_retry).getVisibility());
                assertEquals(activity.getString(R.string.social_shell_startup_failed),
                        ((android.widget.TextView) activity.findViewById(R.id.shell_welcome_status)).getText().toString());
            });
            scenario.recreate();
            scenario.onActivity(activity -> {
                activity.findViewById(R.id.shell_welcome_retry).performClick();
                assertEquals(1, storage.size());
                assertEquals(View.GONE, activity.findViewById(R.id.shell_welcome_retry).getVisibility());
                storage.remove(0).run();
                assertEquals(View.VISIBLE, activity.findViewById(R.id.shell_welcome_auth).getVisibility());
                activity.findViewById(R.id.shell_welcome_auth).performClick();
                assertEquals(1, app.authOpens);
                assertNull(ShellBootstrap.current());
            });
            scenario.recreate();
            scenario.onActivity(activity -> {
                activity.findViewById(R.id.shell_welcome_auth).performClick();
                assertEquals(2, app.authOpens);
                assertEquals(2, attempts[0]);
            });
        } finally { instrumentation.runOnMainSync(() -> app.bootstrap.close()); }
    }
}
