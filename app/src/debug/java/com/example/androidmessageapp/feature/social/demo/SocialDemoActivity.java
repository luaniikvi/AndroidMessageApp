package com.example.androidmessageapp.feature.social.demo;

import android.content.*;
import android.os.Bundle;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.*;
import com.example.androidmessageapp.foundation.ui.R;
import com.example.androidmessageapp.foundation.ui.databinding.SocialListScreenBinding;
import com.example.androidmessageapp.foundation.contracts.*;
import com.example.androidmessageapp.shell.social.*;
import com.example.androidmessageapp.feature.social.ui.*;
import com.example.androidmessageapp.shell.social.ui.*;
import org.json.JSONObject;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;

/** Separate debug-only launcher. Uses synthetic data without local authentication. */
public final class SocialDemoActivity extends AppCompatActivity {
    private static FakeHttpTransport transport;
    private SocialListScreenBinding binding;
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state); androidx.activity.EdgeToEdge.enable(this); getWindow().setBackgroundDrawable(null);
        binding = SocialListScreenBinding.inflate(getLayoutInflater()); setContentView(binding.getRoot()); binding.toolbar.setTitle(R.string.social_demo);
        getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(com.google.android.material.color.MaterialColors.getColor(binding.getRoot(), com.google.android.material.R.attr.colorSurface)));
        binding.toolbar.setNavigationIcon(null);
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(binding.getRoot(), (view, insets) -> { androidx.core.graphics.Insets bars = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars()); view.setPadding(bars.left, bars.top, bars.right, bars.bottom); return insets; });
        Ui.visible(binding.searchBox, false); Ui.visible(binding.empty, true); binding.empty.setText(R.string.social_loading);
        SocialGraph existing = SocialFeature.current();
        if (existing != null && !existing.isClosed()) {
            if (existing.demo) showHub(existing); else { binding.empty.setText(R.string.social_missing_integration); }
            return;
        }
        ExecutorService loader = Executors.newSingleThreadExecutor();
        loader.execute(() -> {
            try {
                JSONObject fixtures;
                try (InputStream stream = getAssets().open("social/fixtures.json"); ByteArrayOutputStream output = new ByteArrayOutputStream()) { byte[] bytes = new byte[8192]; int size; while ((size = stream.read(bytes)) != -1) output.write(bytes, 0, size); fixtures = new JSONObject(output.toString("UTF-8")); }
                runOnUiThread(() -> { if (!isDestroyed() && !isFinishing()) install(fixtures); });
            } catch (Exception e) { runOnUiThread(() -> binding.empty.setText(R.string.social_error_generic)); }
            finally { loader.shutdown(); }
        });
    }
    private void install(JSONObject fixtures) {
        try {
            SocialGraph existing = SocialFeature.current(); if (existing != null && !existing.isClosed()) { showHub(existing); return; }
            FakeRealtimeClient realtime = new FakeRealtimeClient(); transport = new FakeHttpTransport(fixtures, realtime);
            MutableLiveData<SessionProvider.SessionState> sessionState = new MutableLiveData<>(new SessionProvider.SessionState(FakeHttpTransport.ACTOR, "00000000-0000-4000-8000-000000000010", true));
            SessionProvider session = new SessionProvider() {
                public LiveData<SessionState> observeSession() { return sessionState; }
                public String getAccessToken() { return null; }
                public Subscription refreshOnce(Callback<SessionState> callback) { callback.onSuccess(sessionState.getValue()); return Subscription.NONE; }
                public void logout() { sessionState.setValue(new SessionState(null, null, false)); }
            };
            Context app = getApplicationContext(); Map<Route.Name, RouteRegistry.Entry> routes = new EnumMap<>(Route.Name.class); SocialFeature[] entry = new SocialFeature[1];
            Navigator navigator = new Navigator() {
                public void open(Route route) {
                    if (route.name == Route.Name.Chat) { Toast.makeText(app, R.string.social_demo_chat, Toast.LENGTH_LONG).show(); return; }
                    RouteRegistry.Entry factory = routes.get(route.name); if (factory != null) factory.open(route);
                }
                public void pickConversation(String requestId, PickResult callback) { entry[0].pickConversation(requestId, callback); }
            };
            AttachmentGateway attachments = new AttachmentGateway() {
                public Subscription uploadGroupAvatar(android.net.Uri uri, String conversationId, Callback<String> callback) { callback.onSuccess(UUID.randomUUID().toString()); return Subscription.NONE; }
                public Subscription loadAvatar(String id, android.widget.ImageView target) { target.setImageResource(R.drawable.social_ic_group); return Subscription.NONE; }
            };
            SocialGraph graph = SocialGraph.demo(this, session, transport, realtime, navigator, attachments, transport, FakeMediaEngine::new);
            entry[0] = SocialFeature.install(this, graph, (name, factory) -> { if (routes.put(name, factory) != null) throw new IllegalStateException("Duplicate route"); });
            FakeHttpTransport owned = transport; graph.valid.observeForever(new androidx.lifecycle.Observer<Boolean>() {
                public void onChanged(Boolean valid) { if (!Boolean.TRUE.equals(valid)) { owned.close(); graph.valid.removeObserver(this); } }
            }); showHub(graph);
        } catch (Exception e) { binding.empty.setText(R.string.social_error_generic); }
    }
    private void showHub(SocialGraph graph) {
        binding.empty.setText(R.string.social_demo_hub); Ui.visible(binding.action, true); binding.action.setText(R.string.social_conversations); binding.action.setOnClickListener(v -> graph.navigator.open(Route.of(Route.Name.Conversations, null)));
        binding.toolbar.getMenu().clear();
        binding.toolbar.getMenu().add(0, 1, 0, R.string.social_demo_open_poll); binding.toolbar.getMenu().add(0, 2, 1, R.string.social_demo_closed_poll); binding.toolbar.getMenu().add(0, 3, 2, R.string.social_history); binding.toolbar.getMenu().add(0, 4, 3, R.string.social_demo_incoming); binding.toolbar.getMenu().add(0, 5, 4, R.string.social_pick_conversation);
        binding.toolbar.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == 1 || item.getItemId() == 2) graph.navigator.open(Route.of(Route.Name.PollDetails, item.getItemId() == 1 ? "00000000-0000-4000-8000-000000000200" : "00000000-0000-4000-8000-000000000210"));
            if (item.getItemId() == 3) graph.navigator.open(Route.of(Route.Name.CallHistory, null));
            if (item.getItemId() == 4 && transport != null) {
                try { JSONObject call = transport.simulateIncoming(); Map<String, String> push = new HashMap<>(); push.put("version", "1"); push.put("type", "call.incoming"); push.put("eventId", UUID.randomUUID().toString()); push.put("callId", call.getString("id")); push.put("conversationId", call.getString("conversationId")); graph.incoming.handle(push); graph.navigator.open(Route.of(Route.Name.Call, call.getString("id"))); }
                catch (Exception e) { Toast.makeText(this, R.string.social_error_busy, Toast.LENGTH_SHORT).show(); }
            }
            if (item.getItemId() == 5) graph.navigator.pickConversation(UUID.randomUUID().toString(), id -> Toast.makeText(getApplicationContext(), id == null ? getString(R.string.social_picker_cancelled) : id, Toast.LENGTH_SHORT).show());
            return true;
        });
    }
}
