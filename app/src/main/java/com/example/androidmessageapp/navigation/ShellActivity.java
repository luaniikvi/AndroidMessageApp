package com.example.androidmessageapp.navigation;

import com.example.androidmessageapp.R;
import com.example.androidmessageapp.di.ProductionBootstrap;
import com.example.androidmessageapp.di.ShellBootstrap;
import com.example.androidmessageapp.di.StartupHost;
import com.example.androidmessageapp.feature.calls.CallsHost;
import com.example.androidmessageapp.feature.calls.CallsRuntime;
import com.example.androidmessageapp.feature.calls.ui.CallHistoryTab;
import com.example.androidmessageapp.feature.conversations.ConversationsHost;
import com.example.androidmessageapp.feature.conversations.ConversationsRuntime;
import com.example.androidmessageapp.feature.conversations.ui.ConversationsTab;
import com.example.androidmessageapp.feature.device.ui.DeviceSettingsFragment;
import com.example.androidmessageapp.feature.identity.AvatarHost;
import com.example.androidmessageapp.feature.identity.IdentityHost;
import com.example.androidmessageapp.feature.identity.ui.IdentityFragment;
import com.example.androidmessageapp.feature.identity.ui.SignInPermissions;
import androidx.activity.result.contract.ActivityResultContracts;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;
import androidx.activity.EdgeToEdge;
import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.fragment.app.FragmentTransaction;
import androidx.lifecycle.Lifecycle;
import com.example.androidmessageapp.core.contracts.Route;
import com.example.androidmessageapp.core.network.Api;
import com.example.androidmessageapp.core.network.SessionStore;
import com.example.androidmessageapp.core.ui.Ui;
import com.example.androidmessageapp.databinding.SocialListScreenBinding;

/**
 * Launcher and the app's only top-level screen. It opens straight into the conversation list and
 * keeps four frosted destinations (conversations, call history, friends, settings) inside one
 * Activity, so switching tabs never re-authenticates, re-subscribes or flashes a splash screen.
 * The previous design put a welcome page in front of the list and launched every destination as a
 * separate Activity, which is what hid the conversations on launch.
 *
 * Friends and settings are hosted as fragments in {@code shell_tab_pages}; the Activity itself
 * supplies their identity/avatar ports so those screens never need a second Activity.
 */
