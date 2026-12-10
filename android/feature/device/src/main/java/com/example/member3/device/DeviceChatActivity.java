package com.example.member3.device;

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

public final class DeviceChatActivity
extends AppCompatActivity {
    private final Runnable logout = () -> this.runOnUiThread(() -> ((DeviceChatActivity)this).finish());
    private DeviceHost host;
    private String conversation;
    private boolean surfaceAttached;
    private final String surface = UUID.randomUUID().toString();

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
            this.conversation = this.getIntent().getStringExtra("conversationId");
            if (!UUID.fromString(this.conversation).toString().equalsIgnoreCase(this.conversation) || this.host.sessionStore().token() == null) {
                this.finish();
                return;
            }
        }
        catch (Exception invalid) {
            this.finish();
            return;
        }
        View view = this.host.createChatSurface((Context)this, this.conversation, (Build.VERSION.SDK_INT >= 31 ? this.isLaunchedFromBubble() : this.getIntent().getBooleanExtra("bubble", false)) ? "BUBBLE" : "MAIN", (LifecycleOwner)this);
        if (view == null) {
            this.finish();
            return;
        }
        this.setContentView(view);
        surfaceAttached = true;
        ViewCompat.setOnApplyWindowInsetsListener((View)view, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.ime());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
    }

    protected void onResume() {
        super.onResume();
        if (this.host != null && surfaceAttached && !isFinishing()) {
            this.host.surfaceVisible(this.surface, this.conversation);
        }
    }

    protected void onPause() {
        if (this.host != null) {
            this.host.removeSurface(this.surface);
        }
        super.onPause();
    }

    protected void onDestroy() {
        if (this.host != null) {
            this.host.removeSurface(this.surface);
            this.host.sessionStore().removeCleanup(this.logout);
        }
        super.onDestroy();
    }
}

