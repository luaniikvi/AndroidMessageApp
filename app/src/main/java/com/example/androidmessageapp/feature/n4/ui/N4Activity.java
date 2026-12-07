package com.example.androidmessageapp.feature.n4.ui;

import android.content.*;
import android.os.Bundle;
import android.view.View;
import androidx.activity.EdgeToEdge;
import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.*;
import com.example.androidmessageapp.R;
import com.example.androidmessageapp.databinding.N4ListScreenBinding;
import com.example.androidmessageapp.foundation.contracts.Route;
import com.example.androidmessageapp.feature.n4.*;
import com.example.androidmessageapp.feature.conversations.ui.ConversationsScreen;
import com.example.androidmessageapp.feature.groups.ui.GroupScreen;
import com.example.androidmessageapp.feature.polls.ui.*;
import com.example.androidmessageapp.feature.calls.ui.*;

/** Host only for factories registered by N4. Global navigation remains owned by the injected Navigator. */
public final class N4Activity extends AppCompatActivity {
    private N4Graph graph;
    private N4Screen screen;
    private Route route;
    public static Intent intent(Context context, Route route) {
        return new Intent(context, N4Activity.class).putExtra("route", route.name.name()).putExtra("id", route.id).putExtra("mode", route.mode);
    }
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state); EdgeToEdge.enable(this); graph = N4Feature.current();
        getWindow().setBackgroundDrawable(null);
        if (graph == null || graph.isClosed()) { missing(); return; }
        try { route = new Route(Route.Name.valueOf(getIntent().getStringExtra("route")), getIntent().getStringExtra("id"), getIntent().getStringExtra("mode")); }
        catch (RuntimeException e) { finish(); return; }
        graph.valid.observe(this, valid -> { if (!Boolean.TRUE.equals(valid)) { setContentView(new android.widget.FrameLayout(this)); finish(); } });
        switch (route.name) {
            case Conversations: case PickConversation: screen = new ConversationsScreen(this, graph, route); break;
            case GroupDetails: screen = new GroupScreen(this, graph, route); break;
            case CreatePoll: screen = new CreatePollScreen(this, graph, route); break;
            case PollDetails: screen = new PollScreen(this, graph, route); break;
            case StartCall: case Call: screen = new CallScreen(this, graph, route); break;
            case CallHistory: screen = new CallHistoryScreen(this, graph, route); break;
            default: finish();
        }
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() { finish(); }
        });
    }
    public void content(View view) {
        setContentView(view);
        getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(com.google.android.material.color.MaterialColors.getColor(view, com.google.android.material.R.attr.colorSurface)));
        ViewCompat.setOnApplyWindowInsetsListener(view, (root, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime()); root.setPadding(bars.left, bars.top, bars.right, Math.max(bars.bottom, ime.bottom)); return insets;
        });
    }
    private void missing() {
        N4ListScreenBinding binding = N4ListScreenBinding.inflate(getLayoutInflater()); content(binding.getRoot());
        binding.toolbar.setTitle(R.string.n4_conversations); binding.toolbar.setNavigationOnClickListener(v -> finish());
        Ui.visible(binding.searchBox, false); Ui.visible(binding.empty, true); binding.empty.setText(R.string.n4_missing_integration);
    }
    @Override protected void onStart() { super.onStart(); if (graph != null && !graph.isClosed()) graph.hostVisible(true); if (screen != null) screen.onStart(); }
    @Override protected void onStop() { if (screen != null) screen.onStop(); if (graph != null && !graph.isClosed()) graph.hostVisible(false); super.onStop(); }
    @Override protected void onDestroy() {
        if (screen != null) screen.close();
        if (isFinishing() && route != null && route.name == Route.Name.PickConversation) N4Feature.deliverPicker(route.id, null);
        super.onDestroy();
    }
}
