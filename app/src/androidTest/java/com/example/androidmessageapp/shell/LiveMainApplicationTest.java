package com.example.androidmessageapp.shell;

import android.app.Activity;
import android.app.Instrumentation;
import android.view.View;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry;
import androidx.test.runner.lifecycle.Stage;
import com.example.member3.identity.IdentityRouteActivity;
import com.example.member3.device.DeviceChatActivity;
import com.example.member3.device.DeviceSettingsActivity;
import java.io.ByteArrayInputStream;
import java.security.KeyStore;
import java.security.cert.CertificateFactory;
import java.util.Base64;
import java.util.concurrent.atomic.AtomicReference;
import javax.net.ssl.*;
import org.junit.Test;
import static org.junit.Assert.*;

/** Manifest Application and real HTTP; no replacement Application, API or session store. */
@LiveMainOnly
public class LiveMainApplicationTest {
    private final Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
    private Activity foreground() {
        AtomicReference<Activity> result = new AtomicReference<>();
        instrumentation.runOnMainSync(() -> {
            for (Activity activity : ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED))
                result.set(activity);
        });
        return result.get();
    }
    private Activity screen(Class<?> type) throws Exception {
        long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(30);
        do {
            Activity activity = foreground();
            if (type.isInstance(activity)) return activity;
            Thread.sleep(100);
        } while (System.nanoTime() < deadline);
        throw new AssertionError("Missing screen: " + type.getSimpleName());
    }
    private View view(Activity activity, int id) throws Exception {
        AtomicReference<View> result = new AtomicReference<>();
        long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(30);
        do {
            instrumentation.runOnMainSync(() -> {
                View candidate = activity.findViewById(id);
                if (candidate != null && candidate.isShown() && candidate.isEnabled()) result.set(candidate);
            });
            if (result.get() != null) return result.get();
            Thread.sleep(100);
        } while (System.nanoTime() < deadline);
        throw new AssertionError("View unavailable: " + activity.getResources().getResourceName(id));
    }
    private void click(Activity activity, int id) throws Exception {
        View target = view(activity, id);
        instrumentation.runOnMainSync(() -> assertTrue(target.performClick()));
    }
    private void text(Activity activity, int id, String value) throws Exception {
        TextView target = (TextView) view(activity, id);
        instrumentation.runOnMainSync(() -> target.setText(value));
    }
    private void back(Activity activity) {
        instrumentation.runOnMainSync(() -> ((AppCompatActivity) activity).getOnBackPressedDispatcher().onBackPressed());
    }
    private void login() throws Exception {
        click(screen(ShellActivity.class), com.example.androidmessageapp.foundation.ui.R.id.n4_shell_auth);
        Activity auth = screen(IdentityRouteActivity.class);
        text(auth, com.example.member3.identity.R.id.input0, "launcher@example.invalid");
        text(auth, com.example.member3.identity.R.id.input1, "Integration-test-only");
        click(auth, com.example.member3.identity.R.id.primary);
        click(screen(ShellActivity.class), com.example.androidmessageapp.foundation.ui.R.id.n4_shell_conversations);
    }
    @Test public void launcherLoginChatIdentitySettingsAndRelogin() throws Exception {
        String cert = InstrumentationRegistry.getArguments().getString("sessionTestCertificate");
        assertNotNull("Use npm run test:android:main", cert);
        KeyStore trust = KeyStore.getInstance(KeyStore.getDefaultType()); trust.load(null);
        trust.setCertificateEntry("isolated-test", CertificateFactory.getInstance("X.509").generateCertificate(
                new ByteArrayInputStream(Base64.getDecoder().decode(cert))));
        TrustManagerFactory managers = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        managers.init(trust);
        SSLContext tls = SSLContext.getInstance("TLS"); tls.init(null, managers.getTrustManagers(), null);
        SSLSocketFactory previous = HttpsURLConnection.getDefaultSSLSocketFactory();
        SSLContext previousContext = SSLContext.getDefault();
        // Only this instrumentation process trusts the ephemeral cert; hostname checks stay enabled.
        SSLContext.setDefault(tls);
        HttpsURLConnection.setDefaultSSLSocketFactory(tls.getSocketFactory());
        ProductionApplication app = (ProductionApplication) instrumentation.getTargetContext().getApplicationContext();
        assertFalse("Harness requires clean install", app.sessionStore().snapshot().authenticated);
        try (ActivityScenario<ShellActivity> launcher = ActivityScenario.launch(ShellActivity.class)) {
            login();
            Activity list = screen(com.example.androidmessageapp.feature.n4.ui.N4Activity.class);
            RecyclerView rows = (RecyclerView) view(list, com.example.androidmessageapp.foundation.ui.R.id.list);
            long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(30);
            AtomicReference<View> row = new AtomicReference<>();
            do {
                instrumentation.runOnMainSync(() -> {
                    RecyclerView.ViewHolder holder = rows.findViewHolderForAdapterPosition(0);
                    if (holder != null) row.set(holder.itemView);
                });
                if (row.get() != null) break;
                Thread.sleep(100);
            } while (System.nanoTime() < deadline);
            assertNotNull("Backend conversation not rendered", row.get());
            instrumentation.runOnMainSync(() -> assertTrue(row.get().performClick()));
            Activity chat = screen(DeviceChatActivity.class);
            text(chat, com.example.androidmessageapp.feature.chat.R.id.chat_message_input, "Main launcher message");
            click(chat, com.example.androidmessageapp.feature.chat.R.id.chat_send);
            // Wait for composer completion; the harness separately asserts server message creation.
            long sentDeadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(30);
            AtomicReference<Boolean> sent = new AtomicReference<>(false);
            do {
                instrumentation.runOnMainSync(() -> {
                    TextView input = chat.findViewById(com.example.androidmessageapp.feature.chat.R.id.chat_message_input);
                    sent.set(input.getText().length() == 0);
                });
                if (sent.get()) break;
                Thread.sleep(100);
            } while (System.nanoTime() < sentDeadline);
            assertTrue("Send did not clear composer", sent.get());
            back(chat); screen(com.example.androidmessageapp.feature.n4.ui.N4Activity.class); back(list);
            Activity shell = screen(ShellActivity.class);
            click(shell, com.example.androidmessageapp.foundation.ui.R.id.n4_shell_profile);
            Activity profile = screen(IdentityRouteActivity.class);
            TextView name = (TextView) view(profile, com.example.member3.identity.R.id.input0);
            long profileDeadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(30);
            AtomicReference<String> loaded = new AtomicReference<>("");
            do {
                instrumentation.runOnMainSync(() -> loaded.set(name.getText().toString()));
                if (loaded.get().equals("Launcher account")) break;
                Thread.sleep(100);
            } while (System.nanoTime() < profileDeadline);
            assertEquals("Launcher account", loaded.get());
            back(profile);
            click(shell, com.example.androidmessageapp.foundation.ui.R.id.n4_shell_people);
            Activity people = screen(IdentityRouteActivity.class);
            view(people, com.example.member3.identity.R.id.list); back(people);
            click(shell, com.example.androidmessageapp.foundation.ui.R.id.n4_shell_settings);
            Activity settings = screen(DeviceSettingsActivity.class);
            view(settings, com.example.member3.device.R.id.device_settings_content); back(settings);
            click(shell, com.example.androidmessageapp.foundation.ui.R.id.n4_shell_logout);
            view(shell, com.example.androidmessageapp.foundation.ui.R.id.n4_shell_auth);
            assertFalse(app.sessionStore().snapshot().authenticated);
            login(); screen(com.example.androidmessageapp.feature.n4.ui.N4Activity.class);
        } finally {
            HttpsURLConnection.setDefaultSSLSocketFactory(previous);
            SSLContext.setDefault(previousContext);
            app.sessionStore().clear();
        }
    }
}
