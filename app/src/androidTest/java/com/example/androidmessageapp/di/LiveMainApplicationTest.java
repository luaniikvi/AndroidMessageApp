package com.example.androidmessageapp.di;

import com.example.androidmessageapp.App;
import com.example.androidmessageapp.R;
import com.example.androidmessageapp.navigation.ShellActivity;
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
import com.example.androidmessageapp.feature.identity.IdentityRouteActivity;
import com.example.androidmessageapp.feature.device.ui.DeviceChatActivity;
import com.example.androidmessageapp.feature.device.ui.DeviceSettingsActivity;
import com.google.android.material.tabs.TabLayout;
import java.io.ByteArrayInputStream;
import java.security.KeyStore;
import java.security.cert.CertificateFactory;
import java.util.Base64;
import java.util.concurrent.atomic.AtomicReference;
import javax.net.ssl.*;
import org.junit.Test;
import org.junit.Before;
import org.junit.After;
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
            if (type.isInstance(activity)) {
                instrumentation.waitForIdleSync();
                Thread.sleep(250); // Let resumed activities finish their window-focus transition.
                return activity;
            }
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
        click(screen(ShellActivity.class), com.example.androidmessageapp.R.id.social_shell_auth);
        Activity auth = screen(IdentityRouteActivity.class);
        text(auth, com.example.androidmessageapp.R.id.input0, "launcher@example.invalid");
        text(auth, com.example.androidmessageapp.R.id.input1, "Integration-test-only");
        click(auth, com.example.androidmessageapp.R.id.primary);
        click(screen(ShellActivity.class), com.example.androidmessageapp.R.id.social_shell_conversations);
    }
    private void harness(String path) throws Exception {
        HttpsURLConnection request = (HttpsURLConnection) new java.net.URL("https://localhost:31443/__test/" + path).openConnection();
        request.setConnectTimeout(10000); request.setReadTimeout(10000);
        try { assertEquals(204, request.getResponseCode()); } finally { request.disconnect(); }
    }
    private void received(Activity chat, String expected) throws Exception {
        long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(40);
        java.util.concurrent.atomic.AtomicBoolean found = new java.util.concurrent.atomic.AtomicBoolean();
        do {
            instrumentation.runOnMainSync(() -> found.set(containsText(chat.getWindow().getDecorView(), expected)));
            if (found.get()) return;
            Thread.sleep(100);
        } while (System.nanoTime() < deadline);
        fail("Peer message not rendered: " + expected);
    }
    private boolean containsText(View view, String expected) {
        if (view instanceof TextView && ((TextView) view).getText().toString().contains(expected)) return true;
        if (view instanceof android.view.ViewGroup) {
            android.view.ViewGroup group = (android.view.ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) if (containsText(group.getChildAt(i), expected)) return true;
        }
        return false;
    }
    private SSLSocketFactory previous;
    private SSLContext previousContext;
    @Before public void trustHarnessCertificate() throws Exception {
        String cert = InstrumentationRegistry.getArguments().getString("sessionTestCertificate");
        assertNotNull("Use npm run test:android:main", cert);
        KeyStore trust = KeyStore.getInstance(KeyStore.getDefaultType()); trust.load(null);
        trust.setCertificateEntry("isolated-test", CertificateFactory.getInstance("X.509").generateCertificate(
                new ByteArrayInputStream(Base64.getDecoder().decode(cert))));
        TrustManagerFactory managers = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        managers.init(trust);
        SSLContext tls = SSLContext.getInstance("TLS"); tls.init(null, managers.getTrustManagers(), null);
        // Socket.IO uses OkHttp's trust manager rather than HttpsURLConnection defaults.
        // Trust only the harness certificate in this test process; hostname checks stay enabled.
        okhttp3.OkHttpClient sockets = new okhttp3.OkHttpClient.Builder().sslSocketFactory(tls.getSocketFactory(),
                (X509TrustManager) managers.getTrustManagers()[0]).build();
        io.socket.client.IO.setDefaultOkHttpCallFactory(sockets);
        io.socket.client.IO.setDefaultOkHttpWebSocketFactory(sockets);
        previous = HttpsURLConnection.getDefaultSSLSocketFactory();
        previousContext = SSLContext.getDefault();
        // Only this instrumentation process trusts the ephemeral cert; hostname checks stay enabled.
        SSLContext.setDefault(tls);
        HttpsURLConnection.setDefaultSSLSocketFactory(tls.getSocketFactory());
    }
    @After public void restoreTlsDefaults() {
        io.socket.client.IO.setDefaultOkHttpCallFactory(null);
        io.socket.client.IO.setDefaultOkHttpWebSocketFactory(null);
        if (previous != null) HttpsURLConnection.setDefaultSSLSocketFactory(previous);
        if (previousContext != null) SSLContext.setDefault(previousContext);
    }
    private App app() {
        return (App) instrumentation.getTargetContext().getApplicationContext();
    }
    @Test public void launcherLoginChatIdentitySettingsAndRelogin() throws Exception {
        App app = app();
        assertFalse("Harness requires clean install", app.sessionStore().snapshot().authenticated);
        try (ActivityScenario<ShellActivity> launcher = ActivityScenario.launch(ShellActivity.class)) {
            login();
            Activity list = screen(com.example.androidmessageapp.navigation.SocialActivity.class);
            RecyclerView rows = (RecyclerView) view(list, com.example.androidmessageapp.R.id.list);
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
            text(chat, com.example.androidmessageapp.R.id.chat_message_input, "Main launcher message");
            click(chat, com.example.androidmessageapp.R.id.chat_send);
            // Wait for composer completion; the harness separately asserts server message creation.
            long sentDeadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(30);
            AtomicReference<Boolean> sent = new AtomicReference<>(false);
            do {
                instrumentation.runOnMainSync(() -> {
                    TextView input = chat.findViewById(com.example.androidmessageapp.R.id.chat_message_input);
                    sent.set(input.getText().length() == 0);
                });
                if (sent.get()) break;
                Thread.sleep(100);
            } while (System.nanoTime() < sentDeadline);
            assertTrue("Send did not clear composer", sent.get());
            harness("peer-send"); received(chat, "Peer live message");
            harness("socket-outage"); received(chat, "Peer reconnect message");
            back(chat); screen(com.example.androidmessageapp.navigation.SocialActivity.class); back(list);
            Activity shell = screen(ShellActivity.class);
            click(shell, com.example.androidmessageapp.R.id.social_shell_profile);
            Activity profile = screen(IdentityRouteActivity.class);
            TextView name = (TextView) view(profile, com.example.androidmessageapp.R.id.input0);
            long profileDeadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(30);
            AtomicReference<String> loaded = new AtomicReference<>("");
            do {
                instrumentation.runOnMainSync(() -> loaded.set(name.getText().toString()));
                if (loaded.get().equals("Launcher account")) break;
                Thread.sleep(100);
            } while (System.nanoTime() < profileDeadline);
            assertEquals("Launcher account", loaded.get());
            back(profile);
            click(shell, com.example.androidmessageapp.R.id.social_shell_people);
            Activity people = screen(IdentityRouteActivity.class);
            TabLayout tabs = (TabLayout) view(people, R.id.friendTabs);
            TextView status = (TextView) view(people, R.id.status);
            instrumentation.runOnMainSync(() -> {
                assertEquals(0, tabs.getSelectedTabPosition());
                assertEquals(people.getString(R.string.id_no_friends), status.getText().toString());
                tabs.getTabAt(1).select();
            });
            String username = InstrumentationRegistry.getArguments().getString("peerUsername");
            assertNotNull("Missing test peer username", username);
            text(people, R.id.input0, "@" + username);
            click(people, R.id.primary);
            TextView result = (TextView) view(people, R.id.name);
            instrumentation.runOnMainSync(() -> assertEquals("Launcher peer", result.getText().toString()));
            back(people);
            click(shell, com.example.androidmessageapp.R.id.social_shell_settings);
            Activity settings = screen(DeviceSettingsActivity.class);
            view(settings, com.example.androidmessageapp.R.id.device_settings_content); back(settings);
            click(shell, com.example.androidmessageapp.R.id.social_shell_logout);
            view(shell, com.example.androidmessageapp.R.id.social_shell_auth);
            assertFalse(app.sessionStore().snapshot().authenticated);
            login(); screen(com.example.androidmessageapp.navigation.SocialActivity.class);
        } finally {
            app.sessionStore().clear();
        }
    }
    private android.content.SharedPreferences marker() {
        // Test metadata only: no tokens or passwords. Keystore/session persistence stays production.
        return instrumentation.getTargetContext().getSharedPreferences("live_main_marker", 0);
    }
    private void ready() throws Exception {
        view(screen(ShellActivity.class), com.example.androidmessageapp.R.id.social_shell_conversations);
        assertEquals(ProductionBootstrap.State.READY, app().startup().state().getValue());
        assertTrue(app().sessionStore().snapshot().authenticated);
    }
    @Test public void persistSessionBeforeProcessDeath() throws Exception {
        assertFalse(app().sessionStore().snapshot().authenticated);
        try (ActivityScenario<ShellActivity> launcher = ActivityScenario.launch(ShellActivity.class)) {
            login();
            back(screen(com.example.androidmessageapp.navigation.SocialActivity.class));
            ready();
            assertTrue(marker().edit().putInt("pid", android.os.Process.myPid())
                    .putString("sid", app().sessionStore().sessionId())
                    .putString("user", app().sessionStore().snapshot().userId).commit());
        }
        // Deliberately retain only this synthetic login for the host-controlled force-stop phase.
    }
    @Test public void restoreSessionAfterProcessDeath() throws Exception {
        assertTrue("Missing persisted phase", marker().contains("pid"));
        assertNotEquals("Must be a new OS process", marker().getInt("pid", -1), android.os.Process.myPid());
        try (ActivityScenario<ShellActivity> launcher = ActivityScenario.launch(ShellActivity.class)) {
            ready();
            assertEquals(marker().getString("sid", null), app().sessionStore().sessionId());
            assertEquals(marker().getString("user", null), app().sessionStore().snapshot().userId);
            Activity shell = screen(ShellActivity.class);
            click(shell, com.example.androidmessageapp.R.id.social_shell_profile);
            Activity profile = screen(IdentityRouteActivity.class);
            TextView name = (TextView) view(profile, com.example.androidmessageapp.R.id.input0);
            long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(30);
            AtomicReference<String> loaded = new AtomicReference<>("");
            do {
                instrumentation.runOnMainSync(() -> loaded.set(name.getText().toString()));
                if ("Launcher account".equals(loaded.get())) break;
                Thread.sleep(100);
            } while (System.nanoTime() < deadline);
            assertEquals("Restored credentials must reach real backend", "Launcher account", loaded.get());
            back(profile);
            click(shell, com.example.androidmessageapp.R.id.social_shell_logout);
            view(shell, com.example.androidmessageapp.R.id.social_shell_auth);
            assertFalse(app().sessionStore().snapshot().authenticated);
        } finally {
            app().sessionStore().clear();
            marker().edit().clear().commit();
        }
    }
    @Test public void connectionFailureThenRetryLogin() throws Exception {
        assertFalse(app().sessionStore().snapshot().authenticated);
        try (ActivityScenario<ShellActivity> launcher = ActivityScenario.launch(ShellActivity.class)) {
            click(screen(ShellActivity.class), com.example.androidmessageapp.R.id.social_shell_auth);
            Activity auth = screen(IdentityRouteActivity.class);
            text(auth, com.example.androidmessageapp.R.id.input0, "launcher@example.invalid");
            text(auth, com.example.androidmessageapp.R.id.input1, "Integration-test-only");
            click(auth, com.example.androidmessageapp.R.id.primary);
            view(auth, com.example.androidmessageapp.R.id.retry);
            TextView status = (TextView) view(auth, com.example.androidmessageapp.R.id.status);
            instrumentation.runOnMainSync(() -> assertEquals(auth.getString(com.example.androidmessageapp.R.string.id_offline),
                    status.getText().toString()));
            assertFalse("Network failure cannot authenticate", app().sessionStore().snapshot().authenticated);
            HttpsURLConnection recovery = (HttpsURLConnection) new java.net.URL("https://localhost:31443/__test/recover").openConnection();
            recovery.setConnectTimeout(10000); recovery.setReadTimeout(10000);
            try { assertEquals(204, recovery.getResponseCode()); }
            finally { recovery.disconnect(); }
            click(auth, com.example.androidmessageapp.R.id.retry);
            ready();
        } finally { app().sessionStore().clear(); }
    }

}
