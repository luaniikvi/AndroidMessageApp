package com.example.androidmessageapp.feature.calls.ui;

import java.util.List;
import java.util.Map;

/**
 * Decides call media authorization from a permission result.
 *
 * <p>The map returned by {@code RequestMultiplePermissions} is the authoritative outcome of a
 * request. A live {@code checkSelfPermission} can still report the previous value inside that
 * callback, which made a freshly granted microphone look denied until the app was restarted.
 */
public final class CallPermissionRules {
    private CallPermissionRules() { }

    /** Fails closed: an unspecified requirement set never authorizes media. */
    private static boolean valid(List<String> required, Map<String, Boolean> live) {
        return required != null && !required.isEmpty() && live != null;
    }

    /** True when every required permission is granted by the live check. */
    public static boolean granted(List<String> required, Map<String, Boolean> live) {
        if (!valid(required, live)) return false;
        for (String permission : required) {
            if (!Boolean.TRUE.equals(live.get(permission))) return false;
        }
        return true;
    }

    /**
     * True when the request outcome allows the action: a permission reported granted by the
     * result wins, and only permissions the result did not report fall back to the live check.
     */
    public static boolean granted(List<String> required, Map<String, Boolean> result,
            Map<String, Boolean> live) {
        if (!valid(required, live)) return false;
        for (String permission : required) {
            Boolean reported = result == null ? null : result.get(permission);
            boolean allowed = reported == null ? Boolean.TRUE.equals(live.get(permission)) : reported;
            if (!allowed) return false;
        }
        return true;
    }
}
