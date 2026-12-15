package com.example.androidmessageapp.navigation;

import com.example.androidmessageapp.di.ProductionBootstrap;
import com.example.androidmessageapp.di.ShellBootstrap;
import com.example.androidmessageapp.di.StartupHost;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;
import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import com.example.androidmessageapp.R;
import com.example.androidmessageapp.core.contracts.Route;
import com.example.androidmessageapp.core.contracts.SessionProvider;
import com.google.android.material.appbar.MaterialToolbar;

/** Launcher observes Application startup before binding the authenticated shell. */
public final class ShellActivity extends AppCompatActivity {
    private static final String ROUTE = "social_shell_route";
    private ShellBootstrap bootstrap;
    private Route placeholder;
    private StartupHost startupHost;

    public static Intent placeholder(Context context, Route route) {
        return new Intent(context, ShellActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(ROUTE, route.name.name()).putExtra("id", route.id).putExtra("mode", route.mode);
    }

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState); EdgeToEdge.enable(this);
        setContentView(R.layout.social_shell_screen);
        View root = findViewById(R.id.social_shell_root);
        ViewCompat.setOnApplyWindowInsetsListener(root, (view, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom); return insets;
        });
        MaterialToolbar toolbar = findViewById(R.id.social_shell_toolbar);
        String name = getIntent().getStringExtra(ROUTE);
        if (name != null) {
            try { placeholder = new Route(Route.Name.valueOf(name), getIntent().getStringExtra("id"), getIntent().getStringExtra("mode")); }
            catch (RuntimeException invalid) { finish(); return; }
            toolbar.setNavigationIcon(R.drawable.social_ic_back);
            toolbar.setNavigationContentDescription(R.string.social_back);
            toolbar.setNavigationOnClickListener(view -> finish());
            toolbar.setTitle(title(placeholder.name));
            findViewById(R.id.social_shell_actions).setVisibility(View.GONE);
            ((TextView) findViewById(R.id.social_shell_status)).setText(R.string.social_shell_entry_unavailable);
            findViewById(R.id.social_shell_home).setVisibility(View.VISIBLE);
            findViewById(R.id.social_shell_home).setOnClickListener(view -> finish());
            return;
        }
        findViewById(R.id.social_shell_auth).setOnClickListener(view -> open(Route.of(Route.Name.Auth, null)));
        findViewById(R.id.social_shell_retry).setOnClickListener(view -> {
            ShellBootstrap latest = ShellBootstrap.current();
            if (latest != null && latest.logoutState().getValue() == ShellBootstrap.LogoutState.FAILED) {
                latest.retryLogout();
                return;
            }
            if (startupHost != null && startupHost.startup().state().getValue() == ProductionBootstrap.State.FAILED) {
                startupHost.startup().retry();
                return;
            }
            if (latest != null) latest.retryIntegration();
        });
        findViewById(R.id.social_shell_conversations).setOnClickListener(view -> open(Route.of(Route.Name.Conversations, null)));
        findViewById(R.id.social_shell_people).setOnClickListener(view -> open(Route.of(Route.Name.People, null)));
        findViewById(R.id.social_shell_settings).setOnClickListener(view -> open(Route.of(Route.Name.Settings, null)));
        findViewById(R.id.social_shell_history).setOnClickListener(view -> open(Route.of(Route.Name.CallHistory, null)));
        findViewById(R.id.social_shell_profile).setOnClickListener(view -> {
            SessionProvider.SessionState session = bootstrap == null ? null : bootstrap.session();
            if (session != null && session.authenticated) open(Route.of(Route.Name.Profile, session.userId));
        });
        findViewById(R.id.social_shell_logout).setOnClickListener(view -> { if (bootstrap != null) bootstrap.logout(); });
    }

    @Override protected void onStart() {
        super.onStart();
        if (placeholder != null) return;
        if (getApplication() instanceof StartupHost) {
            startupHost = (StartupHost) getApplication();
            startupHost.startup().state().removeObservers(this);
            startupHost.startup().state().observe(this, this::renderStartup);
            return;
        }
        bindShell();
    }

    private void bindShell() {
        ShellBootstrap latest = ShellBootstrap.current();
        if (bootstrap != latest && bootstrap != null) {
            bootstrap.state().removeObservers(this);
            bootstrap.logoutState().removeObservers(this);
        }
        bootstrap = latest;
        if (bootstrap == null) { render(null); return; }
        bootstrap.state().removeObservers(this);
        bootstrap.state().observe(this, this::render);
        bootstrap.logoutState().removeObservers(this);
        bootstrap.logoutState().observe(this, ignored -> render(bootstrap.state().getValue()));
    }

    private void renderStartup(ProductionBootstrap.State state) {
        if (bootstrap != null) { bootstrap.state().removeObservers(this); bootstrap.logoutState().removeObservers(this); }
        bootstrap = null;
        if (state == ProductionBootstrap.State.READY) { bindShell(); return; }
        render(null);
        boolean anonymous = state == ProductionBootstrap.State.ANONYMOUS;
        boolean failed = state == ProductionBootstrap.State.FAILED;
        ((TextView) findViewById(R.id.social_shell_status)).setText(
                failed ? R.string.social_shell_startup_failed : anonymous ? R.string.social_shell_needs_session
                        : R.string.social_shell_restoring);
        findViewById(R.id.social_shell_auth).setVisibility(anonymous ? View.VISIBLE : View.GONE);
        findViewById(R.id.social_shell_retry).setVisibility(failed ? View.VISIBLE : View.GONE);
    }

    private void render(ShellBootstrap.State state) {
        boolean ready = state == ShellBootstrap.State.READY;
        ShellBootstrap.LogoutState logout = bootstrap == null
                ? ShellBootstrap.LogoutState.IDLE : bootstrap.logoutState().getValue();
        boolean loggingOut = logout == ShellBootstrap.LogoutState.PENDING;
        boolean logoutFailed = logout == ShellBootstrap.LogoutState.FAILED;
        TextView status = findViewById(R.id.social_shell_status);
        if (loggingOut) status.setText(R.string.social_shell_logout_pending);
        else if (logoutFailed) status.setText(R.string.social_shell_logout_failed);
        else status.setText(ready ? R.string.social_shell_ready : state == ShellBootstrap.State.INTEGRATION_UNAVAILABLE
                ? R.string.social_shell_integration_unavailable : R.string.social_shell_needs_session);
        boolean enabled = ready && !loggingOut && !logoutFailed;
        int signedIn = enabled ? View.VISIBLE : View.GONE;
        ((TextView) findViewById(R.id.shell_heading)).setText(
                ready ? R.string.social_shell_signed_in : R.string.social_shell_welcome);
        findViewById(R.id.social_shell_conversations).setVisibility(signedIn);
        findViewById(R.id.shell_shortcuts).setVisibility(signedIn);
        findViewById(R.id.social_shell_logout).setVisibility(signedIn);
        for (int id : new int[] { R.id.social_shell_conversations, R.id.social_shell_people, R.id.social_shell_settings,
                R.id.social_shell_history, R.id.social_shell_profile, R.id.social_shell_logout }) findViewById(id).setEnabled(enabled);
        boolean retry = state == ShellBootstrap.State.INTEGRATION_UNAVAILABLE || logoutFailed;
        findViewById(R.id.social_shell_auth).setVisibility(enabled || loggingOut || retry ? View.GONE : View.VISIBLE);
        findViewById(R.id.social_shell_retry).setVisibility(retry ? View.VISIBLE : View.GONE);
    }

    private void open(Route route) {
        if (route.name == Route.Name.Auth && startupHost != null) {
            if (startupHost.startup().state().getValue() == ProductionBootstrap.State.ANONYMOUS)
                startupHost.openAuthentication();
            return;
        }
        ShellBootstrap latest = ShellBootstrap.current();
        if (latest != null) latest.navigator().open(route);
        else startActivity(placeholder(this, route));
    }

    private static int title(Route.Name name) {
        switch (name) {
            case Auth: return R.string.social_shell_auth;
            case Profile: return R.string.social_shell_profile;
            case People: return R.string.social_shell_people;
            case Settings: return R.string.social_shell_settings;
            case Chat: return R.string.social_shell_chat;
            default: return R.string.social_shell_title;
        }
    }
}
