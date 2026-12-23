package com.example.androidmessageapp.feature.calls.platform;

import android.app.*;
import android.content.*;
import android.net.Uri;
import androidx.core.app.NotificationCompat;
import com.example.androidmessageapp.R;
import com.example.androidmessageapp.feature.calls.ui.GroupCallActivity;
import com.example.androidmessageapp.feature.device.ChatRoute;
import org.json.JSONObject;

public final class GroupInvite extends BroadcastReceiver {
    private static final int FLAGS = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
    private static final String CHANNEL = "member3_messages_group_calls";
    public static void dismiss(Context context, String room) {
        context.getSystemService(NotificationManager.class).cancel("group." + room, 2);
    }
    @Override public void onReceive(Context context, Intent intent) {
        dismiss(context, intent.getStringExtra("room"));
    }

    public static void show(Context context, String id, String title, JSONObject live, boolean sound, String actor) {
        String room = live.optString("roomId");
        boolean video = live.optBoolean("video");
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        NotificationChannel channel = new NotificationChannel(CHANNEL, context.getString(R.string.social_call_channel),
                NotificationManager.IMPORTANCE_HIGH);
        channel.enableVibration(true);
        manager.createNotificationChannel(channel);
        Intent join = GroupCallActivity.intent(context, id, title, video, room)
                .setData(Uri.parse("group:" + room)).putExtra("actor", actor);
        Intent decline = new Intent(context, GroupInvite.class).setData(join.getData()).putExtra("room", room);
        Intent open = ChatRoute.intent(context, id).setAction("group.invite." + room);
        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL)
                .setContentTitle(title).setSmallIcon(video ? R.drawable.social_ic_video : R.drawable.social_ic_call)
                .setContentText(context.getString(R.string.group_invite, live.optString("caller")))
                .setCategory(Notification.CATEGORY_CALL).setPriority(NotificationCompat.PRIORITY_MAX)
                .setContentIntent(PendingIntent.getActivity(context,0,open,FLAGS))
                .addAction(0,context.getString(R.string.group_decline),PendingIntent.getBroadcast(context,0,decline,FLAGS))
                .addAction(0,context.getString(R.string.group_answer),PendingIntent.getActivity(context,0,join,FLAGS))
                .setTimeoutAfter(Math.max(1,45000-live.optLong("age"))).setOnlyAlertOnce(true)
                .setAutoCancel(true).setVisibility(NotificationCompat.VISIBILITY_PRIVATE);
        if (!sound) builder.setSilent(true);
        try { manager.notify("group." + room, 2, builder.build()); }
        catch (SecurityException | IllegalArgumentException ignored) { /* The chat card remains available. */ }
    }
}
