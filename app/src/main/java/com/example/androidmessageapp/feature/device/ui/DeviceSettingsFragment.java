package com.example.androidmessageapp.feature.device.ui;

import com.example.androidmessageapp.feature.device.data.DeviceSettings;
import com.example.androidmessageapp.feature.identity.IdentityHost;
import com.example.androidmessageapp.R;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContract;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.fragment.app.Fragment;
import com.example.androidmessageapp.databinding.DeviceSettingsBinding;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

public final class DeviceSettingsFragment
extends Fragment {
    /** The Settings tab hosts this page in place; the host decides how "profile" opens. */
    public interface AccountHost {
        void openProfile();
    }

    private static final String ARG_EMBEDDED = "device_settings.embedded";
    private DeviceSettingsBinding b;
    private Integer themeScrollY;

    /** Inside the tab the bar owns navigation, so the toolbar drops its own back arrow. */
    public static DeviceSettingsFragment embedded() {
        DeviceSettingsFragment f = new DeviceSettingsFragment();
        Bundle args = new Bundle();
        args.putBoolean(ARG_EMBEDDED, true);
        f.setArguments(args);
        return f;
    }

    private boolean isEmbedded() {
        return getArguments() != null && getArguments().getBoolean(ARG_EMBEDDED, false);
    }

    private final ActivityResultLauncher<String> permission = this.registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
        updatePermission();
        if (this.getApplicationHost() instanceof SettingsHost) {
            ((SettingsHost)this.getApplicationHost()).devicePreferencesChanged();
        }
    });

    private void openAccountPage(String page) {
        if (isEmbedded() && !getParentFragmentManager().isStateSaved()) {
            getParentFragmentManager().beginTransaction().replace(getId(),
                    com.example.androidmessageapp.feature.identity.ui.IdentityFragment.embedded(page, null), getTag())
                    .addToBackStack(null).commit();
        } else if (!isEmbedded()) {
            startActivity(com.example.androidmessageapp.feature.identity.IdentityRouteActivity.accountSettings(requireContext(), page));
        }
    }

    private Object getApplicationHost() {
        return this.requireActivity().getApplication();
    }

    public View onCreateView(LayoutInflater inflater, ViewGroup container, Bundle state) {
        this.b = DeviceSettingsBinding.inflate(inflater, container, false);
        return this.b.getRoot();
    }

    public void onViewCreated(View view, Bundle state) {
        if (isEmbedded()) {
            b.settingsToolbar.setNavigationIcon(null);
            com.example.androidmessageapp.navigation.ShellActivity.addOverlayClearance(b.settingsScroll);
        }
        else b.settingsToolbar.setNavigationOnClickListener(v -> requireActivity().getOnBackPressedDispatcher().onBackPressed());
        if (state != null && state.containsKey("themeScrollY")) themeScrollY = state.getInt("themeScrollY");
        DeviceSettings settings = new DeviceSettings(this.requireContext());
        this.b.notifications.setChecked(settings.enabled());
        this.b.bubbles.setChecked(settings.bubbles());
        this.b.sound.setChecked(settings.sound());
        this.b.notifications.setOnCheckedChangeListener((v, on) -> {
            settings.set("notifications", on);
            b.bubbles.setEnabled(on);
            this.changed();
        });
        b.bubbles.setEnabled(settings.enabled());
        this.b.bubbles.setOnCheckedChangeListener((v, on) -> {
            settings.set("bubbles", on);
            if (on && Build.VERSION.SDK_INT >= 33 && requireContext().checkSelfPermission(
                    android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED)
                permission.launch(android.Manifest.permission.POST_NOTIFICATIONS);
            this.changed();
        });
        this.b.sound.setOnCheckedChangeListener((v, on) -> {
            settings.set("sound", on);
            this.changed();
        });
        this.b.themes.check(settings.theme() == 1 ? R.id.light : (settings.theme() == 2 ? R.id.dark : R.id.system));
        this.b.themes.setOnCheckedChangeListener((group, id2) -> {
            int mode = id2 == R.id.light ? 1 : (id2 == R.id.dark ? 2 : -1);
            if (mode == settings.theme()) return;
            themeScrollY = b.settingsScroll.getScrollY();
            settings.theme(mode);
            ((SettingsHost)this.getApplicationHost()).themeChanged(mode);
        });
        updatePermission();
        this.b.permission.setOnClickListener(v -> {
            if (Build.VERSION.SDK_INT >= 33) {
                this.permission.launch("android.permission.POST_NOTIFICATIONS");
            }
        });
        this.b.channels.setOnClickListener(v -> this.startActivity(new Intent("android.settings.APP_NOTIFICATION_SETTINGS").putExtra("android.provider.extra.APP_PACKAGE", this.requireContext().getPackageName())));
        b.fullScreenCalls.setOnClickListener(v -> {
            if (Build.VERSION.SDK_INT < 34) return;
            Intent intent = new Intent(android.provider.Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT,
                    android.net.Uri.parse("package:" + requireContext().getPackageName()));
            try { startActivity(intent); }
            catch (android.content.ActivityNotFoundException missing) { b.channels.performClick(); }
        });
        b.bubbleSettings.setOnClickListener(v -> startActivity(BubbleLauncher.settingsIntent(requireContext(), true)));
        this.b.closeBubbles.setOnClickListener(v -> {
            if (this.getApplicationHost() instanceof SettingsHost) {
                ((SettingsHost)this.getApplicationHost()).closeBubbles();
            }
        });
        // "Hồ sơ của tôi" lives here now instead of on the launch page.
        this.b.accountProfile.setOnClickListener(v -> {
            // Prefer the hosting Activity: inside the tab it opens the profile in place, while the
            // standalone settings Activity falls back to the Application's navigation.
            Object host = requireActivity() instanceof AccountHost || requireActivity() instanceof IdentityHost
                    ? requireActivity() : getApplicationHost();
            if (host instanceof AccountHost) ((AccountHost) host).openProfile();
            else if (host instanceof IdentityHost) ((IdentityHost) host).openProfile();
        });
        b.accountPrivacy.setOnClickListener(v -> openAccountPage("privacy"));
        b.accountPassword.setOnClickListener(v -> openAccountPage("password"));
        this.b.accountLogout.setOnClickListener(v -> new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.id_logout).setMessage(R.string.id_sign_out_confirm)
                .setNegativeButton(R.string.id_close, null)
                .setPositiveButton(R.string.id_logout, (dialog, which) -> {
                    Object host = requireActivity() instanceof IdentityHost ? requireActivity() : getApplicationHost();
                    if (host instanceof IdentityHost) ((IdentityHost) host).logout();
                }).show());
    }

    @Override public void onViewStateRestored(Bundle state) {
        super.onViewStateRestored(state);
        if (themeScrollY == null) return;
        int offset = themeScrollY;
        themeScrollY = null;
        b.settingsScroll.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override public void onLayoutChange(View view, int left, int top, int right, int bottom,
                    int oldLeft, int oldTop, int oldRight, int oldBottom) {
                view.removeOnLayoutChangeListener(this);
                view.scrollTo(0, offset);
            }
        });
    }

    @Override public void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        if (b != null) state.putInt("themeScrollY", themeScrollY == null ? b.settingsScroll.getScrollY() : themeScrollY);
    }

    @Override public void onResume() {
        super.onResume();
        updatePermission();
    }

    private void updatePermission() {
        if (b == null) return;
        boolean ask = Build.VERSION.SDK_INT >= 33 && requireContext().checkSelfPermission(
                android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED;
        b.permission.setVisibility(ask ? View.VISIBLE : View.GONE);
        boolean needsFullScreen = Build.VERSION.SDK_INT >= 34 && !requireContext()
                .getSystemService(android.app.NotificationManager.class).canUseFullScreenIntent();
        b.fullScreenCalls.setVisibility(needsFullScreen ? View.VISIBLE : View.GONE);
        b.permissionHint.setVisibility(ask ? View.VISIBLE : View.GONE);
    }

    private void changed() {
        if (this.getApplicationHost() instanceof SettingsHost) {
            ((SettingsHost)this.getApplicationHost()).devicePreferencesChanged();
        }
    }

    public void onDestroyView() {
        this.b = null;
        super.onDestroyView();
    }

    public static interface SettingsHost {
        public void devicePreferencesChanged();

        public void closeBubbles();

        void themeChanged(int mode);
    }
}