public final class ShellActivity extends AppCompatActivity
        implements IdentityHost, AvatarHost, DeviceSettingsFragment.SettingsHost {
    private static final int NAVIGATION_CLEARANCE_DP = 88;
    private static final String KEY_TAB = "shell_tab";
    private static final String KEY_PAGE_SESSION = "shell_page_session";
    private static final String ROUTE = "social_shell_route";
    private static final String PAGES = "shell_tab_pages";
    private static final String LOGIN_PAGE = "shell_login";
    private static final String FRIENDS_PAGE = "shell_friends";
    private static final String SETTINGS_PAGE = "shell_settings";

    /** Order of the bottom navigation; the index survives recreation. */
    private enum Tab { CONVERSATIONS, CALLS, FRIENDS, SETTINGS }

    private Route placeholder;
    private StartupHost startupHost;
    private ShellBootstrap bootstrap;
    private Tab tab = Tab.CONVERSATIONS;

    private FrameLayout content;
    private FrameLayout pages;
    private View welcome;
    private boolean keyboardVisible;
    private boolean sideNavigation;
    private boolean iconsInitialized;
    private boolean peopleSearch;
    private boolean signedIn;
    private Tab renderedTab;
    private String restoredPageSession;
    private final androidx.activity.result.ActivityResultLauncher<String[]> firstPermissions = registerForActivityResult(
            new ActivityResultContracts.RequestMultiplePermissions(), result -> { });
    private ConversationsTab conversations;
    private CallHistoryTab calls;

    public static Intent placeholder(Context context, Route route) {
        return new Intent(context, ShellActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(ROUTE, route.name.name()).putExtra("id", route.id).putExtra("mode", route.mode);
    }

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.social_tab_screen);
        sideNavigation = findViewById(R.id.glass_backdrop) == null;
        content = findViewById(R.id.shell_tab_content);
        pages = findViewById(R.id.shell_tab_pages);
        welcome = findViewById(R.id.shell_tab_welcome);
        View root = findViewById(R.id.shell_tab_root);
        ViewCompat.setOnApplyWindowInsetsListener(root, (view, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            view.setPadding(bars.left, bars.top, bars.right, 0);
            int ime = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom;
            keyboardVisible = insets.isVisible(WindowInsetsCompat.Type.ime());
            View overlay = findViewById(R.id.glass_bar_scrim);
            int spacing = getResources().getDimensionPixelSize(R.dimen.social_space_4);
            overlay.setPadding(overlay.getPaddingLeft(), overlay.getPaddingTop(), overlay.getPaddingRight(),
                    bars.bottom + spacing);
            int bottom = keyboardVisible ? Math.max(ime, bars.bottom) : bars.bottom;
            content.setPadding(0, 0, 0, bottom);
            pages.setPadding(0, 0, 0, bottom);
            welcome.setPadding(0, 0, 0, bottom);
            updateNavigation();
            return insets;
        });
        String name = getIntent().getStringExtra(ROUTE);
        if (name != null) {
            try { placeholder = new Route(Route.Name.valueOf(name), getIntent().getStringExtra("id"), getIntent().getStringExtra("mode")); }
            catch (RuntimeException invalid) { finish(); return; }
        }
        findViewById(R.id.glass_tab_conversations).setOnClickListener(v -> select(Tab.CONVERSATIONS));
        findViewById(R.id.glass_tab_calls).setOnClickListener(v -> select(Tab.CALLS));
        findViewById(R.id.glass_tab_people).setOnClickListener(v -> select(Tab.FRIENDS));
        findViewById(R.id.glass_tab_settings).setOnClickListener(v -> select(Tab.SETTINGS));
        findViewById(R.id.shell_welcome_auth).setOnClickListener(v -> openAuth());
        findViewById(R.id.shell_welcome_retry).setOnClickListener(v -> retryStartup());
        if (savedInstanceState != null) {
            restoredPageSession = savedInstanceState.getString(KEY_PAGE_SESSION);
            try { tab = Tab.valueOf(savedInstanceState.getString(KEY_TAB, Tab.CONVERSATIONS.name())); }
            catch (RuntimeException ignored) { tab = Tab.CONVERSATIONS; }
        }
        // The conversation list is the home destination; a fresh launch lands on it directly, while
        // a recreation keeps whichever tab the user was on.
        markSelected();
        if (placeholder != null) renderPlaceholder();
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() {
                // An embedded page (profile, privacy, password) closes before the tab does.
                FragmentManager manager = getSupportFragmentManager();
                if (manager.getBackStackEntryCount() > 0) { manager.popBackStack(); return; }
                if (tab != Tab.CONVERSATIONS) { select(Tab.CONVERSATIONS); return; }
                setEnabled(false);
                getOnBackPressedDispatcher().onBackPressed();
            }
        });
    }

    @Override protected void onSaveInstanceState(@NonNull Bundle state) {
        super.onSaveInstanceState(state);
        state.putString(KEY_TAB, tab.name());
        if (signedIn && getSupportFragmentManager().findFragmentById(R.id.shell_tab_pages) != null) {
            state.putString(KEY_PAGE_SESSION, sessionStore().snapshot().sessionId);
        }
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
        if (state == ProductionBootstrap.State.READY) { bindShell(); return; }
        if (bootstrap != null) { bootstrap.state().removeObservers(this); bootstrap.logoutState().removeObservers(this); }
        bootstrap = null;
        if (state == ProductionBootstrap.State.ANONYMOUS && getApplication() instanceof IdentityHost) {
            showLogin();
            return;
        }
        clear();
        renderWelcome(state);
    }

    /** Keep login, registration and recovery in the launcher until a session is available. */
    private void showLogin() {
        signedIn = false;
        tab = Tab.CONVERSATIONS;
        markSelected();
        updateNavigation();
        Ui.visible(welcome, false);
        FragmentManager manager = getSupportFragmentManager();
        // IdentityFragment retains this tag when navigating to registration and recovery.
        // Do not pop that stack when the app resumes or the phone rotates.
        if (manager.findFragmentByTag(LOGIN_PAGE) == null && !manager.isStateSaved()) {
            clear();
            manager.beginTransaction().replace(R.id.shell_tab_pages,
                    IdentityFragment.create("login", null), LOGIN_PAGE).commitNow();
        }
        Ui.visible(content, false);
        Ui.visible(pages, true);
    }

    private void render(ShellBootstrap.State state) {
        renderWelcome(state);
        if (!signedIn) { clear(); return; }
        if (renderedTab == tab) return;
        FragmentManager manager = getSupportFragmentManager();
        boolean sameSession = restoredPageSession != null && restoredPageSession.equals(sessionStore().snapshot().sessionId);
        if (sameSession && manager.findFragmentById(R.id.shell_tab_pages) != null
                && (tab == Tab.SETTINGS || tab == Tab.FRIENDS)) {
            renderedTab = tab;
            restoredPageSession = null;
            Ui.visible(content, false);
            Ui.visible(pages, true);
            updateNavigation();
        } else {
            if (!sameSession) clearPage();
            select(tab);
        }
    }

    private void renderWelcome(Object state) {
        boolean ready = state == ShellBootstrap.State.READY;
        boolean restoring = state == ProductionBootstrap.State.RESTORING || state == null
                || state == ShellBootstrap.State.NEEDS_SESSION && bootstrap == null && startupHost == null;
        boolean anonymous = state == ProductionBootstrap.State.ANONYMOUS
                || state == ShellBootstrap.State.NEEDS_SESSION && !restoring;
        boolean failed = state == ProductionBootstrap.State.FAILED
                || state == ShellBootstrap.State.INTEGRATION_UNAVAILABLE;
        ShellBootstrap.LogoutState logout = bootstrap == null
                ? ShellBootstrap.LogoutState.IDLE : bootstrap.logoutState().getValue();
        boolean loggingOut = logout == ShellBootstrap.LogoutState.PENDING;
        boolean logoutFailed = logout == ShellBootstrap.LogoutState.FAILED;
        TextView status = welcome.findViewById(R.id.shell_welcome_status);
        if (loggingOut) status.setText(R.string.social_shell_logout_pending);
        else if (logoutFailed) status.setText(R.string.social_shell_logout_failed);
        else if (ready) status.setText(R.string.social_shell_ready);
        else if (anonymous) status.setText(R.string.social_shell_needs_session);
        else if (failed) status.setText(state == ProductionBootstrap.State.FAILED
                ? R.string.social_shell_startup_failed : R.string.social_shell_integration_unavailable);
        else status.setText(R.string.social_shell_restoring);
        ((TextView) welcome.findViewById(R.id.shell_welcome_heading)).setText(
                ready ? R.string.social_shell_signed_in : R.string.social_shell_welcome);
        Ui.visible(welcome.findViewById(R.id.shell_welcome_auth), anonymous);
        if (anonymous) {
            String[] missing = SignInPermissions.firstRequest(this);
            if (missing.length > 0) firstPermissions.launch(missing);
        }
        Ui.visible(welcome.findViewById(R.id.shell_welcome_retry), failed || logoutFailed);
        Ui.visible(welcome, !ready && !restoring || failed || loggingOut || logoutFailed);
        SessionStore sessions = sessionStore();
        signedIn = ready && !loggingOut && !logoutFailed && sessions != null && sessions.snapshot().authenticated;
        updateNavigation();
    }

    private void updateNavigation() {
        View bar = findViewById(R.id.glass_bar_scrim);
        boolean visible = signedIn && placeholder == null && (sideNavigation || !keyboardVisible);
        Ui.visible(bar, visible);
        if (sideNavigation) {
            int width = visible ? bar.getLayoutParams().width : 0;
            reserveNavigation(content, width);
            reserveNavigation(pages, width);
            return;
        }
        GlassNavigationBackground backdrop = findViewById(R.id.glass_backdrop);
        backdrop.sample(tab == Tab.FRIENDS || tab == Tab.SETTINGS ? pages : content);
    }

    private static void reserveNavigation(View view, int width) {
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) view.getLayoutParams();
        if (params.getMarginStart() == width) return;
        params.setMarginStart(width);
        view.setLayoutParams(params);
    }

    /** Swap the active destination while keeping the navigation bar mounted. */
    private void select(Tab next) {
        if (next == renderedTab && !peopleSearch && signedIn
                && getSupportFragmentManager().getBackStackEntryCount() == 0) return;
        tab = next;
        markSelected();
        if (placeholder != null) { clear(); renderPlaceholder(); return; }
        ShellBootstrap latest = ShellBootstrap.current();
        if (!signedIn || latest == null || latest.state().getValue() != ShellBootstrap.State.READY) {
            clear();
            renderWelcome(latest == null ? null : latest.state().getValue());
            return;
        }
        FragmentManager manager = getSupportFragmentManager();
        if (!manager.isStateSaved() && manager.getBackStackEntryCount() > 0)
            manager.popBackStackImmediate(null, FragmentManager.POP_BACK_STACK_INCLUSIVE);
        if (conversations != null && renderedTab == Tab.CONVERSATIONS) conversations.setActive(false);
        if (calls != null && renderedTab == Tab.CALLS) calls.setActive(false);
        content.removeAllViews();
        Ui.visible(content, true);
        restoredPageSession = null;
        if (next != Tab.FRIENDS && next != Tab.SETTINGS) showPage(null);
        if (!build(next)) renderUnavailable(); else Ui.visible(welcome, false);
        renderedTab = next;
        updateNavigation();
    }

    private void prepareList() {
        addOverlayClearance(content.findViewById(R.id.list));
        keepAboveNavigation(content.findViewById(R.id.action));
        keepAboveNavigation(content.findViewById(R.id.retry));
    }

    public static void addOverlayClearance(View scroll) {
        if (scroll == null || scroll.getResources().getConfiguration().orientation
                == android.content.res.Configuration.ORIENTATION_LANDSCAPE) return;
        int bottom = overlayClearance(scroll);
        scroll.setPadding(scroll.getPaddingLeft(), scroll.getPaddingTop(), scroll.getPaddingRight(), bottom);
        if (scroll instanceof ViewGroup) ((ViewGroup) scroll).setClipToPadding(false);
    }

    private static int overlayClearance(View view) {
        return Math.round(NAVIGATION_CLEARANCE_DP * view.getResources().getDisplayMetrics().density);
    }

    private void keepAboveNavigation(View control) {
        if (control == null || sideNavigation) return;
        ViewGroup.MarginLayoutParams params = (ViewGroup.MarginLayoutParams) control.getLayoutParams();
        params.bottomMargin += overlayClearance(control);
        control.setLayoutParams(params);
    }

    public void openPeopleSearch() {
        if (!signedIn) return;
        peopleSearch = true;
        try { select(Tab.FRIENDS); }
        finally { peopleSearch = false; }
    }

    /** A tab without a live graph shows a short note instead of an empty frame. */
    private void renderUnavailable() {
        Ui.visible(welcome, false);
        SocialListScreenBinding binding = SocialListScreenBinding.inflate(getLayoutInflater(), content, true);
        binding.toolbar.setTitle(title(tab == Tab.CALLS ? Route.Name.CallHistory : Route.Name.Conversations));
        binding.toolbar.setNavigationIcon(null);
        Ui.visible(binding.searchBox, false);
        Ui.visible(binding.empty, true);
        binding.empty.setText(R.string.social_shell_entry_unavailable);
    }

    /** @return false when the destination's graph is unavailable and nothing could be shown. */
    private boolean build(Tab next) {
        switch (next) {
            case CONVERSATIONS: {
                ConversationsHost graph = ConversationsRuntime.current();
                if (graph == null || graph.isClosed()) return false;
                if (conversations == null) {
                    conversations = new ConversationsTab(this, graph, content);
                    prepareList();
                } else {
                    content.addView(conversations.root());
                    conversations.setActive(true);
                }
                return true;
            }
            case CALLS: {
                CallsHost graph = CallsRuntime.current();
                if (graph == null || graph.isClosed()) return false;
                if (calls == null) {
                    calls = new CallHistoryTab(this, graph, content);
                    prepareList();
                } else {
                    content.addView(calls.root());
                    calls.setActive(true);
                }
                return true;
            }
            case FRIENDS:
            case SETTINGS:
                showPage(next);
                return true;
            default: return false;
        }
    }

    /** Keep only the two root pages warm. Nested account pages still use the back stack. */
    private void showPage(Tab next) {
        Ui.visible(content, next == null);
        Ui.visible(pages, next != null);
        FragmentManager manager = getSupportFragmentManager();
        FragmentTransaction transaction = manager.beginTransaction().setReorderingAllowed(true);
        String tag = next == Tab.FRIENDS ? FRIENDS_PAGE : SETTINGS_PAGE;
        Fragment destination = next == null ? null : manager.findFragmentByTag(tag);
        for (Fragment page : manager.getFragments()) {
            if (page.getId() != R.id.shell_tab_pages || page.isHidden() || page == destination) continue;
            transaction.hide(page).setMaxLifecycle(page, Lifecycle.State.STARTED);
        }
        if (next != null) {
            if (destination != null && next == Tab.FRIENDS && peopleSearch) {
                transaction.remove(destination);
                destination = null;
            }
            if (destination == null) {
                destination = next == Tab.SETTINGS ? DeviceSettingsFragment.embedded()
                        : peopleSearch ? IdentityFragment.embeddedPeopleSearch() : IdentityFragment.embedded("friends", null);
                transaction.add(R.id.shell_tab_pages, destination, tag);
            } else if (destination.isHidden()) {
                transaction.show(destination).setMaxLifecycle(destination, Lifecycle.State.RESUMED);
            }
        }
        if (!transaction.isEmpty()) transaction.commitNowAllowingStateLoss();
    }

    private void markSelected() {
        for (Tab value : Tab.values()) {
            int id = value == Tab.CONVERSATIONS ? R.id.glass_tab_conversations
                    : value == Tab.CALLS ? R.id.glass_tab_calls
                    : value == Tab.FRIENDS ? R.id.glass_tab_people : R.id.glass_tab_settings;
            setSelected(id, value == tab);
        }
        iconsInitialized = true;
    }

    private void setSelected(int id, boolean selected) {
        FrameLayout button = findViewById(id);
        if (button.isSelected() == selected && iconsInitialized) return;
        button.setSelected(selected);
        View icon = button.getChildAt(0);
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) icon.getLayoutParams();
        float density = getResources().getDisplayMetrics().density;
        params.width = params.height = Math.round((selected ? 40 : 22) * density);
        icon.setLayoutParams(params);
        icon.setTranslationY(sideNavigation ? 0 : (selected ? -31 : 2) * density);
        ((android.widget.ImageView) icon).setColorFilter(getColor(
                selected ? R.color.messy_glass_icon_selected : R.color.messy_glass_icon));
        icon.setElevation(0);
        int padding = selected ? Math.round(10 * density) : 0;
        icon.setPadding(padding, padding, padding, padding);
        // Keep the active glass highlight tightly around its icon, above the moving lens.
        icon.setBackgroundResource(selected ? R.drawable.messy_navigation_selected_glass : 0);
        if (selected && !sideNavigation) {
            ((GlassNavigationBackground) findViewById(R.id.glass_backdrop)).select(button, icon);
        }
    }

    /** Release all retained destinations at the session boundary. */
    private void clear() {
        renderedTab = null;
        restoredPageSession = null;
        if (conversations != null) { conversations.close(); conversations = null; }
        if (calls != null) { calls.close(); calls = null; }
        clearPage();
        content.removeAllViews();
        Ui.visible(content, true);
    }

    /** Remove nested screens and both root pages before a different account can render. */
    private void clearPage() {
        FragmentManager manager = getSupportFragmentManager();
        // FragmentManager owns restoration; touching it after onSaveInstanceState would throw.
        if (manager.isStateSaved()) return;
        if (manager.getBackStackEntryCount() > 0)
            manager.popBackStackImmediate(null, FragmentManager.POP_BACK_STACK_INCLUSIVE);
        FragmentTransaction removal = manager.beginTransaction();
        for (Fragment page : manager.getFragments()) {
            if (page.getId() == R.id.shell_tab_pages) removal.remove(page);
        }
        if (!removal.isEmpty()) removal.commitNowAllowingStateLoss();
        Ui.visible(pages, false);
    }

    private void openAuth() {
        if (placeholder != null) return;
        if (startupHost != null
                && startupHost.startup().state().getValue() == ProductionBootstrap.State.ANONYMOUS) {
            startupHost.openAuthentication();
            return;
        }
        ShellBootstrap latest = ShellBootstrap.current();
        if (latest != null) latest.navigator().open(Route.of(Route.Name.Auth, null));
        else if (startupHost != null) startupHost.openAuthentication();
    }

    private void retryStartup() {
        ShellBootstrap latest = ShellBootstrap.current();
        if (latest != null && latest.logoutState().getValue() == ShellBootstrap.LogoutState.FAILED) {
            latest.retryLogout();
            return;
        }
        if (startupHost != null
                && startupHost.startup().state().getValue() == ProductionBootstrap.State.FAILED) {
            startupHost.startup().retry();
            return;
        }
        if (latest != null) latest.retryIntegration();
    }

    /** Deep link to a destination that is not one of the four tabs yet. */
    private void renderPlaceholder() {
        SocialListScreenBinding binding = SocialListScreenBinding.inflate(getLayoutInflater(), content, true);
        binding.toolbar.setTitle(title(placeholder.name));
        binding.toolbar.setNavigationIcon(R.drawable.social_ic_back);
        binding.toolbar.setNavigationContentDescription(R.string.social_back);
        binding.toolbar.setNavigationOnClickListener(v -> finish());
        Ui.visible(binding.searchBox, false);
        Ui.visible(binding.empty, true);
        binding.empty.setText(R.string.social_shell_entry_unavailable);
        Ui.visible(welcome, false);
    }

    private static int title(Route.Name name) {
        switch (name) {
            case Auth: return R.string.social_shell_auth;
            case Profile: return R.string.social_shell_profile;
            case People: return R.string.social_shell_people;
            case Settings: return R.string.social_shell_settings;
            case CallHistory: return R.string.social_tab_calls;
            case Chat: return R.string.social_shell_chat;
            default: return R.string.social_shell_title;
        }
    }

    // ---- Ports for the embedded identity/settings pages -------------------------------------
    // These delegate to the Application, which owns the credentials, HTTP and device scope, so a
    // tab page never needs its own Activity to reach them.

    @Override public Api identityApi() {
        return getApplication() instanceof IdentityHost ? ((IdentityHost) getApplication()).identityApi() : null;
    }

    @Override public SessionStore sessionStore() {
        return getApplication() instanceof IdentityHost ? ((IdentityHost) getApplication()).sessionStore() : null;
    }

    @Override public Api.Task loadAvatar(String id, Api.Callback callback) {
        return getApplication() instanceof AvatarHost
                ? ((AvatarHost) getApplication()).loadAvatar(id, callback) : null;
    }

    @Override public Api.Task uploadAvatar(Uri uri, Api.Callback callback) {
        return getApplication() instanceof AvatarHost
                ? ((AvatarHost) getApplication()).uploadAvatar(uri, callback) : null;
    }

    @Override public void authenticated() {
        if (getApplication() instanceof IdentityHost) ((IdentityHost) getApplication()).authenticated();
        else select(Tab.CONVERSATIONS);
    }

    @Override public void openChat(String id) {
        if (getApplication() instanceof IdentityHost) ((IdentityHost) getApplication()).openChat(id);
    }

    /** Profile is a page inside this tab now, so Settings Ã¢â€ â€™ HÃ¡Â»â€œ sÃ†Â¡ opens it in place. */
    @Override public void openSettings() { select(Tab.SETTINGS); }

    /**
     * "HÃ¡Â»â€œ sÃ†Â¡ cÃ¡Â»Â§a tÃƒÂ´i" opens on top of the Settings tab instead of a new Activity, so the glass bar
     * and the loaded session both stay in place. Back returns to the settings list.
     */
    @Override public void openProfile() {
        SessionStore sessions = sessionStore();
        String userId = sessions == null ? null : sessions.userId();
        if (userId == null) { select(Tab.SETTINGS); return; }
        if (tab != Tab.SETTINGS) select(Tab.SETTINGS);
        getSupportFragmentManager().beginTransaction()
                .replace(R.id.shell_tab_pages, IdentityFragment.embedded("self", userId), PAGES)
                .addToBackStack(null)
                .commitAllowingStateLoss();
    }

    @Override public void logout() {
        if (getApplication() instanceof IdentityHost) { ((IdentityHost) getApplication()).logout(); return; }
        ShellBootstrap latest = ShellBootstrap.current();
        if (latest != null) latest.logout();
    }

    @Override public void themeChanged(int mode) {
        if (getApplication() instanceof DeviceSettingsFragment.SettingsHost)
            ((DeviceSettingsFragment.SettingsHost) getApplication()).themeChanged(mode);
    }

    @Override public void devicePreferencesChanged() {
        if (getApplication() instanceof DeviceSettingsFragment.SettingsHost)
            ((DeviceSettingsFragment.SettingsHost) getApplication()).devicePreferencesChanged();
    }

    @Override public void closeBubbles() {
        if (getApplication() instanceof DeviceSettingsFragment.SettingsHost)
            ((DeviceSettingsFragment.SettingsHost) getApplication()).closeBubbles();
    }

    @Override protected void onDestroy() {
        if (conversations != null) conversations.close();
        if (calls != null) calls.close();
        super.onDestroy();
    }
}
