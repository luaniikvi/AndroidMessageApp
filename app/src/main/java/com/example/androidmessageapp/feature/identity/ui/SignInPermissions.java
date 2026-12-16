package com.example.androidmessageapp.feature.identity.ui;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;
import java.util.ArrayList;
import java.util.List;

public final class SignInPermissions {
    private SignInPermissions() { }

    public static String[] missing(Context context) {
        List<String> missing = new ArrayList<>();
        addIfMissing(context, missing, Manifest.permission.CAMERA);
        if (Build.VERSION.SDK_INT >= 33) {
            addIfMissing(context, missing, Manifest.permission.READ_MEDIA_IMAGES);
            addIfMissing(context, missing, Manifest.permission.READ_MEDIA_VIDEO);
            if (Build.VERSION.SDK_INT >= 34 && (missing.contains(Manifest.permission.READ_MEDIA_IMAGES)
                    || missing.contains(Manifest.permission.READ_MEDIA_VIDEO))) {
                missing.add(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED);
            }
            addIfMissing(context, missing, Manifest.permission.POST_NOTIFICATIONS);
        } else {
            addIfMissing(context, missing, Manifest.permission.READ_EXTERNAL_STORAGE);
        }
        return missing.toArray(new String[0]);
    }

    public static String[] firstRequest(Context context) {
        android.content.SharedPreferences prompt = context.getSharedPreferences("sign_in", Context.MODE_PRIVATE);
        if (prompt.getBoolean("permissions_requested", false)) return new String[0];
        prompt.edit().putBoolean("permissions_requested", true).apply();
        return missing(context);
    }

    static boolean granted(Context context) {
        return missing(context).length == 0 && NotificationManagerCompat.from(context).areNotificationsEnabled();
    }

    private static boolean granted(Context context, String permission) {
        return ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED;
    }

    private static void addIfMissing(Context context, List<String> missing, String permission) {
        if (!granted(context, permission)) missing.add(permission);
    }
}
