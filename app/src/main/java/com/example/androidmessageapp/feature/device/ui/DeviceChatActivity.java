package com.example.androidmessageapp.feature.device.ui;

import com.example.androidmessageapp.feature.device.ChatRoute;
import com.example.androidmessageapp.feature.device.DeviceHost;
import android.content.Context;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import androidx.activity.ComponentActivity;
import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.lifecycle.LifecycleOwner;
import java.util.UUID;
import com.example.androidmessageapp.core.contracts.ChatSurfaceFactory;

public final class DeviceChatActivity
extends AppCompatActivity {
    private final Runnable logout = () -> this.runOnUiThread(() -> ((DeviceChatActivity)this).finish());
    private DeviceHost host;
    private String conversation;
    private ChatSurfaceFactory.ChatSurface surface;

    public void onCreate(Bundle state) {
        super.onCreate(state);
        EdgeToEdge.enable((ComponentActivity)this);
        if (!(this.getApplication() instanceof DeviceHost)) {
            this.finish();
            return;
        }
        this.host = (DeviceHost)this.getApplication();
        this.host.sessionStore().addCleanup(this.logout);
        try {
            this.conversation = this.getIntent().getStringExtra(ChatRoute.CONVERSATION_ID);
            if (!UUID.fromString(this.conversation).toString().equalsIgnoreCase(this.conversation) || this.host.sessionStore().token() == null) {
                this.finish();
                return;
            }
        }
        catch (Exception invalid) {
            this.finish();
            return;
        }
        ChatSurfaceFactory.Host kind = ((Build.VERSION.SDK_INT >= 31 && isLaunchedFromBubble())
                || getIntent().getBooleanExtra("bubble", false))
                ? ChatSurfaceFactory.Host.BUBBLE : ChatSurfaceFactory.Host.MAIN;
        surface = host.chatSurfaces().create(this, conversation, kind, this, this);
        View view = surface.view();
        setContentView(view);
        ViewCompat.setOnApplyWindowInsetsListener((View)view, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.ime());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
    }

    protected void onDestroy() {
        if (this.host != null) {
            if (surface != null) { surface.close(); surface = null; }
            this.host.sessionStore().removeCleanup(this.logout);
        }
        super.onDestroy();
    }
}

