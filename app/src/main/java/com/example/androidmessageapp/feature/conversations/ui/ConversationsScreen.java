package com.example.androidmessageapp.feature.conversations.ui;

import android.content.Intent;
import android.view.*;
import com.example.androidmessageapp.databinding.MessyInboxBinding;
import androidx.appcompat.widget.PopupMenu;
import com.example.androidmessageapp.feature.device.ui.BubbleLauncher;
import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.ViewModelProvider;
import com.example.androidmessageapp.R;
import com.example.androidmessageapp.databinding.SocialListScreenBinding;
import com.example.androidmessageapp.core.contracts.*;
import com.example.androidmessageapp.feature.conversations.groups.ui.*;
import com.example.androidmessageapp.feature.conversations.ConversationsHost;
import com.example.androidmessageapp.data.social.model.Conversation;
import com.example.androidmessageapp.core.ui.*;
import java.util.ArrayList;

public final class ConversationsScreen implements SocialScreen {
    private final SocialListScreenBinding binding;
    private final InboxList list;
    public ConversationsScreen(AppCompatActivity activity, ConversationsHost graph, Route route) {
        binding = SocialListScreenBinding.inflate(activity.getLayoutInflater());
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
        if (picker) {
            binding.toolbar.setTitle(R.string.social_pick_conversation);
            binding.toolbar.setNavigationOnClickListener(v -> activity.finish());
        }
        if (graph.demo() && !picker) binding.toolbar.setSubtitle(R.string.social_demo);
        ConversationAdapter adapter = new ConversationAdapter(graph, new ConversationAdapter.Actions() {
            public void open(Conversation c) {
                if (activity.isFinishing() || graph.isClosed()) return;
                if (picker) {
                    graph.deliverPicker(route.id, c.id);
                    activity.finish();
                } else vm.open(c);
            }
            public PopupMenu options(View anchor, Conversation c) {
                if (picker) return null;
                PopupMenu menu = new PopupMenu(activity, anchor);
                BubbleLauncher.addTo(menu, activity, c.id, c.title);
                menu.getMenu().add(0, 1, 0, c.preferences.pinned ? R.string.social_unpin : R.string.social_pin);
                menu.getMenu().add(0, 2, 1, c.preferences.hidden ? R.string.social_unhide : R.string.social_hide);
                menu.getMenu().add(0, 3, 2, c.preferences.muted ? R.string.social_unmute : R.string.social_mute);
                if (c.type.equals("GROUP")) { menu.getMenu().add(0, 4, 3, R.string.social_group_details); menu.getMenu().add(0, 5, 4, R.string.social_create_poll); }
                else if (!c.peer.blocked) { menu.getMenu().add(0, 6, 3, R.string.social_audio_call); menu.getMenu().add(0, 7, 4, R.string.social_video_call); }
                menu.getMenu().add(0, 8, 5, R.string.social_history);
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
                }); return menu;
            }
        }, picker ? InboxList.Mode.PICKER : InboxList.Mode.SCREEN);
        binding.toolbar.getMenu().add(0, InboxList.MORE, 0, R.string.social_more).setVisible(false);
        if (!picker) {
            binding.toolbar.getMenu().add(0, InboxList.NEW_DIRECT, 1, R.string.social_new_direct)
                    .setIcon(R.drawable.messy_ic_plus).setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM);
            binding.toolbar.getMenu().add(0, InboxList.NEW_GROUP, 2, R.string.social_new_group);
            binding.toolbar.getMenu().add(0, 14, 4, R.string.social_history);
        }
        list = new InboxList(activity, binding, vm, adapter, picker ? InboxList.Mode.PICKER : InboxList.Mode.SCREEN);
        binding.toolbar.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case 15: graph.navigator().open(Route.of(Route.Name.People, null)); break;
                case 16: graph.navigator().open(Route.of(Route.Name.Profile, graph.actorId())); break;
                case InboxList.MORE: vm.more(); break;
                case InboxList.NEW_DIRECT: if (activity.getSupportFragmentManager().findFragmentByTag("social_direct") == null) PeopleDialog.create("social_direct_result", false, 1, new ArrayList<>(), new ArrayList<>()).show(activity.getSupportFragmentManager(), "social_direct"); break;
                case InboxList.NEW_GROUP: activity.startActivity(new Intent(activity, CreateGroupActivity.class)); break;
                case 14: graph.navigator().open(Route.of(Route.Name.CallHistory, null)); break;
            } return true;
        });
        activity.getSupportFragmentManager().setFragmentResultListener("social_direct_result", activity, (key, result) -> { ArrayList<String> ids = result.getStringArrayList(PeopleDialog.RESULT_IDS); if (ids != null && !ids.isEmpty()) vm.direct(ids.get(0)); });
    }
    @Override public void close() { list.close(); }
}
