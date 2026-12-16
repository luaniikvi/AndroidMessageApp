package com.example.androidmessageapp.feature.identity;

import com.example.androidmessageapp.feature.identity.ui.IdentityFragment;
import com.example.androidmessageapp.R;
import android.net.Uri;
import android.os.Bundle;
import android.widget.FrameLayout;
import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import com.example.androidmessageapp.core.contracts.Route;
import com.example.androidmessageapp.core.network.Api;
import com.example.androidmessageapp.core.network.SessionStore;

/** Production host; dependencies and navigation belong to the Application. */
public final class IdentityRouteActivity extends AppCompatActivity implements IdentityHost, AvatarHost {
    private static final String ACCOUNT_PAGE = "identity.account_page";

    public static android.content.Intent accountSettings(android.content.Context context, String page) {
        return IdentityRoute.intent(context, Route.of(Route.Name.People, null)).putExtra(ACCOUNT_PAGE, page);
    }

    private IdentityHost host;
    private AvatarHost avatars;
    private boolean protectedRoute;
    private String sessionId;
    private final Runnable ended = () -> runOnUiThread(this::finish);

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        if (!(getApplication() instanceof IdentityHost) || !(getApplication() instanceof AvatarHost))
            throw new IllegalStateException("Application must supply identity and avatar dependencies");
        host = (IdentityHost) getApplication();
        avatars = (AvatarHost) getApplication();
        final Route route;
        try {
            route = Route.of(Route.Name.valueOf(getIntent().getStringExtra(IdentityRoute.NAME)),
                    getIntent().getStringExtra(IdentityRoute.USER));
            IdentityRoute.intent(this, route); // Reject routes owned by another feature.
        } catch (RuntimeException invalid) { finish(); return; }
        protectedRoute = route.name != Route.Name.Auth;
        sessionId = saved == null ? sessionStore().snapshot().sessionId : saved.getString("sessionId");
        if (protectedRoute) {
            sessionStore().addCleanup(ended);
            if (!currentSession()) { finish(); return; }
        }
        EdgeToEdge.enable(this);
        FrameLayout content = new FrameLayout(this);
        content.setId(R.id.identity_route_content);
        setContentView(content);
        ViewCompat.setOnApplyWindowInsetsListener(content, (view, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout() | WindowInsetsCompat.Type.ime());
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
        if (saved == null) {
            String screen = route.name == Route.Name.Auth ? "login" : route.name == Route.Name.People
                    ? "friends" : route.id.equals(sessionStore().userId()) ? "self" : "profile";
            String accountPage = getIntent().getStringExtra(ACCOUNT_PAGE);
            if (protectedRoute && ("privacy".equals(accountPage) || "password".equals(accountPage))) screen = accountPage;
            getSupportFragmentManager().beginTransaction().replace(content.getId(),
                    IdentityFragment.create(screen, route.id)).commit();
        }
    }

    private boolean currentSession() {
        com.example.androidmessageapp.core.contracts.SessionProvider.SessionState state = sessionStore().snapshot();
        return state.authenticated && sessionId != null && sessionId.equals(state.sessionId);
    }

    @Override protected void onResume() {
        super.onResume();
        if (host != null && protectedRoute && !currentSession()) finish();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        state.putString("sessionId", sessionId);
        super.onSaveInstanceState(state);
    }

    @Override protected void onDestroy() {
        if (host != null) sessionStore().removeCleanup(ended);
        super.onDestroy();
    }

    @Override public Api identityApi() { return host.identityApi(); }
    @Override public SessionStore sessionStore() { return host.sessionStore(); }
    @Override public Api.Task loadAvatar(String id, Api.Callback callback) { return avatars.loadAvatar(id, callback); }
    @Override public Api.Task uploadAvatar(Uri uri, Api.Callback callback) { return avatars.uploadAvatar(uri, callback); }
    @Override public void authenticated() { host.authenticated(); finish(); }
    @Override public void openChat(String id) { host.openChat(id); }
    @Override public void openSettings() { host.openSettings(); }
    @Override public void openProfile() { host.openProfile(); }
    @Override public void logout() { host.logout(); }
}
