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
        instrumentation.runOnMainSync(() -> assertTrue(activity.getResources().getResourceName(id), target.performClick()));
    }
    private void text(Activity activity, int id, String value) throws Exception {
        TextView target = (TextView) view(activity, id);
        instrumentation.runOnMainSync(() -> target.setText(value));
    }
    private void back(Activity activity) {
        instrumentation.runOnMainSync(() -> ((AppCompatActivity) activity).getOnBackPressedDispatcher().onBackPressed());
    }
    private void login() throws Exception {
        Activity launcher = screen(ShellActivity.class);
        instrumentation.runOnMainSync(() -> assertFalse(launcher.findViewById(R.id.glass_bar_scrim).isShown()));
        click(launcher, R.id.shell_welcome_auth);
        Activity auth = screen(IdentityRouteActivity.class);
        text(auth, com.example.androidmessageapp.R.id.input0, "launcher@example.invalid");
        text(auth, com.example.androidmessageapp.R.id.input1, "Integration-test-only");
        click(auth, com.example.androidmessageapp.R.id.primary);
        // Authenticating returns to the shell, which already shows the conversation list tab.
        screen(ShellActivity.class);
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
    private void capture(String name) throws Exception {
        instrumentation.waitForIdleSync();
        android.graphics.Bitmap image = instrumentation.getUiAutomation().takeScreenshot();
        assertNotNull(image);
        try (java.io.FileOutputStream out = new java.io.FileOutputStream(
                new java.io.File(app().getExternalFilesDir(null), name + ".png"))) {
            assertTrue(image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out));
        } finally { image.recycle(); }
    }

    private void verifyThemeScroll() throws Exception {
        Activity settings = screen(ShellActivity.class);
        android.widget.RadioGroup options = (android.widget.RadioGroup) view(settings, R.id.themes);
        instrumentation.runOnMainSync(() -> options.check(R.id.light));
        settings = screen(ShellActivity.class);
        android.widget.ScrollView scroll = (android.widget.ScrollView) view(settings, R.id.settingsScroll);
        java.util.concurrent.atomic.AtomicInteger offset = new java.util.concurrent.atomic.AtomicInteger();
        instrumentation.runOnMainSync(() -> {
            scroll.scrollTo(0, Math.round(175 * scroll.getResources().getDisplayMetrics().density));
            offset.set(scroll.getScrollY());
            assertTrue("Settings must be scrolled for the regression check", offset.get() > 0);
        });
        capture("settings-light");
        android.widget.RadioGroup currentOptions = (android.widget.RadioGroup) view(settings, R.id.themes);
        instrumentation.runOnMainSync(() -> currentOptions.check(R.id.dark));
        long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(10);
        Activity replacement;
        do {
            replacement = screen(ShellActivity.class);
            if (replacement != settings) break;
        } while (System.nanoTime() < deadline);
        assertNotSame(settings, replacement);
        android.widget.ScrollView restored = (android.widget.ScrollView) view(replacement, R.id.settingsScroll);
        instrumentation.runOnMainSync(() -> {
            assertTrue(((android.widget.RadioButton) restored.findViewById(R.id.dark)).isChecked());
            assertEquals(offset.get(), restored.getScrollY());
        });
        capture("settings-dark");
    }

    private Activity ringingCall() throws Exception {
        long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(25);
        AtomicReference<Activity> ringing = new AtomicReference<>();
        do {
            Activity candidate = foreground();
            if (candidate instanceof com.example.androidmessageapp.navigation.SocialActivity) {
                instrumentation.runOnMainSync(() -> {
                    TextView status = candidate.findViewById(R.id.status);
                    if (status != null && candidate.getString(R.string.social_ringing).contentEquals(status.getText())) {
                        ringing.set(candidate);
                    }
                });
            }
            if (ringing.get() != null) return ringing.get();
            Thread.sleep(100);
        } while (System.nanoTime() < deadline);
        throw new AssertionError("Outgoing call never rang");
    }

    private void awaitImagePreview(Activity chat) throws Exception {
        long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(15);
        java.util.concurrent.atomic.AtomicBoolean loaded = new java.util.concurrent.atomic.AtomicBoolean();
        do {
            instrumentation.runOnMainSync(() -> {
                java.util.ArrayList<View> matches = new java.util.ArrayList<>();
                chat.getWindow().getDecorView().findViewsWithText(matches, "chat-preview.png", View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION);
                for (View match : matches) {
                    if (match instanceof android.widget.ImageView && ((android.widget.ImageView) match).getDrawable()
                            instanceof android.graphics.drawable.BitmapDrawable) loaded.set(true);
                }
            });
            if (loaded.get()) return;
            Thread.sleep(100);
        } while (System.nanoTime() < deadline);
        fail("Image preview never decoded");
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
            // The conversation list is the launcher's first tab, not a separate Activity.
            Activity shell = screen(ShellActivity.class);
            com.google.android.material.chip.ChipGroup filters =
                    (com.google.android.material.chip.ChipGroup) view(shell, R.id.inbox_choices);
            instrumentation.runOnMainSync(() -> filters.check(R.id.inbox_strangers));
            RecyclerView rows = (RecyclerView) view(shell, com.example.androidmessageapp.R.id.list);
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
            Activity inbox = shell;
            instrumentation.runOnMainSync(() -> {
                assertTrue(containsText(row.get(), "Launcher peer"));
                View pill = inbox.findViewById(R.id.glass_bar);
                assertTrue(pill.isShown());
                assertTrue(pill.getWidth() < rows.getWidth());
                for (int tab : new int[]{R.id.glass_tab_conversations, R.id.glass_tab_calls,
                        R.id.glass_tab_people, R.id.glass_tab_settings}) {
                    assertNull("Navigation tap ripple", inbox.findViewById(tab).getForeground());
                }
            });
            capture("inbox-glass");
            instrumentation.runOnMainSync(() -> assertTrue(row.get().performClick()));
            Activity chat = screen(DeviceChatActivity.class);
            click(chat, R.id.chat_more);
            text(chat, R.id.chat_search_input, "unused search");
            click(chat, R.id.chat_search);
            view(chat, R.id.chat_messages);
            click(chat, R.id.chat_close_tools);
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
            harness("peer-typing");
            view(chat, R.id.chat_typing);
            harness("peer-media");
            awaitImagePreview(chat);
            received(chat, chat.getString(R.string.chat_voice_play));
            java.util.concurrent.atomic.AtomicBoolean tapped = new java.util.concurrent.atomic.AtomicBoolean();
            instrumentation.runOnMainSync(() -> {
                java.util.ArrayList<View> matches = new java.util.ArrayList<>();
                chat.getWindow().getDecorView().findViewsWithText(matches, chat.getString(R.string.chat_voice_play), View.FIND_VIEWS_WITH_TEXT);
                for (View match : matches) {
                    if (match instanceof android.widget.Button && match.isShown() && match.performClick()) {
                        tapped.set(true);
                        break;
                    }
                }
            });
            assertTrue("Voice playback button missing", tapped.get());
            view(chat, R.id.chat_voice_seek);
            harness("socket-outage"); received(chat, "Peer reconnect message");
            click(chat, R.id.chat_audio_call);
            Activity call = ringingCall();
            instrumentation.runOnMainSync(() -> assertFalse(call.findViewById(R.id.start).isShown()));
            click(call, R.id.end);
            back(call);
            screen(DeviceChatActivity.class);
            back(chat); screen(ShellActivity.class);
            // "Hồ sơ của tôi" lives in the settings tab now and opens in place.
            click(shell, com.example.androidmessageapp.R.id.glass_tab_settings);
            verifyThemeScroll();
            shell = screen(ShellActivity.class);
            click(shell, com.example.androidmessageapp.R.id.accountProfile);
            TextView name = (TextView) view(shell, com.example.androidmessageapp.R.id.input0);
            long profileDeadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(30);
            AtomicReference<String> loaded = new AtomicReference<>("");
            do {
                instrumentation.runOnMainSync(() -> loaded.set(name.getText().toString()));
                if (loaded.get().equals("Launcher account")) break;
                Thread.sleep(100);
            } while (System.nanoTime() < profileDeadline);
            assertEquals("Launcher account", loaded.get());
            // Back closes the embedded profile and returns to the settings tab.
            back(shell);
            view(shell, com.example.androidmessageapp.R.id.accountProfile);
            click(shell, R.id.accountPrivacy);
            android.widget.CompoundButton strangers = (android.widget.CompoundButton) view(shell, R.id.strangerMessages);
            instrumentation.runOnMainSync(() -> assertTrue(strangers.isChecked()));
            back(shell);
            click(shell, com.example.androidmessageapp.R.id.glass_tab_people);
            Activity people = shell;
            TabLayout tabs = (TabLayout) view(people, R.id.friendTabs);
            received(people, "Launcher friend");
            instrumentation.runOnMainSync(() -> {
                assertEquals(0, tabs.getSelectedTabPosition());
                tabs.getTabAt(1).select();
            });
            String username = InstrumentationRegistry.getArguments().getString("peerUsername");
            assertNotNull("Missing test peer username", username);
            text(people, R.id.input0, "@" + username);
            click(people, R.id.primary);
            TextView result = (TextView) view(people, R.id.name);
            instrumentation.runOnMainSync(() -> assertEquals("Launcher peer", result.getText().toString()));
            click(shell, com.example.androidmessageapp.R.id.glass_tab_settings);
            view(shell, com.example.androidmessageapp.R.id.settingsToolbar);
            click(shell, com.example.androidmessageapp.R.id.accountLogout);
            // Logout asks first: the confirmation dialog must not sign the account out by itself.
            instrumentation.runOnMainSync(() -> assertTrue(app.sessionStore().snapshot().authenticated));
            back(shell);
            // Confirming runs the same coordinator the dialog's positive button calls.
            instrumentation.runOnMainSync(() -> app.logout());
            view(shell, com.example.androidmessageapp.R.id.shell_welcome_auth);
            assertFalse(app.sessionStore().snapshot().authenticated);
            login(); screen(ShellActivity.class);
        } finally {
            app.sessionStore().clear();
        }
    }
    private android.content.SharedPreferences marker() {
        // Test metadata only: no tokens or passwords. Keystore/session persistence stays production.
        return instrumentation.getTargetContext().getSharedPreferences("live_main_marker", 0);
    }
    private void ready() throws Exception {
        view(screen(ShellActivity.class), com.example.androidmessageapp.R.id.glass_tab_conversations);
        assertEquals(ProductionBootstrap.State.READY, app().startup().state().getValue());
        assertTrue(app().sessionStore().snapshot().authenticated);
    }
    @Test public void persistSessionBeforeProcessDeath() throws Exception {
        assertFalse(app().sessionStore().snapshot().authenticated);
        try (ActivityScenario<ShellActivity> launcher = ActivityScenario.launch(ShellActivity.class)) {
            login();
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
            click(shell, com.example.androidmessageapp.R.id.glass_tab_settings);
            click(shell, com.example.androidmessageapp.R.id.accountProfile);
            TextView name = (TextView) view(shell, com.example.androidmessageapp.R.id.input0);
            long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(30);
            AtomicReference<String> loaded = new AtomicReference<>("");
            do {
                instrumentation.runOnMainSync(() -> loaded.set(name.getText().toString()));
                if ("Launcher account".equals(loaded.get())) break;
                Thread.sleep(100);
            } while (System.nanoTime() < deadline);
            assertEquals("Restored credentials must reach real backend", "Launcher account", loaded.get());
            back(shell);
            instrumentation.runOnMainSync(() -> app().logout());
            view(shell, com.example.androidmessageapp.R.id.shell_welcome_auth);
            assertFalse(app().sessionStore().snapshot().authenticated);
        } finally {
            app().sessionStore().clear();
            marker().edit().clear().commit();
        }
    }
    @Test public void connectionFailureThenRetryLogin() throws Exception {
        assertFalse(app().sessionStore().snapshot().authenticated);
        try (ActivityScenario<ShellActivity> launcher = ActivityScenario.launch(ShellActivity.class)) {
            click(screen(ShellActivity.class), com.example.androidmessageapp.R.id.shell_welcome_auth);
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
