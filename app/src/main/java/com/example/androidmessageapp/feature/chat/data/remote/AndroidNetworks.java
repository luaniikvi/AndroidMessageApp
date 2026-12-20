package com.example.androidmessageapp.feature.chat.data.remote;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import java.util.function.Consumer;

/**
 * Reports whether the active default network currently claims internet capability.
 *
 * <p>Advisory only, never an authority on the socket: a validated network can still be filtered or
 * flapping, and this class must not be able to decide that a healthy transport is dead. It exists
 * because a lost radio cannot deliver the server ping, so a ping-timeout-only design leaves the
 * chat claiming to be online for up to a minute after the user turns airplane mode on.
 */
public final class AndroidNetworks implements SessionChatSocket.Networks {
    private final ConnectivityManager manager;

    @Override public boolean foreground() {
        android.app.ActivityManager.RunningAppProcessInfo process = new android.app.ActivityManager.RunningAppProcessInfo();
        android.app.ActivityManager.getMyMemoryState(process);
        // A foreground call service also needs uninterrupted signaling with the screen off.
        return process.importance <= android.app.ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND_SERVICE;
    }
    private ConnectivityManager.NetworkCallback callback;

    public AndroidNetworks(Context context) {
        Context app = context.getApplicationContext();
        ConnectivityManager value = app == null ? null
                : (ConnectivityManager) app.getSystemService(Context.CONNECTIVITY_SERVICE);
        manager = value;
    }

    /** Current reachability, so the first report is not a guess. */
    public boolean reachable() {
        if (manager == null) return true;
        try {
            Network active = manager.getActiveNetwork();
            if (active == null) return false;
            NetworkCapabilities capabilities = manager.getNetworkCapabilities(active);
            return capabilities != null
                    && capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
        } catch (RuntimeException unavailable) {
            // Never block or fail the socket on a platform query; the watchdog still covers it.
            return true;
        }
    }

    @Override public void watch(Consumer<Boolean> listener) {
        if (manager == null) { listener.accept(true); return; }
        ConnectivityManager.NetworkCallback value = new ConnectivityManager.NetworkCallback() {
            @Override public void onAvailable(Network network) { listener.accept(true); }
            @Override public void onCapabilitiesChanged(Network network, NetworkCapabilities capabilities) {
                listener.accept(capabilities != null
                        && capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET));
            }
            @Override public void onLost(Network network) { listener.accept(reachable()); }
        };
        try {
            manager.registerDefaultNetworkCallback(value);
            callback = value;
        } catch (RuntimeException unavailable) {
            // A missing callback must not prevent connecting; the recovery watchdog still runs.
        }
        listener.accept(reachable());
    }

    @Override public void close() {
        ConnectivityManager.NetworkCallback value = callback;
        callback = null;
        if (manager == null || value == null) return;
        try { manager.unregisterNetworkCallback(value); } catch (RuntimeException ignored) { }
    }
}
