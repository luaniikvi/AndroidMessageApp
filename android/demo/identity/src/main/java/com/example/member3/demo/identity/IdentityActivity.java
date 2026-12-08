package com.example.member3.demo.identity;

import android.os.Bundle;
import android.net.Uri;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.graphics.Insets;
import com.example.member3.identity.*;
import com.example.member3.network.*;
import com.example.member3.device.DeviceSettingsFragment;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class IdentityActivity extends AppCompatActivity implements IdentityHost, AvatarHost {
 private IdentityApplication app;
 private final ExecutorService storage = Executors.newSingleThreadExecutor();
 public void onCreate(Bundle saved) {
  super.onCreate(saved);
  androidx.activity.EdgeToEdge.enable(this);
  app = (IdentityApplication)getApplication();
  FrameLayout content = new FrameLayout(this); content.setId(R.id.identity_content); setContentView(content);
  ViewCompat.setOnApplyWindowInsetsListener(content, (v, insets) -> {
   Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.ime());
   v.setPadding(bars.left, bars.top, bars.right, bars.bottom); return insets;
  });
  if (app.api == null) {
   TextView error = new TextView(this); error.setText(R.string.identity_configuration); error.setPadding(24,24,24,24); content.addView(error); return;
  }
  if (saved == null) storage.execute(() -> {
   try { app.sessions.restore(); } catch (Exception invalidSession) { app.sessions.clear(); }
   runOnUiThread(() -> { if (!isDestroyed() && !isFinishing()) authenticated(); });
  });
 }
 public Api identityApi() { return app.api; }
 public SessionStore sessionStore() { return app.sessions; }
 public Api.Task loadAvatar(String id, Api.Callback callback) { return app.api.loadAvatar(id, callback); }
 public Api.Task uploadAvatar(Uri uri, Api.Callback callback) { return app.api.uploadAvatar(getApplicationContext(), uri, callback); }
 public void authenticated() {
  if (isDestroyed() || getSupportFragmentManager().isStateSaved()) return;
  getSupportFragmentManager().popBackStackImmediate(null, 1);
  getSupportFragmentManager().beginTransaction().replace(R.id.identity_content, IdentityFragment.create(app.sessions.token() == null ? "login" : "self", null)).commit();
 }
 public void logout() {
  app.api.request("POST", "auth/logout", new org.json.JSONObject(), true, (data, error) -> {
   storage.execute(() -> { app.sessions.clear(); runOnUiThread(this::authenticated); });
  });
 }
 public void openChat(String id) { new com.google.android.material.dialog.MaterialAlertDialogBuilder(this).setMessage(R.string.identity_chat_unavailable).setPositiveButton(android.R.string.ok, null).show(); }
 public void openSettings() {
  getSupportFragmentManager().beginTransaction().replace(R.id.identity_content, new DeviceSettingsFragment()).addToBackStack(null).commit();
 }
 protected void onDestroy() { storage.shutdown(); super.onDestroy(); }
}
