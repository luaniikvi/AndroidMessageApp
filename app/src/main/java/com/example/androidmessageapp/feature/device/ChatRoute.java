package com.example.androidmessageapp.feature.device;

import com.example.androidmessageapp.feature.device.ui.DeviceChatActivity;
import android.content.Context;
import android.content.Intent;
import com.example.androidmessageapp.core.contracts.Route;
import com.example.androidmessageapp.core.contracts.RouteRegistry;
import java.util.Objects;
import java.util.UUID;

/** Full-screen shell entry. The application must implement DeviceHost. */
public final class ChatRoute implements RouteRegistry.Entry {
    public static final String CONVERSATION_ID = "conversationId";
    private final Context application;

    public ChatRoute(Context context) {
        application = Objects.requireNonNull(context.getApplicationContext());
    }

    @Override public void open(Route route) {
        if (Objects.requireNonNull(route).name != Route.Name.Chat)
            throw new IllegalArgumentException("Expected Chat route");
        application.startActivity(intent(application, route.id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    /** Shared destination and identity for route, notification and bubble hosts. */
    public static Intent intent(Context context, String conversationId) {
        if (!UUID.fromString(conversationId).toString().equalsIgnoreCase(conversationId))
            throw new IllegalArgumentException("conversationId");
        return new Intent(context, DeviceChatActivity.class)
                .setAction("member3.chat." + conversationId)
                .putExtra(CONVERSATION_ID, conversationId);
    }
}
