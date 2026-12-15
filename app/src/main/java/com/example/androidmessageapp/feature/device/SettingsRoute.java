package com.example.androidmessageapp.feature.device;

import com.example.androidmessageapp.feature.device.ui.DeviceSettingsActivity;
import android.content.Context;
import android.content.Intent;
import com.example.androidmessageapp.core.contracts.Route;
import com.example.androidmessageapp.core.contracts.RouteRegistry;
import java.util.Objects;

/** Application-owned destination for the existing device settings screen. */
public final class SettingsRoute implements RouteRegistry.Entry {
    private final Context application;

    public SettingsRoute(Context context) {
        application = Objects.requireNonNull(context.getApplicationContext());
    }

    public static Intent intent(Context context, Route route) {
        if (Objects.requireNonNull(route).name != Route.Name.Settings)
            throw new IllegalArgumentException("Expected settings route");
        return new Intent(context, DeviceSettingsActivity.class);
    }

    @Override public void open(Route route) {
        application.startActivity(intent(application, route).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }
}
