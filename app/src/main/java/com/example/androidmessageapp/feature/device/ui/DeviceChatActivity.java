package com.example.androidmessageapp.feature.device.ui;

import com.example.androidmessageapp.feature.device.ChatRoute;
import com.example.androidmessageapp.feature.device.DeviceHost;
import android.content.Context;
import android.content.Intent;
import com.example.androidmessageapp.R;
import android.view.ViewGroup;
import com.example.androidmessageapp.feature.chat.ui.ChatSurface;
import com.example.androidmessageapp.feature.chat.ui.ChatCallHistory;
import com.example.androidmessageapp.core.contracts.Route;
import com.example.androidmessageapp.data.social.model.Conversation;
import com.example.androidmessageapp.core.contracts.ApiError;
import com.example.androidmessageapp.core.contracts.Callback;
import com.example.androidmessageapp.core.contracts.Subscription;
import com.example.androidmessageapp.feature.conversations.ConversationsHost;
import com.example.androidmessageapp.feature.conversations.ConversationsRuntime;
import com.example.androidmessageapp.feature.conversations.ui.ConversationPane;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import androidx.activity.ComponentActivity;
import androidx.activity.OnBackPressedCallback;
import androidx.core.view.WindowCompat;
import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import java.util.UUID;
import com.example.androidmessageapp.core.contracts.ChatSurfaceFactory;

