package com.example.androidmessageapp.feature.device.data;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.UUID;

public final class DeviceSettings {
    private final SharedPreferences prefs;

    public DeviceSettings(Context context) {
        this.prefs = context.getSharedPreferences("member3_device", 0);
    }

    public String installationId() {
        String id = this.prefs.getString("installation", null);
        if (id == null) {
            id = UUID.randomUUID().toString();
            this.prefs.edit().putString("installation", id).apply();
        }
        return id;
    }

    public boolean enabled() {
        return this.prefs.getBoolean("notifications", true);
    }

    public boolean bubbles() {
        return this.prefs.getBoolean("bubbles", false);
    }

    public boolean sound() {
        return this.prefs.getBoolean("sound", true);
    }

    public void set(String key, boolean value) {
        this.prefs.edit().putBoolean(key, value).apply();
    }

    public int theme() {
        return this.prefs.getInt("theme", -1);
    }

    public void theme(int value) {
        this.prefs.edit().putInt("theme", value).apply();
    }

    public void clearAccount() {
        this.prefs.edit().remove("pushToken").apply();
    }
}

