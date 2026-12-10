package com.example.member3.demo.identity;

import android.app.Application;
import androidx.appcompat.app.AppCompatDelegate;
import com.example.member3.network.HttpApi;
import com.example.member3.network.SessionStore;
import com.example.member3.device.DeviceSettings;
import com.example.member3.device.DeviceSettingsFragment;

public final class IdentityApplication extends Application implements DeviceSettingsFragment.SettingsHost {
 public SessionStore sessions;
 public HttpApi api;
 public void onCreate() {
  super.onCreate();
  sessions = new SessionStore(this);
  AppCompatDelegate.setDefaultNightMode(new DeviceSettings(this).theme());
  if (!BuildConfig.API_BASE_URL.isEmpty()) {
   try { api = new HttpApi(BuildConfig.API_BASE_URL, sessions); }
   catch (IllegalArgumentException invalidEndpoint) { api = null; }
  }
 }
 public void themeChanged(int mode) { AppCompatDelegate.setDefaultNightMode(mode); }
 public void devicePreferencesChanged() {
  if (!new DeviceSettings(this).enabled() || !new DeviceSettings(this).bubbles()) closeBubbles();
 }
 public void closeBubbles() {
  android.app.NotificationManager manager = getSystemService(android.app.NotificationManager.class);
  for (android.service.notification.StatusBarNotification notification : manager.getActiveNotifications()) {
   if (notification.getNotification().getChannelId().startsWith("member3_messages_")) manager.cancel(notification.getTag(), notification.getId());
  }
 }
}
