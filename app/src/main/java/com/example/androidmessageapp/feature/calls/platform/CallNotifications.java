package com.example.androidmessageapp.feature.calls.platform;

import android.app.*;
import android.content.*;
import android.media.AudioAttributes;
import android.provider.Settings;
import androidx.core.app.NotificationCompat;
import com.example.androidmessageapp.R;
import com.example.androidmessageapp.core.contracts.Route;
import com.example.androidmessageapp.feature.calls.CallsHost;
import com.example.androidmessageapp.feature.calls.CallsRuntime;
import com.example.androidmessageapp.feature.calls.model.Call;

public final class CallNotifications implements VerifiedIncomingCalls.Notifications {
    private static final String INCOMING = "calls_incoming_v1", ONGOING = "calls_ongoing_v1", MISSED = "calls_missed_v1";
    public static final int SERVICE_ID = 4040;
    public interface Foreground {
        Activity resumedActivity();
    }
    private final Context context;
    private final NotificationManager manager;
    public CallNotifications(Context context) {
        this.context = context.getApplicationContext(); manager = context.getSystemService(NotificationManager.class);
        NotificationChannel incoming = new NotificationChannel(INCOMING, context.getString(R.string.social_call_channel), NotificationManager.IMPORTANCE_HIGH);
        incoming.setSound(Settings.System.DEFAULT_RINGTONE_URI, new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE).build());
        incoming.enableVibration(true);
        incoming.setLockscreenVisibility(Notification.VISIBILITY_PRIVATE); manager.createNotificationChannel(incoming);
        manager.createNotificationChannel(new NotificationChannel(ONGOING, context.getString(R.string.social_call_ongoing), NotificationManager.IMPORTANCE_LOW));
        manager.createNotificationChannel(new NotificationChannel(MISSED, context.getString(R.string.social_missed), NotificationManager.IMPORTANCE_DEFAULT));
    }
    public void incoming(Call call) {
        CallsHost host = CallsRuntime.current(); if (host == null || host.isClosed()) return;
        Intent intent = host.routeIntent(context, Route.of(Route.Name.Call, call.id));
        intent.setData(android.net.Uri.parse("call:" + call.id));
        Activity current = context instanceof Foreground ? ((Foreground) context).resumedActivity() : null;
        boolean inApp = current != null && !current.isFinishing() && !current.isDestroyed()
                && !context.getSystemService(KeyguardManager.class).isKeyguardLocked();
        NotificationChannel channel = manager.getNotificationChannel(INCOMING);
        boolean enabled = manager.areNotificationsEnabled() && channel != null
                && channel.getImportance() != NotificationManager.IMPORTANCE_NONE;
        boolean canAlert = enabled && channel.getImportance() >= NotificationManager.IMPORTANCE_HIGH;
        boolean posted = enabled && postIncoming(call.id, intent, "VIDEO".equals(call.mode), remaining(call));
        if (inApp && (!canAlert || !posted)) current.startActivity(intent);
    }

    boolean postIncoming(String callId, Intent intent, boolean video, long timeout) {
        String tag = "call_incoming_" + callId;
        // Standalone CallStyle requires a full-screen intent even on an unlocked phone.
        // Android chooses between heads-up and full screen based on the lock state.
        if (android.os.Build.VERSION.SDK_INT < 34 || manager.canUseFullScreenIntent()) {
            try {
                manager.notify(tag, 1, incomingNotification(intent, video, timeout, true));
                return true;
            } catch (IllegalArgumentException | SecurityException rejected) {
                android.util.Log.w("CallNotifications", "CallStyle rejected, retrying with call actions");
            }
        }
        try {
            manager.notify(tag, 1, incomingNotification(intent, video, timeout, false));
            return true;
        } catch (IllegalArgumentException | SecurityException rejected) {
            android.util.Log.w("CallNotifications", "Incoming notification rejected");
            return false;
        }
    }

    Notification incomingNotification(Intent intent, boolean video, long timeout, boolean fullScreen) {
        PendingIntent open = PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        String title = context.getString(video ? R.string.social_incoming_video : R.string.social_incoming_audio);
        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, INCOMING).setSmallIcon(R.drawable.social_ic_call)
                .setContentTitle(title)
                .setContentText(context.getString(R.string.social_call_notification)).setCategory(NotificationCompat.CATEGORY_CALL)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setContentIntent(open).setAutoCancel(true).setOnlyAlertOnce(true)
                .setPriority(NotificationCompat.PRIORITY_MAX).setOngoing(true)
                .setTimeoutAfter(timeout);
        PendingIntent accept = action(intent, "accept");
        PendingIntent decline = action(intent, "reject");
        if (fullScreen) {
            androidx.core.app.Person caller = new androidx.core.app.Person.Builder()
                    .setName(title).setImportant(true).build();
            builder.setFullScreenIntent(open, true)
                    .setStyle(NotificationCompat.CallStyle.forIncomingCall(caller, decline, accept).setIsVideo(video));
        } else {
            builder.addAction(0, context.getString(R.string.social_reject), decline)
                    .addAction(0, context.getString(R.string.social_accept), accept);
        }
        return builder.build();
    }
    private PendingIntent action(Intent original, String command) {
        Intent intent = new Intent(original).setAction("call." + command).putExtra("call_action", command);
        return PendingIntent.getActivity(context, 0, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    public Notification ongoing(String callId) {
        CallsHost host = CallsRuntime.current();
        if (host == null || host.isClosed()) throw new IllegalStateException("Call host is unavailable");
        Intent intent = host.routeIntent(context, callId == null ? Route.of(Route.Name.Conversations, null) : Route.of(Route.Name.Call, callId));
        PendingIntent open = PendingIntent.getActivity(context, 4040, intent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        return new NotificationCompat.Builder(context, ONGOING).setSmallIcon(R.drawable.social_ic_call)
                .setContentTitle(context.getString(R.string.social_call_ongoing)).setContentText(context.getString(R.string.social_call_notification))
                .setContentIntent(open).setOngoing(true).setCategory(NotificationCompat.CATEGORY_CALL).setVisibility(NotificationCompat.VISIBILITY_PRIVATE).build();
    }
    @Override public void missed(Call call) {
        CallsHost host = CallsRuntime.current(); if (host == null || host.isClosed()) return;
        Intent intent = host.routeIntent(context, Route.of(Route.Name.CallHistory, call.conversationId));
        intent.setData(android.net.Uri.parse("missed:" + call.id));
        PendingIntent open = PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification notification = new NotificationCompat.Builder(context, MISSED).setSmallIcon(R.drawable.social_ic_call)
                .setContentTitle(context.getString(R.string.social_missed))
                .setContentText(context.getString(call.mode.equals("VIDEO") ? R.string.social_missed_video_notification : R.string.social_missed_audio_notification))
                .setCategory(NotificationCompat.CATEGORY_MISSED_CALL).setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setContentIntent(open).setAutoCancel(true).setOnlyAlertOnce(true).build();
        try { manager.notify("call_missed_" + call.id, 1, notification); } catch (SecurityException ignored) { /* History remains available when notifications are denied. */ }
    }
    public void dismiss(String callId) { manager.cancel("call_incoming_" + callId, 1); }
    public void updateOngoing(String callId) { try { manager.notify(SERVICE_ID, ongoing(callId)); } catch (SecurityException ignored) { } }
    public static long remaining(Call call) { return call.expiresAt == null ? 45000 : Math.max(1, Math.min(45000, java.time.Duration.between(java.time.Instant.now(), java.time.Instant.parse(call.expiresAt)).toMillis())); }
    public void clear() { for (android.service.notification.StatusBarNotification n : manager.getActiveNotifications()) if (n.getTag() != null && (n.getTag().startsWith("call_incoming_") || n.getTag().startsWith("call_missed_"))) manager.cancel(n.getTag(), n.getId()); }
}
