package com.example.androidmessageapp;

import com.example.androidmessageapp.feature.device.data.DeviceSettings;
import com.example.androidmessageapp.feature.device.platform.DeviceCoordinator;
import com.example.androidmessageapp.feature.device.ui.DeviceSettingsFragment;
import com.example.androidmessageapp.di.ProductionBootstrap;
import com.example.androidmessageapp.di.ProductionSession;
import com.example.androidmessageapp.di.ShellBootstrap;
import com.example.androidmessageapp.di.StartupHost;
import com.example.androidmessageapp.navigation.ProductionChatNavigation;
import com.example.androidmessageapp.navigation.ShellActivity;
import com.example.androidmessageapp.push.ProductionPush;
import android.app.Application;
import android.app.Activity;
import com.example.androidmessageapp.feature.chat.data.ChatMedia;
import com.example.androidmessageapp.feature.chat.data.ChatSession;
import android.os.Bundle;
import com.example.androidmessageapp.feature.calls.platform.CallNotifications;
import android.content.Intent;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import androidx.appcompat.app.AppCompatDelegate;
import com.example.androidmessageapp.BuildConfig;
import com.example.androidmessageapp.data.local.AppDatabase;
import com.example.androidmessageapp.feature.chat.ui.HostedChatSurfaceFactory;
import com.example.androidmessageapp.core.contracts.*;
import com.example.androidmessageapp.feature.device.*;
import com.example.androidmessageapp.feature.identity.*;
import com.example.androidmessageapp.core.network.*;
import java.util.EnumMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Main APK composition. Credentials, HTTP and feature scopes have a single owner. */
public final class App extends Application implements ChatMedia.Host, StartupHost, IdentityHost, CallNotifications.Foreground,
        AvatarHost, DeviceHost, com.example.androidmessageapp.feature.device.ui.BubbleLauncher.Host, DeviceSettingsFragment.SettingsHost {
    private SessionStore sessions;
    private HttpApi api;
    private ProductionBootstrap startup;
    private DeviceCoordinator device;
    private SessionProviderAdapter provider;
    private ProductionPush push;
    private ChatSurfaceFactory surfaces;
    private final ExecutorService storage = Executors.newSingleThreadExecutor();
    private final ExecutorService io = Executors.newFixedThreadPool(2);

    private Activity resumed;
    @Override public Activity resumedActivity() { return resumed; }

    @Override public void onCreate() {
        super.onCreate();
        if (BuildConfig.DEBUG) {
            com.example.androidmessageapp.core.network.ConnectionDiagnostics.setLogger(
                    line -> android.util.Log.w("ChatConnection", line));
        }
        registerActivityLifecycleCallbacks(new ActivityLifecycleCallbacks() {
            @Override public void onActivityResumed(Activity activity) {
                resumed = activity;
                if (push != null) push.foreground();
                com.example.androidmessageapp.feature.chat.data.ChatSession.foreground(sessions, io);
            }
            @Override public void onActivityPaused(Activity activity) { if (resumed == activity) resumed = null; }
            @Override public void onActivityCreated(Activity activity, Bundle state) { }
            @Override public void onActivityPostCreated(Activity activity, Bundle state) {
                if (!(activity instanceof androidx.appcompat.app.AppCompatActivity) || activity.isFinishing()) return;
                if (activity instanceof com.example.androidmessageapp.navigation.SocialActivity) {
                    String route = activity.getIntent().getStringExtra("route");
                    if (Route.Name.Call.name().equals(route) || Route.Name.StartCall.name().equals(route)) return;
                }
                com.example.androidmessageapp.feature.calls.ui.CallBanner.attach(
                        (androidx.appcompat.app.AppCompatActivity) activity);
            }
            @Override public void onActivityStarted(Activity activity) { }
            @Override public void onActivityStopped(Activity activity) { }
            @Override public void onActivitySaveInstanceState(Activity activity, Bundle state) { }
            @Override public void onActivityDestroyed(Activity activity) { if (resumed == activity) resumed = null; }
        });
        sessions = new SessionStore(this);
        AppCompatDelegate.setDefaultNightMode(new DeviceSettings(this).theme());
        Handler handler = new Handler(Looper.getMainLooper());
        IdentityRoute identity = new IdentityRoute(this);
        Map<Route.Name, RouteRegistry.Entry> entries = new EnumMap<>(Route.Name.class);
        for (Route.Name name : new Route.Name[] {Route.Name.Auth, Route.Name.Profile, Route.Name.People})
            entries.put(name, identity);
        entries.put(Route.Name.Settings, new SettingsRoute(this));
        entries.put(Route.Name.Chat, new ChatRoute(this));
        try { api = new HttpApi(BuildConfig.API_BASE_URL, sessions); }
        catch (IllegalArgumentException invalidEndpoint) {
            // Missing/invalid production configuration is visible and never selects a fake API.
            startup = new ProductionBootstrap(sessions, storage, handler::post,
                    () -> { AppDatabase.retireCredentials(this); throw new IllegalStateException("Configure HTTPS appApiBaseUrl"); },
                    () -> { throw new IllegalStateException("HTTP unavailable"); });
            startup.start();
            return;
        }
        device = new DeviceCoordinator(this, this);
        push = new ProductionPush(this, sessions, device);
        surfaces = new HostedChatSurfaceFactory(id -> ProductionSession.current(sessions).chatBinding(id),
                device.chatVisibility(), context -> new ProductionChatNavigation(context, sessions));
        provider = new SessionProviderAdapter(sessions, api, storage,
                () -> Looper.myLooper() == Looper.getMainLooper());
        provider.onLogoutInitiated(() -> device.unregister((data, error) -> { }));
        startup = new ProductionBootstrap(this, sessions, api, provider, storage, io, handler::post, entries,
                () -> AppDatabase.retireCredentials(this));
        startup.start();
        android.util.Log.i("ProductionPush", "Push provider: " + push.state());
    }

    @Override public ProductionBootstrap startup() { return startup; }
    @Override public ChatMedia chatMedia(String actor) { return ChatSession.mediaFor(sessions, actor); }
    @Override public SessionStore sessionStore() { return sessions; }
    @Override public Api identityApi() { return api; }
    @Override public Api deviceApi() { return api; }
    @Override public ChatSurfaceFactory chatSurfaces() { return surfaces; }
    @Override public void openAuthentication() {
        if (startup.state().getValue() == ProductionBootstrap.State.ANONYMOUS)
            new IdentityRoute(this).open(Route.of(Route.Name.Auth, null));
    }
    @Override public void authenticated() {
        startActivity(new Intent(this, ShellActivity.class).addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP));
    }
    private void open(Route route) {
        ShellBootstrap shell = ShellBootstrap.current();
        if (shell == null) throw new IllegalStateException("Shell unavailable");
        shell.navigator().open(route);
    }
    @Override public void openChat(String id) { open(Route.of(Route.Name.Chat, id)); }
    @Override public void openConversation(String id) { openChat(id); }
    @Override public void openSettings() { open(Route.of(Route.Name.Settings, null)); }
    /** The signed-in account's own profile; IdentityRoute maps the empty id to the "self" screen. */
    @Override public void openProfile() { open(new Route(Route.Name.Profile, sessionStore().userId(), null)); }
    @Override public void logout() {
        if (api == null || provider == null) return;
        // Launcher/shell and identity/menu share one coordinator: device unregister hook +
        // server revoke with the captured old bearer, then a fenced off-main local clear.
        ShellBootstrap shell = ShellBootstrap.current();
        if (shell != null) { shell.logout(); return; }
        provider.logout();
    }
    @Override public Api.Task loadAvatar(String id, Api.Callback callback) { return api.loadAvatar(id, callback); }
    @Override public Api.Task uploadAvatar(Uri uri, Api.Callback callback) { return api.uploadAvatar(this, uri, callback); }
    @Override public void themeChanged(int mode) { AppCompatDelegate.setDefaultNightMode(mode); }
    @Override public void devicePreferencesChanged() {
        if (push != null) push.refresh();
        DeviceSettings settings = new DeviceSettings(this);
        if (!settings.enabled()) device.dismissNotifications();
        else if (!settings.bubbles()) closeBubbles();
    }
    @Override public void closeBubbles() { if (device != null) device.closeBubbles(); }
    @Override public DeviceCoordinator bubbleCoordinator() { return device; }
    @Override public void incomingCall(Map<String, String> payload) {
        ShellBootstrap shell = ShellBootstrap.current();
        if (shell != null) shell.incoming(payload);
    }
    public String pushState() { return push == null ? "unavailable" : push.state(); }
    public void pushToken(String token) { if (push != null) push.token(token); }
    public void callPush(Map<String, String> payload, Runnable done) {
        Map<String, String> copy = new java.util.HashMap<>(payload);
        afterRestore(() -> {
            com.example.androidmessageapp.di.SocialGraph graph = com.example.androidmessageapp.di.SocialFeature.current();
            if (!BuildConfig.FCM_ENABLED || graph == null || graph.isClosed() || !graph.actorId.equals(sessions.userId())) {
                done.run();
                return;
            }
            graph.incoming.handle(copy, done);
        }, done);
    }

    public void pushPayload(Map<String, String> payload) { pushPayload(payload, () -> {}); }
    public void pushPayload(Map<String, String> payload, Runnable done) {
        Map<String, String> copy = new java.util.HashMap<>(payload);
        afterRestore(() -> push.payload(copy, done), done);
    }

    // A cold-start data message must wait for session restoration and shell wiring.
    private void afterRestore(Runnable ready, Runnable unavailable) {
        Handler main = new Handler(Looper.getMainLooper());
        main.post(() -> {
            androidx.lifecycle.Observer<ProductionBootstrap.State> observer = new androidx.lifecycle.Observer<ProductionBootstrap.State>() {
                @Override public void onChanged(ProductionBootstrap.State state) {
                    if (state == ProductionBootstrap.State.RESTORING) return;
                    startup.state().removeObserver(this);
                    if (state == ProductionBootstrap.State.READY) ready.run();
                    else unavailable.run();
                }
            };
            startup.state().observeForever(observer);
            main.postDelayed(() -> startup.state().removeObserver(observer), 10000);
        });
    }
}
