package com.example.androidmessageapp.feature.device.platform;

import com.example.androidmessageapp.feature.device.ChatRoute;
import com.example.androidmessageapp.feature.device.DeviceHost;
import com.example.androidmessageapp.feature.device.data.DeviceSettings;
import com.example.androidmessageapp.feature.device.data.NotificationPolicy;
import com.example.androidmessageapp.R;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Person;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.service.notification.StatusBarNotification;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;
import com.example.androidmessageapp.core.network.Api;
import com.example.androidmessageapp.core.network.ApiFailure;
import com.example.androidmessageapp.feature.chat.ui.ChatSurfaceSession;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.json.JSONObject;

public final class DeviceCoordinator
implements AutoCloseable {
    private final Context context;
    private final DeviceHost host;
    private final DeviceSettings settings;
    private final SharedPreferences ledger;
    private final NotificationPolicy dedup = new NotificationPolicy();
    private final Set<String> visible = new HashSet<String>();
    private final Set<String> legacyVisible = new HashSet<String>();
    private final Set<String> surfaceVisible = new HashSet<String>();
    private final DeviceChatVisibility chatVisibility = new DeviceChatVisibility(this::setSurfaceConversations);
    private final Runnable cleanup;
    private final Map<String, Api.Task> pending = new HashMap<String, Api.Task>();
    private int epoch;

    public DeviceCoordinator(Context context, DeviceHost host) {
        this.context = context.getApplicationContext();
        this.host = host;
        this.settings = new DeviceSettings(context);
        this.ledger = context.getSharedPreferences("member3_notification_ledger", 0);
        this.cleanup = () -> new Handler(Looper.getMainLooper()).post(this::reset);
        host.sessionStore().addCleanup(this.cleanup);
    }

    public synchronized void setVisibleConversations(Collection<String> ids) {
        this.legacyVisible.clear();
        this.legacyVisible.addAll(ids);
        updateVisible();
    }

    /** Shared chat-surface visibility feed; retains conversation ids, never host Activities. */
    public ChatSurfaceSession.Visibility chatVisibility() { return chatVisibility; }

    private synchronized void setSurfaceConversations(Collection<String> ids) {
        surfaceVisible.clear();
        surfaceVisible.addAll(ids);
        updateVisible();
    }

    private void updateVisible() {
        visible.clear();
        visible.addAll(legacyVisible);
        visible.addAll(surfaceVisible);
    }

    public boolean permission() {
        return Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission((Context)this.context, (String)"android.permission.POST_NOTIFICATIONS") == 0;
    }

    public void register(String pushToken, Api.Callback callback) {
        try {
            if (pushToken == null || pushToken.isEmpty() || pushToken.length() > 4096) {
                throw new IllegalArgumentException();
            }
            JSONObject body = new JSONObject().put("platform", (Object)"ANDROID").put("pushToken", (Object)pushToken).put("notificationsEnabled", this.settings.enabled() && this.permission() && NotificationManagerCompat.from(context).areNotificationsEnabled());
            this.host.deviceApi().request("PUT", "devices/" + this.settings.installationId(), body, true, callback);
        }
        catch (Exception error) {
            callback.complete(null, new ApiFailure("INVALID_REQUEST"));
        }
    }

    public void logout(Runnable complete) {
        // Delegate to the shared application coordinator so device unregister, server revoke
        // and the fenced off-main local clear stay identical across every entrypoint.
        this.host.logout();
        if (complete != null) new Handler(Looper.getMainLooper()).post(complete);
    }

    public void unregister(Api.Callback callback) {
        this.host.deviceApi().request("DELETE", "devices/" + this.settings.installationId(), null, true, callback);
    }

    public void dispatch(Map<String, String> payload) {
        dispatch(payload, () -> {});
    }

    public void dispatch(Map<String, String> payload, Runnable done) {
        if (payload == null) { done.run(); return; }
        if (Looper.myLooper() != Looper.getMainLooper()) {
            HashMap<String, String> copy = new HashMap<String, String>(payload);
            long identity = host.sessionStore().identityEpoch();
            new Handler(Looper.getMainLooper()).post(() -> {
                if (identity == host.sessionStore().identityEpoch()) this.dispatch(copy, done);
                else done.run();
            });
            return;
        }
        boolean scheduled = false;
        try {
            if (!"1".equals(payload.get("version")) || this.host.sessionStore().userId() == null) return;
            DeviceCoordinator.uuid(payload.get("eventId"));
            DeviceCoordinator.uuid(payload.get("conversationId"));
            if ("call.incoming".equals(payload.get("type")) || "call.ended".equals(payload.get("type"))) {
                DeviceCoordinator.uuid(payload.get("callId"));
                this.host.incomingCall(Collections.unmodifiableMap(new HashMap<String, String>(payload)));
                return;
            }
            if (!"message".equals(payload.get("type"))) {
                return;
            }
            String message = DeviceCoordinator.uuid(payload.get("messageId"));
            String conversation = DeviceCoordinator.uuid(payload.get("conversationId"));
            DeviceCoordinator.uuid(payload.get("senderId"));
            String actor = this.host.sessionStore().userId();
            long identity = this.host.sessionStore().identityEpoch();
            this.dedup.restore(this.ledger.getStringSet(actor, Collections.emptySet()));
            if (actor.equals(payload.get("senderId"))) {
                return;
            }
            int expected = this.epoch;
            if (this.pending.containsKey(message)) {
                return;
            }
            Api.Task task = this.host.deviceApi().request("GET", "conversations/" + conversation, null, true, (data, error) -> new Handler(Looper.getMainLooper()).post(() -> {
                try {
                    if (expected != this.epoch || identity != this.host.sessionStore().identityEpoch()) return;
                    this.pending.remove(message);
                    if (error != null || !Objects.equals(actor, this.host.sessionStore().userId()) || !(data instanceof JSONObject)) {
                        return;
                    }
                    JSONObject conv = (JSONObject)data;
                    JSONObject preferences = conv.optJSONObject("preferences");
                    if (!conversation.equals(conv.optString("id")) || preferences == null || preferences.optBoolean("muted", true) || !this.settings.enabled() || !this.permission()) {
                        return;
                    }
                    if (this.visible.contains(conversation)) {
                        this.dedup.claim(message);
                        this.ledger.edit().putStringSet(actor, this.dedup.snapshot()).apply();
                        return;
                    }
                    if (this.dedup.claim(message)) {
                        this.ledger.edit().putStringSet(actor, this.dedup.snapshot()).apply();
                        String title = conv.optString("title", this.context.getString(R.string.device_message));
                        String mode = payload.get("groupMode");
                        if ("GROUP".equals(conv.optString("type")) && ("VIDEO".equals(mode) || "AUDIO".equals(mode))) {
                            notifyGroupCall(conversation, title, "VIDEO".equals(mode));
                        } else this.notifyConversation(conversation, title, false);
                    }
                } finally { done.run(); }
            }));
            this.pending.put(message, task);
            scheduled = true;
        }
        catch (IllegalArgumentException illegalArgumentException) {
            // Reject malformed payloads.
        } finally {
            if (!scheduled) done.run();
        }
    }

    private void notifyGroupCall(String id, String title, boolean video) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        String channel = "member3_messages_group_calls";
        NotificationChannel calls = new NotificationChannel(channel, context.getString(R.string.social_call_channel),
                NotificationManager.IMPORTANCE_HIGH);
        calls.enableVibration(true);
        manager.createNotificationChannel(calls);
        Intent chat = ChatRoute.intent(context, id).setAction("group.invite." + id);
        PendingIntent open = PendingIntent.getActivity(context, 0, chat,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        androidx.core.app.NotificationCompat.Builder invitation = new androidx.core.app.NotificationCompat.Builder(context, channel)
                .setContentTitle(title).setSmallIcon(video ? R.drawable.social_ic_video : R.drawable.social_ic_call)
                .setContentText(context.getString(video ? R.string.social_incoming_video : R.string.social_incoming_audio))
                .setCategory(Notification.CATEGORY_CALL).setContentIntent(open).setTimeoutAfter(45000)
                .setAutoCancel(true).setVisibility(androidx.core.app.NotificationCompat.VISIBILITY_PRIVATE);
        if (!settings.sound()) invitation.setSilent(true);
        try { manager.notify(id, 0, invitation.build()); }
        catch (SecurityException ignored) { /* Permission may have changed while loading. */ }
    }

    private static String uuid(String value) {
        if (value == null || !UUID.fromString(value).toString().equalsIgnoreCase(value)) {
            throw new IllegalArgumentException();
        }
        return value;
    }

    public enum BubbleResult { POSTED, NOTIFICATIONS_BLOCKED, BUBBLES_BLOCKED, CHANNEL_BLOCKED, FAILED }

    public BubbleResult openBubble(String id, String title) {
        if (host.sessionStore().userId() == null || !settings.bubbles()) return BubbleResult.FAILED;
        return notifyConversation(uuid(id), title, true);
    }

    public String messageChannel() {
        return settings.sound() ? "member3_messages_sound" : "member3_messages_silent";
    }

    private BubbleResult notifyConversation(String id, String title, boolean expand) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (!settings.enabled() || !permission() || !manager.areNotificationsEnabled()) {
            return BubbleResult.NOTIFICATIONS_BLOCKED;
        }
        if (expand && Build.VERSION.SDK_INT >= 31 && (!manager.areBubblesEnabled()
                || manager.getBubblePreference() == NotificationManager.BUBBLE_PREFERENCE_NONE)) {
            return BubbleResult.BUBBLES_BLOCKED;
        }
        String channel = messageChannel();
        NotificationChannel messages = new NotificationChannel(channel,
                context.getString(R.string.device_messages), NotificationManager.IMPORTANCE_DEFAULT);
        if (!settings.sound()) messages.setSound(null, null);
        manager.createNotificationChannel(messages);
        if (manager.getNotificationChannel(channel).getImportance() == NotificationManager.IMPORTANCE_NONE) {
            return BubbleResult.CHANNEL_BLOCKED;
        }

        try {
            manager.notify(id, 0, conversationNotification(id, title, channel, settings.bubbles(), expand));
            return BubbleResult.POSTED;
        } catch (SecurityException denied) {
            return BubbleResult.NOTIFICATIONS_BLOCKED;
        } catch (IllegalArgumentException | IllegalStateException unavailable) {
            return BubbleResult.FAILED;
        }
    }

    Notification conversationNotification(String id, String title, String channel, boolean bubbles, boolean expand) {
        Intent intent = ChatRoute.intent(context, id);
        PendingIntent open = PendingIntent.getActivity(context, 0, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        String name = title.trim().isEmpty() ? context.getString(R.string.device_message) : title.trim();
        Icon icon = conversationIcon(name);
        Person sender = new Person.Builder().setName(name).setKey(id).setIcon(icon).build();
        Person self = new Person.Builder().setName(context.getString(R.string.device_self)).build();
        String text = context.getString(expand ? R.string.device_bubble_active : R.string.device_new_message);
        Notification.Builder builder = new Notification.Builder(context, channel)
                .setSmallIcon(R.drawable.device_chat).setContentTitle(name).setContentText(text)
                .setContentIntent(open).setAutoCancel(true).setVisibility(Notification.VISIBILITY_PRIVATE)
                .setCategory(Notification.CATEGORY_MESSAGE)
                .setStyle(new Notification.MessagingStyle(self).setConversationTitle(name)
                        .setGroupConversation(false).addMessage(text, System.currentTimeMillis(), sender));
        ShortcutInfo shortcut = new ShortcutInfo.Builder(context, "member3_" + id)
                .setShortLabel(name).setLongLived(true).setPerson(sender).setIcon(icon).setIntent(intent).build();
        try {
            context.getSystemService(ShortcutManager.class).pushDynamicShortcut(shortcut);
            builder.setShortcutId(shortcut.getId());
            // Android decides eligibility per conversation, including in "selected only" mode.
            if (bubbles) {
                Intent bubble = ChatRoute.intent(context, id)
                        .setAction("member3.bubble." + id)
                        .putExtra("bubble", true);
                PendingIntent launch = PendingIntent.getActivity(context, 0, bubble,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE);
                // Request the long edge in dp even if the notification arrives in landscape.
                // SystemUI reserves the bubble row, navigation area and its own controls.
                android.content.res.Configuration screen = context.getResources().getConfiguration();
                builder.setBubbleMetadata(new Notification.BubbleMetadata.Builder(launch, icon)
                        .setDesiredHeight(Math.max(screen.screenHeightDp, screen.screenWidthDp))
                        .setAutoExpandBubble(expand)
                        .setSuppressNotification(expand).build());
            }
        } catch (IllegalStateException | IllegalArgumentException | SecurityException unavailable) {
            // Some launchers reject dynamic shortcuts. Preserve ordinary incoming notifications.
            if (expand) throw unavailable;
        }
        return builder.build();
    }

    private Icon conversationIcon(String title) {
        Bitmap image = Bitmap.createBitmap(144, 144, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(image);
        canvas.drawColor(context.getColor(R.color.messy_brand_blue));
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(context.getColor(R.color.messy_white));
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTextSize(60);
        paint.setFakeBoldText(true);
        canvas.drawText(title.substring(0, title.offsetByCodePoints(0, 1)),
                72, 72 - (paint.ascent() + paint.descent()) / 2, paint);
        return Icon.createWithAdaptiveBitmap(image);
    }

    public boolean isBubble(String id) {
        for (StatusBarNotification entry : context.getSystemService(NotificationManager.class).getActiveNotifications()) {
            if (id.equals(entry.getTag()) && (entry.getNotification().flags & Notification.FLAG_BUBBLE) != 0)
                return true;
        }
        return false;
    }

    public void closeBubbles() {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        for (StatusBarNotification entry : manager.getActiveNotifications()) {
            Notification notification = entry.getNotification();
            if (notification.getChannelId().startsWith("member3_messages_")
                    && (notification.flags & Notification.FLAG_BUBBLE) != 0) {
                manager.cancel(entry.getTag(), entry.getId());
            }
        }
    }

    public void closeBubble(String id) {
        ((NotificationManager)this.context.getSystemService(NotificationManager.class)).cancel(id, 0);
        ((ShortcutManager)this.context.getSystemService(ShortcutManager.class)).removeLongLivedShortcuts(Collections.singletonList("member3_" + id));
    }

    public void dismissNotifications() {
        NotificationManager manager = (NotificationManager)this.context.getSystemService(NotificationManager.class);
        for (StatusBarNotification notification : manager.getActiveNotifications()) {
            if (!notification.getNotification().getChannelId().startsWith("member3_messages_")) continue;
            manager.cancel(notification.getTag(), notification.getId());
        }
        ShortcutManager shortcuts = (ShortcutManager)this.context.getSystemService(ShortcutManager.class);
        ArrayList<String> ids = new ArrayList<String>();
        for (ShortcutInfo shortcut : shortcuts.getDynamicShortcuts()) {
            if (!shortcut.getId().startsWith("member3_")) continue;
            ids.add(shortcut.getId());
        }
        shortcuts.removeLongLivedShortcuts(ids);
    }

    public void reset() {
        ++this.epoch;
        for (Api.Task task : this.pending.values()) {
            task.cancel();
        }
        this.pending.clear();
        this.dedup.clear();
        this.ledger.edit().clear().apply();
        this.legacyVisible.clear();
        this.chatVisibility.clear();
        this.visible.clear();
        this.settings.clearAccount();
        this.dismissNotifications();
    }

    @Override
    public void close() {
        this.host.sessionStore().removeCleanup(this.cleanup);
        this.reset();
    }
}

