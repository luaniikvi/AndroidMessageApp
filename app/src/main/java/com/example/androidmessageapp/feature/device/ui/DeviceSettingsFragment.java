package com.example.androidmessageapp.feature.device.ui;

import com.example.androidmessageapp.feature.device.data.DeviceSettings;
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

public final class DeviceSettingsFragment
extends Fragment {
    private DeviceSettingsBinding b;
    private final ActivityResultLauncher<String> permission = this.registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
        updatePermission();
        if (this.getApplicationHost() instanceof SettingsHost) {
            ((SettingsHost)this.getApplicationHost()).devicePreferencesChanged();
        }
    });

    private Object getApplicationHost() {
        return this.requireActivity().getApplication();
    }

    public View onCreateView(LayoutInflater inflater, ViewGroup container, Bundle state) {
        this.b = DeviceSettingsBinding.inflate(inflater, container, false);
        return this.b.getRoot();
    }

    public void onViewCreated(View view, Bundle state) {
        b.settingsToolbar.setNavigationOnClickListener(v -> requireActivity().getOnBackPressedDispatcher().onBackPressed());
        DeviceSettings settings = new DeviceSettings(this.requireContext());
        this.b.notifications.setChecked(settings.enabled());
        this.b.bubbles.setChecked(settings.bubbles());
        this.b.sound.setChecked(settings.sound());
        this.b.notifications.setOnCheckedChangeListener((v, on) -> {
            settings.set("notifications", on);
            this.changed();
        });
        this.b.bubbles.setOnCheckedChangeListener((v, on) -> {
            settings.set("bubbles", on);
            this.changed();
        });
        this.b.sound.setOnCheckedChangeListener((v, on) -> {
            settings.set("sound", on);
            this.changed();
        });
        this.b.themes.check(settings.theme() == 1 ? R.id.light : (settings.theme() == 2 ? R.id.dark : R.id.system));
        this.b.themes.setOnCheckedChangeListener((group, id2) -> {
            int mode = id2 == R.id.light ? 1 : (id2 == R.id.dark ? 2 : -1);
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
        this.b.closeBubbles.setOnClickListener(v -> {
            if (this.getApplicationHost() instanceof SettingsHost) {
                ((SettingsHost)this.getApplicationHost()).closeBubbles();
            }
        });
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

