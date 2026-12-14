package com.example.member3.device;

import android.view.ViewGroup;
import com.example.androidmessageapp.feature.conversations.ConversationsHost;
import com.example.androidmessageapp.feature.conversations.ConversationsRuntime;
import com.example.androidmessageapp.feature.conversations.ui.ConversationPane;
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
import com.example.androidmessageapp.foundation.contracts.ChatSurfaceFactory;

public final class DeviceChatActivity
extends AppCompatActivity {
    private final Runnable logout = () -> this.runOnUiThread(() -> ((DeviceChatActivity)this).finish());
    private DeviceHost host;
    private String conversation;
    private ChatSurfaceFactory.ChatSurface surface;

    private ConversationPane pane;
    private ViewGroup detail;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        EdgeToEdge.enable((ComponentActivity)this);
        if (!(this.getApplication() instanceof DeviceHost)) {
            this.finish();
            return;
        }
        this.host = (DeviceHost)this.getApplication();
        this.host.sessionStore().addCleanup(this.logout);
        try {
            conversation = getIntent().getStringExtra(ChatRoute.CONVERSATION_ID);
            if (state != null) conversation = state.getString(ChatRoute.CONVERSATION_ID, conversation);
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
        setContentView(R.layout.device_chat);
        detail = findViewById(R.id.chat_detail);
        ViewGroup threads = findViewById(R.id.threads);
        ConversationsHost graph = ConversationsRuntime.current();
        if (threads != null) {
            if (kind == ChatSurfaceFactory.Host.MAIN && graph != null && !graph.isClosed()) {
                pane = new ConversationPane(this, graph, threads, conversation,
                        id -> display(id, ChatSurfaceFactory.Host.MAIN));
            } else {
                threads.setVisibility(View.GONE);
            }
        }
        display(conversation, kind);
        View window = findViewById(android.R.id.content);
        ViewCompat.setOnApplyWindowInsetsListener(window, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout() | WindowInsetsCompat.Type.ime());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
    }

    private void display(String id, ChatSurfaceFactory.Host kind) {
        if (surface != null && conversation.equals(id)) return;
        if (host.sessionStore().token() == null) { finish(); return; }
        if (surface != null) {
            surface.close();
            surface = null;
        }
        conversation = id;
        if (kind == ChatSurfaceFactory.Host.MAIN) {
            getIntent().putExtra(ChatRoute.CONVERSATION_ID, id).setAction("member3.chat." + id);
        }
        surface = host.chatSurfaces().create(this, id, kind, this, this);
        detail.addView(surface.view());
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putString(ChatRoute.CONVERSATION_ID, conversation);
    }

    @Override protected void onDestroy() {
        if (pane != null) pane.close();
        if (this.host != null) {
            if (surface != null) { surface.close(); surface = null; }
            this.host.sessionStore().removeCleanup(this.logout);
        }
        super.onDestroy();
    }
}

