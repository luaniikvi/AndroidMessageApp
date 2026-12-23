package com.example.androidmessageapp.feature.calls.platform;

import android.app.*;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.IBinder;
import androidx.core.app.NotificationCompat;
import androidx.core.app.ServiceCompat;
import com.example.androidmessageapp.R;
import com.example.androidmessageapp.feature.calls.ui.GroupCallActivity;

/** Keep the existing media session eligible for microphone access while minimized. */
public final class GroupCallService extends Service {
    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null || !GroupCallActivity.running(intent.getStringExtra("peer"))) {
            stopSelf(startId);
            return START_NOT_STICKY;
        }
        int types = ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE;
        if (intent.getBooleanExtra("camera",false)) types |= ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA;
        Intent resume = new Intent(this,GroupCallActivity.class).setAction("group.resume")
                .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent open = PendingIntent.getActivity(this, 0, resume, PendingIntent.FLAG_IMMUTABLE);
        String channel = "group_ongoing_v1";
        getSystemService(NotificationManager.class).createNotificationChannel(
                new NotificationChannel(channel,getString(R.string.social_call_ongoing), NotificationManager.IMPORTANCE_LOW));
        Notification notice = new NotificationCompat.Builder(this,channel).setSmallIcon(R.drawable.social_ic_call)
                .setContentTitle(intent.getStringExtra("title")).setContentText(getString(R.string.group_back))
                .setContentIntent(open).setOnlyAlertOnce(true).setOngoing(true)
                .setCategory(Notification.CATEGORY_CALL).setVisibility(Notification.VISIBILITY_PRIVATE).build();
        try { ServiceCompat.startForeground(this,4041,notice,types); }
        catch (RuntimeException denied) {
            GroupCallActivity.serviceFailed(intent.getStringExtra("peer"));
            stopSelf(startId);
        }
        return START_NOT_STICKY;
    }
    @Override public IBinder onBind(Intent intent) { return null; }
}
