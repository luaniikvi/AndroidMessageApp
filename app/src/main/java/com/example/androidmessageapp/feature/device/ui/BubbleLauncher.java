package com.example.androidmessageapp.feature.device.ui;

import android.Manifest;
import android.app.Dialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import androidx.appcompat.widget.PopupMenu;
import androidx.fragment.app.FragmentActivity;
import android.widget.Toast;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import com.example.androidmessageapp.R;
import com.example.androidmessageapp.feature.device.data.DeviceSettings;
import com.example.androidmessageapp.feature.device.platform.DeviceCoordinator;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

/** Retain the requested room across Android's permission and settings screens. */
public final class BubbleLauncher extends Fragment {
    public interface Host extends DeviceSettingsFragment.SettingsHost {
        DeviceCoordinator bubbleCoordinator();
    }

    private Dialog prompt;
    private boolean waiting;
    private DeviceCoordinator.BubbleResult explanation;
    private static final String TAG = "open_chat_bubble";
    private final ActivityResultLauncher<String> permission = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(), granted -> {
                if (!current()) return;
                waiting = false;
                host().devicePreferencesChanged();
                if (granted) post(true);
                else explain(DeviceCoordinator.BubbleResult.NOTIFICATIONS_BLOCKED);
            });
    private final ActivityResultLauncher<Intent> settings = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), result -> {
                if (!current()) return;
                waiting = false;
                host().devicePreferencesChanged();
                post(false);
            });

    public static void addTo(PopupMenu menu, FragmentActivity activity, String id, String title) {
        if (!(activity.getApplication() instanceof Host)) return;
        menu.getMenu().add(0, R.id.open_chat_bubble, 0, R.string.device_open_bubble)
                .setOnMenuItemClickListener(item -> {
                    open(activity.getSupportFragmentManager(), id, title);
                    return true;
                });
    }

    private static void open(FragmentManager manager, String id, String title) {
        if (manager.isStateSaved() || manager.findFragmentByTag(TAG) != null) return;
        BubbleLauncher launcher = new BubbleLauncher();
        Bundle args = new Bundle();
        args.putString("id", id);
        args.putString("title", title);
        launcher.setArguments(args);
        manager.beginTransaction().add(launcher, TAG).commitNow();
    }

    private Host host() { return (Host) requireActivity().getApplication(); }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        if (state != null) {
            waiting = state.getBoolean("waiting");
            if (waiting) return;
            String reason = state.getString("explanation");
            if (reason != null) {
                explain(DeviceCoordinator.BubbleResult.valueOf(reason));
                return;
            }
        }
        DeviceSettings prefs = new DeviceSettings(requireContext());
        if (prefs.enabled() && prefs.bubbles()) {
            requestPermission();
            return;
        }
        prompt = new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.device_bubbles).setMessage(R.string.device_bubble_enable)
                .setNegativeButton(android.R.string.cancel, (dialog, which) -> done())
                .setOnCancelListener(dialog -> done())
                .setPositiveButton(android.R.string.ok, (dialog, which) -> {
                    if (!current()) return;
                    prefs.set("notifications", true);
                    prefs.set("bubbles", true);
                    host().devicePreferencesChanged();
                    requestPermission();
                }).show();
    }

    private boolean current() {
        return isAdded() && !isRemoving() && !requireActivity().isFinishing();
    }

    private void requestPermission() {
        if (Build.VERSION.SDK_INT >= 33 && requireContext().checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            waiting = true;
            permission.launch(Manifest.permission.POST_NOTIFICATIONS);
        }
        else post(true);
    }

    private void post(boolean guide) {
        DeviceCoordinator device = host().bubbleCoordinator();
        String id = requireArguments().getString("id");
        DeviceCoordinator.BubbleResult result = device.openBubble(id, requireArguments().getString("title"));
        if (result == DeviceCoordinator.BubbleResult.POSTED) {
            // Android can accept a notification but leave it in the shade for selected-only mode.
            requireActivity().getWindow().getDecorView().postDelayed(() -> {
                if (!current()) return;
                if (device.isBubble(id)) done();
                else if (guide) explain(DeviceCoordinator.BubbleResult.BUBBLES_BLOCKED);
                else failed();
            }, 1200);
        } else if (guide && result != DeviceCoordinator.BubbleResult.FAILED) explain(result);
        else failed();
    }

    private void explain(DeviceCoordinator.BubbleResult reason) {
        explanation = reason;
        boolean bubbles = reason == DeviceCoordinator.BubbleResult.BUBBLES_BLOCKED;
        Intent intent = settingsIntent(requireContext(), bubbles);
        if (reason == DeviceCoordinator.BubbleResult.CHANNEL_BLOCKED) {
            intent.setAction(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_CHANNEL_ID, host().bubbleCoordinator().messageChannel());
        }
        prompt = new MaterialAlertDialogBuilder(requireContext()).setTitle(R.string.device_bubbles)
                .setMessage(bubbles ? R.string.device_bubble_hint : R.string.device_notification_hint)
                .setNegativeButton(android.R.string.cancel, (dialog, which) -> done())
                .setOnCancelListener(dialog -> done())
                .setPositiveButton(R.string.device_settings, (dialog, which) -> {
                    try { waiting = true; settings.launch(intent); }
                    catch (ActivityNotFoundException unavailable) { failed(); }
                }).show();
    }

    static Intent settingsIntent(Context context, boolean bubbles) {
        Intent intent = new Intent(bubbles ? Settings.ACTION_APP_NOTIFICATION_BUBBLE_SETTINGS
                : Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.getPackageName());
        if (bubbles && intent.resolveActivity(context.getPackageManager()) == null)
            intent.setAction(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
        return intent;
    }

    @Override public void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putBoolean("waiting", waiting);
        if (explanation != null) state.putString("explanation", explanation.name());
    }

    @Override public void onDestroy() {
        if (prompt != null) prompt.dismiss();
        super.onDestroy();
    }

    private void failed() {
        Toast.makeText(requireContext(), R.string.device_bubble_failed, Toast.LENGTH_LONG).show();
        done();
    }

    private void done() {
        if (isAdded()) getParentFragmentManager().beginTransaction().remove(this).commitAllowingStateLoss();
    }
}
