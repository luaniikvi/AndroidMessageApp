package com.example.androidmessageapp.feature.device.ui;

import com.example.androidmessageapp.feature.device.DeviceHost;
import com.example.androidmessageapp.R;
import android.os.Bundle;
import android.widget.FrameLayout;
import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import com.example.androidmessageapp.core.contracts.SessionProvider;

/** Hosts settings with the Application's device preferences and current session. */
public final class DeviceSettingsActivity extends AppCompatActivity {
    private DeviceHost host;
    private String sessionId;
    private final Runnable ended = () -> runOnUiThread(this::finish);

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        if (!(getApplication() instanceof DeviceHost)
                || !(getApplication() instanceof DeviceSettingsFragment.SettingsHost))
            throw new IllegalStateException("Application must supply device settings dependencies");
        host = (DeviceHost) getApplication();
        sessionId = saved == null ? host.sessionStore().snapshot().sessionId : saved.getString("sessionId");
        host.sessionStore().addCleanup(ended);
        if (!currentSession()) { finish(); return; }
        EdgeToEdge.enable(this);
        FrameLayout content = new FrameLayout(this);
        content.setId(R.id.device_settings_content);
        setContentView(content);
        ViewCompat.setOnApplyWindowInsetsListener(content, (view, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
        if (saved == null) getSupportFragmentManager().beginTransaction()
                .replace(content.getId(), new DeviceSettingsFragment()).commit();
    }

    private boolean currentSession() {
        SessionProvider.SessionState state = host.sessionStore().snapshot();
        return state.authenticated && sessionId != null && sessionId.equals(state.sessionId);
    }

    @Override protected void onResume() {
        super.onResume();
        if (host != null && !currentSession()) finish();
    }

    @Override protected void onSaveInstanceState(Bundle saved) {
        saved.putString("sessionId", sessionId);
        super.onSaveInstanceState(saved);
    }

    @Override protected void onDestroy() {
        if (host != null) host.sessionStore().removeCleanup(ended);
        super.onDestroy();
    }
}