public final class DeviceChatActivity
extends AppCompatActivity {
    private final Runnable logout = () -> this.runOnUiThread(() -> ((DeviceChatActivity)this).finish());
    private DeviceHost host;
    private String conversation;
    private ChatSurfaceFactory.ChatSurface surface;
    private ChatSurfaceFactory.Host kind;
    private Subscription historyRequest = Subscription.NONE;
    private Subscription titleRequest = Subscription.NONE;
    private String sessionId;

    private ConversationPane pane;
    private ViewGroup detail;
    private ViewGroup threads;
    private final OnBackPressedCallback backToInbox = new OnBackPressedCallback(false) {
        @Override public void handleOnBackPressed() { showInbox(); }
    };

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        EdgeToEdge.enable((ComponentActivity)this);
        if (!(this.getApplication() instanceof DeviceHost)) {
            this.finish();
            return;
        }
        this.host = (DeviceHost)this.getApplication();
        this.host.sessionStore().addCleanup(this.logout);
        sessionId = host.sessionStore().snapshot().sessionId;
        conversation = getIntent().getStringExtra(ChatRoute.CONVERSATION_ID);
        if (state != null) conversation = state.getString(ChatRoute.CONVERSATION_ID, conversation);
        if (!validRoom(conversation) || !currentSession()
                || (state != null && !sessionId.equals(state.getString("chat_session")))) {
            finish();
            return;
        }
        kind = ((Build.VERSION.SDK_INT >= 31 && isLaunchedFromBubble())
                || getIntent().getBooleanExtra("bubble", false))
                ? ChatSurfaceFactory.Host.BUBBLE : ChatSurfaceFactory.Host.MAIN;
        boolean bubble = kind == ChatSurfaceFactory.Host.BUBBLE;
        setContentView(bubble ? R.layout.bubble_chat : R.layout.device_chat);
        detail = findViewById(R.id.chat_detail);
        threads = findViewById(R.id.threads);
        if (threads != null && threads.getVisibility() != View.GONE) {
            ConversationsHost graph = ConversationsRuntime.current();
            if (kind == ChatSurfaceFactory.Host.MAIN && graph != null && !graph.isClosed()
                    && getResources().getConfiguration().screenWidthDp >= 600) {
                pane = new ConversationPane(this, graph, threads, conversation,
                        id -> openRoom(ChatRoute.intent(this, id)));
            } else {
                threads.setVisibility(View.GONE);
            }
        }
        if (bubble) getOnBackPressedDispatcher().addCallback(this, backToInbox);
        if (bubble && state != null && state.getBoolean("bubble_inbox")) showInbox();
        else display(conversation);
        View window = this.<android.view.ViewGroup>findViewById(android.R.id.content).getChildAt(0);
        ViewCompat.setOnApplyWindowInsetsListener(window, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout() | WindowInsetsCompat.Type.ime());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
    }

    private static boolean validRoom(String id) {
        if (id == null) return false;
        try { return UUID.fromString(id).toString().equalsIgnoreCase(id); }
        catch (IllegalArgumentException invalid) { return false; }
    }

    private boolean currentSession() {
        return sessionId != null && sessionId.equals(host.sessionStore().snapshot().sessionId)
                && host.sessionStore().token() != null;
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (kind == ChatSurfaceFactory.Host.BUBBLE && intent.getBooleanExtra("bubble", false)) {
            selectBubbleRoom(intent.getStringExtra(ChatRoute.CONVERSATION_ID));
        } else if (kind == ChatSurfaceFactory.Host.MAIN && !intent.getBooleanExtra("bubble", false)) {
            openRoom(intent);
        }
    }

    private void openRoom(Intent intent) {
        String id = intent.getStringExtra(ChatRoute.CONVERSATION_ID);
        if (isFinishing() || !validRoom(id) || id.equals(conversation)) return;
        if (!currentSession()) { finish(); return; }
        setIntent(intent);
        display(id);
        if (pane != null) pane.select(id);
    }

    private void hideKeyboard() {
        WindowCompat.getInsetsController(getWindow(), detail).hide(WindowInsetsCompat.Type.ime());
        if (getCurrentFocus() != null) getCurrentFocus().clearFocus();
    }

    private void showInbox() {
        ConversationsHost graph = ConversationsRuntime.current();
        if (!currentSession() || graph == null || graph.isClosed()) { finish(); return; }
        hideKeyboard();
        // Release the room lease so messages arriving behind the list stay unread.
        closeRoom();
        backToInbox.setEnabled(false);
        detail.setVisibility(View.GONE);
        if (pane == null) pane = new ConversationPane(this, graph, threads, conversation, this::selectBubbleRoom);
        threads.setVisibility(View.VISIBLE);
    }

    private void selectBubbleRoom(String id) {
        if (isFinishing() || !validRoom(id) || !currentSession()) return;
        if (surface != null && id.equals(conversation)) return;
        hideKeyboard();
        setIntent(new Intent(getIntent()).putExtra(ChatRoute.CONVERSATION_ID, id));
        if (pane != null) pane.select(id);
        display(id);
    }

    private void closeRoom() {
        historyRequest.close();
        titleRequest.close();
        titleRequest = Subscription.NONE;
        if (surface != null) {
            surface.close();
            surface = null;
        }
    }

    private void display(String id) {
        closeRoom();
        if (kind == ChatSurfaceFactory.Host.BUBBLE) {
            threads.setVisibility(View.GONE);
            detail.setVisibility(View.VISIBLE);
            backToInbox.setEnabled(true);
        }
        conversation = id;
        surface = host.chatSurfaces().create(this, id, kind, this, this);
        detail.addView(surface.view(), ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        // The inbox pane already owns the back arrow in the two-column layout.
        if (kind == ChatSurfaceFactory.Host.MAIN && pane != null) {
            View back = surface.view().findViewById(R.id.chat_back);
            if (back != null) back.setVisibility(View.GONE);
        }
        loadDetails(id);
    }

    @Override protected void onRestart() {
        super.onRestart();
        if (surface != null) loadDetails(conversation);
    }

    private void loadDetails(String id) {
        historyRequest.close();
        titleRequest.close();
        ConversationsHost graph = ConversationsRuntime.current();
        if (!(surface instanceof ChatSurface) || graph == null || graph.isClosed()) return;
        ChatSurface owner = (ChatSurface) surface;
        java.util.function.Consumer<com.example.androidmessageapp.feature.conversations.data.TimelineDetails.Snapshot> update = snapshot -> {
            if (!owns(owner, graph)) return;
            if (snapshot == null) { finish(); return; }
              // Call rows use the same ChatCallHistory projection for direct and group
              // conversations. The chat surface and preview therefore render one card
              // implementation and one timestamp/interleave policy.
              owner.showCallHistory(ChatCallHistory.rows(this, graph.actorId(), id, snapshot.calls), () -> {
                  if (owns(owner, graph)) graph.navigator().open(Route.of(Route.Name.CallHistory, id));
              });
              if (!snapshot.direct) owner.showGroupMembers(snapshot.names);
        };
        owner.allowCallBack(graph.conversations().timeline.canCallBack(id));
        Subscription known = graph.conversations().timeline.watch(id, null, update);
        historyRequest = known == null ? Subscription.NONE : known;
        titleRequest = graph.conversations().getFresh(id, new Callback<Conversation>() {
            @Override public void onSuccess(Conversation value) {
                if (!owns(owner, graph) || !id.equals(value.id)) return;
                boolean direct = value.peer != null;
                Route details = direct ? Route.of(Route.Name.Profile, value.peer.id)
                        : Route.of(Route.Name.GroupDetails, id);
                owner.showDetails(value.title, direct, () -> {
                    if (owns(owner, graph)) graph.navigator().open(details);
                }, () -> {
                    if (owns(owner, graph)) graph.navigator().open(Route.of(Route.Name.CreatePoll, id));
                });
                if (direct) owner.setDirectBlocked(value.peer.blocked);
                if (known == null) historyRequest = graph.conversations().timeline.watch(id, direct, update);
            }
            @Override public void onError(ApiError error) {
                if (error.accessLost() && owns(owner, graph)) {
                    graph.conversations().timeline.forget(id);
                    finish();
                }
            }
        });
    }

    private boolean owns(ChatSurface owner, ConversationsHost graph) {
        return surface == owner && !isFinishing() && !isDestroyed() && !graph.isClosed() && currentSession();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putString(ChatRoute.CONVERSATION_ID, conversation);
        state.putString("chat_session", sessionId);
        state.putBoolean("bubble_inbox", kind == ChatSurfaceFactory.Host.BUBBLE && surface == null);
    }

    @Override protected void onDestroy() {
        closeRoom();
        if (pane != null) pane.close();
        if (this.host != null) {
            this.host.sessionStore().removeCleanup(this.logout);
        }
        super.onDestroy();
    }
}

