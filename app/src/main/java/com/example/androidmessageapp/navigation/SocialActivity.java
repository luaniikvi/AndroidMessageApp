package com.example.androidmessageapp.navigation;

import android.content.*;
import android.os.Bundle;
import android.view.View;
import androidx.activity.EdgeToEdge;
import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;
import com.example.androidmessageapp.R;
import com.example.androidmessageapp.databinding.SocialListScreenBinding;
import com.example.androidmessageapp.core.contracts.Route;
import com.example.androidmessageapp.core.ui.SocialScreen;
import com.example.androidmessageapp.core.ui.Ui;
import com.example.androidmessageapp.di.*;
import com.example.androidmessageapp.feature.conversations.ui.ConversationsScreen;
import com.example.androidmessageapp.feature.conversations.groups.ui.GroupScreen;
import com.example.androidmessageapp.feature.conversations.polls.ui.*;
import com.example.androidmessageapp.feature.calls.ui.*;

/** Host only for factories registered by Social. Global navigation remains owned by the injected Navigator. */
public final class SocialActivity extends AppCompatActivity {
    private SocialGraph graph;
    private SocialScreen screen;
    private Route route;
    public static Intent intent(Context context, Route route) {
        return new Intent(context, SocialActivity.class).putExtra("route", route.name.name()).putExtra("id", route.id).putExtra("mode", route.mode);
    }
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state); EdgeToEdge.enable(this); graph = SocialFeature.current();
        getWindow().setBackgroundDrawable(null);
        if (graph == null || graph.isClosed()) { missing(); return; }
        try { route = new Route(Route.Name.valueOf(getIntent().getStringExtra("route")), getIntent().getStringExtra("id"), getIntent().getStringExtra("mode")); }
        catch (RuntimeException e) { finish(); return; }
        // Re-enter a live call instead of leaving the user at a permanently busy dial button.
        if (route.name == Route.Name.StartCall) {
            com.example.androidmessageapp.feature.calls.model.Call current = graph.calls().call.getValue();
            if (current != null && !current.ended() && current.canControl) {
                route = Route.of(Route.Name.Call, current.id);
                setIntent(intent(this, route));
            }
        }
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
    boolean showsCall() { return screen instanceof CallScreen; }
    public void content(View view) {
        Ui.content(this, view);
    }
    private void missing() {
        SocialListScreenBinding binding = SocialListScreenBinding.inflate(getLayoutInflater()); content(binding.getRoot());
        binding.toolbar.setTitle(R.string.social_conversations); binding.toolbar.setNavigationOnClickListener(v -> finish());
        Ui.visible(binding.searchBox, false); Ui.visible(binding.empty, true); binding.empty.setText(R.string.social_missing_integration);
    }
    @Override protected void onStart() { super.onStart(); if (graph != null && !graph.isClosed()) graph.hostVisible(true); if (screen != null) screen.onStart(); }
    @Override protected void onStop() { if (screen != null) screen.onStop(); if (graph != null && !graph.isClosed()) graph.hostVisible(false); super.onStop(); }
    @Override protected void onDestroy() {
        if (screen != null) screen.close();
        if (isFinishing() && route != null && route.name == Route.Name.PickConversation) SocialFeature.deliverPicker(route.id, null);
        super.onDestroy();
    }
}
