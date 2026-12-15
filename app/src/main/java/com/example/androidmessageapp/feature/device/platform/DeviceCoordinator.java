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
        if (payload == null) return;
        if (Looper.myLooper() != Looper.getMainLooper()) {
            HashMap<String, String> copy = new HashMap<String, String>(payload);
            long identity = host.sessionStore().identityEpoch();
            new Handler(Looper.getMainLooper()).post(() -> {
                if (identity == host.sessionStore().identityEpoch()) this.dispatch(copy);
            });
            return;
        }
        if (!"1".equals(payload.get("version")) || this.host.sessionStore().userId() == null) {
            return;
        }
        try {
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
                    this.notifyConversation(conversation, conv.optString("title", this.context.getString(R.string.device_message)));
                }
            }));
            this.pending.put(message, task);
        }
        catch (IllegalArgumentException illegalArgumentException) {
            return; // Reject malformed external payloads before creating notifications.
        }
    }

    private static String uuid(String value) {
        if (value == null || !UUID.fromString(value).toString().equalsIgnoreCase(value)) {
            throw new IllegalArgumentException();
        }
        return value;
    }

    private void notifyConversation(String id, String title) {
        if (!NotificationManagerCompat.from((Context)this.context).areNotificationsEnabled()) {
            return;
        }
        if (!permission()) return;
        String channel = this.settings.sound() ? "member3_messages_sound" : "member3_messages_silent";
        NotificationManager manager = (NotificationManager)this.context.getSystemService(NotificationManager.class);
        NotificationChannel c = new NotificationChannel(channel, (CharSequence)this.context.getString(R.string.device_messages), NotificationManager.IMPORTANCE_DEFAULT);
        c.setAllowBubbles(true);
        if (!this.settings.sound()) {
            c.setSound(null, null);
        }
        manager.createNotificationChannel(c);
        Intent intent = ChatRoute.intent(this.context, id);
        PendingIntent open = PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Icon icon = Icon.createWithResource((Context)this.context, (int)R.drawable.device_chat);
        Person person = new Person.Builder().setName((CharSequence)title).setKey(id).setIcon(icon).build();
        ShortcutInfo shortcut = new ShortcutInfo.Builder(this.context, "member3_" + id).setShortLabel((CharSequence)(title.isEmpty() ? this.context.getString(R.string.device_message) : title)).setLongLived(true).setPerson(person).setIcon(icon).setIntent(intent).build();
        ((ShortcutManager)this.context.getSystemService(ShortcutManager.class)).pushDynamicShortcut(shortcut);
        Notification.Builder builder = new Notification.Builder(this.context, channel).setSmallIcon(R.drawable.device_chat).setContentTitle((CharSequence)title).setContentText((CharSequence)this.context.getString(R.string.device_new_message)).setContentIntent(open).setAutoCancel(true).setVisibility(Notification.VISIBILITY_PRIVATE).setShortcutId(shortcut.getId()).setCategory(Notification.CATEGORY_MESSAGE).setStyle((Notification.Style)new Notification.MessagingStyle(person).addMessage((CharSequence)this.context.getString(R.string.device_new_message), System.currentTimeMillis(), person));
        if (this.settings.bubbles() && manager.areBubblesAllowed()) {
            builder.setBubbleMetadata(new Notification.BubbleMetadata.Builder(PendingIntent.getActivity((Context)this.context, (int)0, (Intent)new Intent(intent).setAction("member3.bubble." + id).putExtra("bubble", true), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE), icon).setDesiredHeight(540).build());
        }
        manager.notify(id, 0, builder.build());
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

