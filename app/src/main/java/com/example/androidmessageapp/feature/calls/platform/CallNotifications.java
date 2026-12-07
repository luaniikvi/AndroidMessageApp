package com.example.androidmessageapp.feature.calls.platform;

import android.app.*;
import android.content.*;
import android.media.AudioAttributes;
import android.provider.Settings;
import androidx.core.app.NotificationCompat;
import com.example.androidmessageapp.R;
import com.example.androidmessageapp.foundation.contracts.Route;
import com.example.androidmessageapp.feature.n4.ui.N4Activity;
import com.example.androidmessageapp.feature.calls.model.Call;

public final class CallNotifications {
    private static final String INCOMING = "n4_calls_incoming_v1", ONGOING = "n4_calls_ongoing_v1";
    public static final int SERVICE_ID = 4040;
    private final Context context;
    private final NotificationManager manager;
    public CallNotifications(Context context) {
        this.context = context.getApplicationContext(); manager = context.getSystemService(NotificationManager.class);
        NotificationChannel incoming = new NotificationChannel(INCOMING, context.getString(R.string.n4_call_channel), NotificationManager.IMPORTANCE_HIGH);
        incoming.setSound(Settings.System.DEFAULT_RINGTONE_URI, new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE).build());
        incoming.setLockscreenVisibility(Notification.VISIBILITY_PRIVATE); manager.createNotificationChannel(incoming);
        manager.createNotificationChannel(new NotificationChannel(ONGOING, context.getString(R.string.n4_call_ongoing), NotificationManager.IMPORTANCE_LOW));
    }
    public void incoming(Call call) {
        Intent intent = N4Activity.intent(context, Route.of(Route.Name.Call, call.id));
        intent.setData(android.net.Uri.parse("n4-call:" + call.id));
        PendingIntent open = PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification notification = new NotificationCompat.Builder(context, INCOMING).setSmallIcon(R.drawable.n4_ic_call)
                .setContentTitle(context.getString(call.mode.equals("VIDEO") ? R.string.n4_incoming_video : R.string.n4_incoming_audio))
                .setContentText(context.getString(R.string.n4_call_notification)).setCategory(NotificationCompat.CATEGORY_CALL)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setContentIntent(open).setAutoCancel(true).setOnlyAlertOnce(true)
                .setTimeoutAfter(remaining(call)).build();
        try { manager.notify("n4_incoming_" + call.id, 1, notification); } catch (SecurityException ignored) { /* OS notification permission: user can open app. */ }
    }
    public Notification ongoing(String callId) {
        Intent intent = N4Activity.intent(context, callId == null ? Route.of(Route.Name.Conversations, null) : Route.of(Route.Name.Call, callId));
        PendingIntent open = PendingIntent.getActivity(context, 4040, intent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        return new NotificationCompat.Builder(context, ONGOING).setSmallIcon(R.drawable.n4_ic_call)
                .setContentTitle(context.getString(R.string.n4_call_ongoing)).setContentText(context.getString(R.string.n4_call_notification))
                .setContentIntent(open).setOngoing(true).setCategory(NotificationCompat.CATEGORY_CALL).setVisibility(NotificationCompat.VISIBILITY_PRIVATE).build();
    }
    public void dismiss(String callId) { manager.cancel("n4_incoming_" + callId, 1); }
    public void updateOngoing(String callId) { try { manager.notify(SERVICE_ID, ongoing(callId)); } catch (SecurityException ignored) { } }
    public static long remaining(Call call) { return call.expiresAt == null ? 45000 : Math.max(1, Math.min(45000, java.time.Duration.between(java.time.Instant.now(), java.time.Instant.parse(call.expiresAt)).toMillis())); }
    public void clear() { for (android.service.notification.StatusBarNotification n : manager.getActiveNotifications()) if (n.getTag() != null && n.getTag().startsWith("n4_incoming_")) manager.cancel(n.getTag(), n.getId()); }
}
