package com.example.androidmessageapp.feature.conversations.ui;

import android.content.Intent;
import android.view.*;
import com.example.androidmessageapp.foundation.ui.databinding.MessyInboxBinding;
import androidx.appcompat.widget.PopupMenu;
import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.ViewModelProvider;
import com.example.androidmessageapp.foundation.ui.R;
import com.example.androidmessageapp.foundation.ui.databinding.N4ListScreenBinding;
import com.example.androidmessageapp.foundation.contracts.*;
import com.example.androidmessageapp.feature.groups.ui.*;
import com.example.androidmessageapp.feature.conversations.ConversationsHost;
import com.example.androidmessageapp.feature.n4.model.Conversation;
import com.example.androidmessageapp.feature.n4.ui.*;
import java.util.ArrayList;

public final class ConversationsScreen implements N4Screen {
    private final N4ListScreenBinding binding;
    public ConversationsScreen(AppCompatActivity activity, ConversationsHost graph, Route route) {
        binding = N4ListScreenBinding.inflate(activity.getLayoutInflater());
        if (route.name == Route.Name.PickConversation) {
            Ui.content(activity, binding.getRoot());
        } else {
            MessyInboxBinding inbox = MessyInboxBinding.inflate(activity.getLayoutInflater());
            inbox.listHost.addView(binding.getRoot());
            inbox.destinations.setOnItemSelectedListener(item -> {
                int id = item.getItemId();
                if (id == R.id.nav_contacts) graph.navigator().open(Route.of(Route.Name.People, null));
                if (id == R.id.nav_calls) graph.navigator().open(Route.of(Route.Name.CallHistory, null));
                if (id == R.id.nav_me) graph.navigator().open(Route.of(Route.Name.Profile, graph.actorId()));
                return id == R.id.nav_inbox;
            });
            Ui.content(activity, inbox.getRoot());
            binding.toolbar.setTitleTextColor(activity.getColor(R.color.messy_ink));
            binding.toolbar.getMenu().add(0, 15, 5, R.string.messy_contacts);
            binding.toolbar.getMenu().add(0, 16, 6, R.string.messy_me);
        }
        ConversationsViewModel vm = new ViewModelProvider(activity, graph.factory(activity, route)).get(ConversationsViewModel.class);
        boolean picker = route.name == Route.Name.PickConversation;
        binding.toolbar.setTitle(picker ? R.string.n4_pick_conversation : vm.isHidden() ? R.string.n4_hidden : R.string.messy_brand_name); binding.toolbar.setNavigationOnClickListener(v -> activity.finish());
        if (graph.demo() && !picker) binding.toolbar.setSubtitle(R.string.n4_demo);
        ConversationAdapter adapter = new ConversationAdapter(graph.attachments(), new ConversationAdapter.Actions() {
            public void open(Conversation c) { if (picker) { graph.deliverPicker(route.id, c.id); activity.finish(); } else vm.open(c); }
            public void options(View anchor, Conversation c) {
                if (picker) return;
                PopupMenu menu = new PopupMenu(activity, anchor);
                menu.getMenu().add(0, 1, 0, c.preferences.pinned ? R.string.n4_unpin : R.string.n4_pin);
                menu.getMenu().add(0, 2, 1, c.preferences.hidden ? R.string.n4_unhide : R.string.n4_hide);
                menu.getMenu().add(0, 3, 2, c.preferences.muted ? R.string.n4_unmute : R.string.n4_mute);
                if (c.type.equals("GROUP")) { menu.getMenu().add(0, 4, 3, R.string.n4_group_details); menu.getMenu().add(0, 5, 4, R.string.n4_create_poll); }
                else { menu.getMenu().add(0, 6, 3, R.string.n4_audio_call); menu.getMenu().add(0, 7, 4, R.string.n4_video_call); }
                menu.getMenu().add(0, 8, 5, R.string.n4_history);
                menu.setOnMenuItemClickListener(item -> {
                    switch (item.getItemId()) {
                        case 1: vm.preference(c, "pinned", !c.preferences.pinned); break;
                        case 2: vm.preference(c, "hidden", !c.preferences.hidden); break;
                        case 3: vm.preference(c, "muted", !c.preferences.muted); break;
                        case 4: graph.navigator().open(Route.of(Route.Name.GroupDetails, c.id)); break;
                        case 5: graph.navigator().open(Route.of(Route.Name.CreatePoll, c.id)); break;
                        case 6: case 7: graph.navigator().open(new Route(Route.Name.StartCall, c.id, item.getItemId() == 6 ? "AUDIO" : "VIDEO")); break;
                        case 8: graph.navigator().open(Route.of(Route.Name.CallHistory, c.id)); break;
                    } return true;
                }); menu.show();
            }
        }, picker);
        Ui.list(binding.list, adapter, vm::more); Ui.status(binding, vm, activity, vm::refresh);
        Runnable render = () -> {
            java.util.List<ConversationAdapter.Row> rows = new java.util.ArrayList<>();
            for (Conversation c : vm.items.getValue()) rows.add(new ConversationAdapter.Row(c, c.peer == null ? null : vm.activity.getValue().get(c.peer.id)));
            adapter.submitList(rows); Ui.visible(binding.empty, rows.isEmpty() && vm.error.getValue() == null && !Boolean.TRUE.equals(vm.loading.getValue())); binding.empty.setText(vm.isSearching() ? R.string.n4_no_results : R.string.n4_empty_conversations);
        };
        vm.loading.observe(activity, loading -> render.run());
        vm.items.observe(activity, rows -> render.run()); vm.activity.observe(activity, values -> render.run());
        Ui.textChange(binding.search, text -> { binding.searchBox.setError(text.codePointCount(0, text.length()) > 100 ? activity.getString(R.string.n4_search_limit) : null); vm.search(text); });
        binding.toolbar.getMenu().add(0, 10, 0, R.string.n4_more);
        if (!picker) {
            binding.toolbar.getMenu().add(0, 11, 1, R.string.n4_new_direct)
                    .setIcon(R.drawable.messy_ic_plus).setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM);
            binding.toolbar.getMenu().add(0, 12, 2, R.string.n4_new_group);
            binding.toolbar.getMenu().add(0, 13, 3, vm.isHidden() ? R.string.n4_show_all : R.string.n4_hidden); binding.toolbar.getMenu().add(0, 14, 4, R.string.n4_history);
        }
        binding.toolbar.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case 15: graph.navigator().open(Route.of(Route.Name.People, null)); break;
                case 16: graph.navigator().open(Route.of(Route.Name.Profile, graph.actorId())); break;
                case 10: vm.more(); break;
                case 11: if (activity.getSupportFragmentManager().findFragmentByTag("n4_direct") == null) PeopleDialog.create("n4_direct_result", false, 1, new ArrayList<>(), new ArrayList<>()).show(activity.getSupportFragmentManager(), "n4_direct"); break;
                case 12: activity.startActivity(new Intent(activity, CreateGroupActivity.class)); break;
                case 13: vm.hidden(!vm.isHidden()); binding.toolbar.setTitle(vm.isHidden() ? R.string.n4_hidden : R.string.messy_brand_name); item.setTitle(vm.isHidden() ? R.string.n4_show_all : R.string.n4_hidden); break;
                case 14: graph.navigator().open(Route.of(Route.Name.CallHistory, null)); break;
            } return true;
        });
        activity.getSupportFragmentManager().setFragmentResultListener("n4_direct_result", activity, (key, result) -> { ArrayList<String> ids = result.getStringArrayList(PeopleDialog.RESULT_IDS); if (ids != null && !ids.isEmpty()) vm.direct(ids.get(0)); });
    }
    @Override public void close() { binding.list.setAdapter(null); binding.list.clearOnScrollListeners(); }
}
