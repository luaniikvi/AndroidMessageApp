package com.example.androidmessageapp.feature.conversations.ui;

import android.content.Intent;
import android.view.View;
import android.view.ViewGroup;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.PopupMenu;
import com.example.androidmessageapp.feature.device.ui.BubbleLauncher;
import androidx.lifecycle.ViewModelProvider;
import com.example.androidmessageapp.R;
import com.example.androidmessageapp.core.contracts.Route;
import com.example.androidmessageapp.data.social.model.Conversation;
import com.example.androidmessageapp.databinding.SocialListScreenBinding;
import com.example.androidmessageapp.feature.conversations.ConversationsHost;
import com.example.androidmessageapp.feature.conversations.groups.ui.CreateGroupActivity;

/**
 * The conversation list as an embeddable tab surface. It owns the list, its menu and its options
 * popup so the launcher can show the inbox in the first tab without duplicating that logic, and
 * {@link #close()} detaches every observer when the host session ends.
 */
public final class ConversationsTab implements AutoCloseable {
    private final AppCompatActivity host;
    private final ConversationsHost graph;
    private final SocialListScreenBinding binding;
    private final ConversationsViewModel model;
    private final InboxList list;
    private boolean closed;

    public ConversationsTab(AppCompatActivity host, ConversationsHost graph, ViewGroup container) {
        this.host = host;
        this.graph = graph;
        binding = SocialListScreenBinding.inflate(host.getLayoutInflater(), container, true);
        android.content.res.Configuration screen = host.getResources().getConfiguration();
        if (screen.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
                && screen.screenWidthDp >= 700 && screen.fontScale <= 1.2f) {
            // Share a row on wide screens. Keep the filters horizontally scrollable.
            android.widget.LinearLayout row = new android.widget.LinearLayout(host);
            row.setGravity(android.view.Gravity.CENTER_VERTICAL);
            ViewGroup root = binding.getRoot();
            int index = root.indexOfChild(binding.searchBox);
            root.removeView(binding.searchBox);
            root.removeView(binding.inboxFilters);
            android.widget.LinearLayout.LayoutParams search =
                    (android.widget.LinearLayout.LayoutParams) binding.searchBox.getLayoutParams();
            search.width = 0;
            search.weight = 1;
            row.addView(binding.searchBox, search);
            row.addView(binding.inboxFilters, new android.widget.LinearLayout.LayoutParams(
                    (int) (340 * host.getResources().getDisplayMetrics().density), ViewGroup.LayoutParams.WRAP_CONTENT));
            root.addView(row, index, new android.widget.LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        if (graph.demo()) binding.toolbar.setSubtitle(R.string.social_demo);
        model = new ViewModelProvider(host, graph.factory(host,
                Route.of(Route.Name.Conversations, null))).get(ConversationsViewModel.class);
        ConversationAdapter adapter = new ConversationAdapter(graph, new ConversationAdapter.Actions() {
            public void open(Conversation c) { if (!closed && !graph.isClosed()) model.open(c); }
            public PopupMenu options(View anchor, Conversation c) { return ConversationsTab.this.options(anchor, c); }
        }, InboxList.Mode.TAB);
        binding.toolbar.getMenu().add(0, InboxList.NEW_DIRECT, 0, R.string.social_new_direct)
                .setIcon(R.drawable.messy_ic_plus).setShowAsAction(android.view.MenuItem.SHOW_AS_ACTION_IF_ROOM);
        binding.toolbar.getMenu().add(0, InboxList.NEW_GROUP, 1, R.string.social_new_group);
        binding.toolbar.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case InboxList.NEW_DIRECT: pickDirect(); return true;
                case InboxList.NEW_GROUP: host.startActivity(new Intent(host, CreateGroupActivity.class)); return true;
                default: return false;
            }
        });
        list = new InboxList(host, binding, model, adapter, InboxList.Mode.TAB);
    }

    public View root() { return binding.getRoot(); }

    public void setActive(boolean active) { list.setActive(active); }

    private void pickDirect() {
        if (host instanceof com.example.androidmessageapp.navigation.ShellActivity) {
            ((com.example.androidmessageapp.navigation.ShellActivity) host).openPeopleSearch();
        }
    }

    private PopupMenu options(View anchor, Conversation c) {
        PopupMenu menu = new PopupMenu(host, anchor);
        BubbleLauncher.addTo(menu, host, c.id, c.title);
        menu.getMenu().add(0, 1, 0, c.preferences.pinned ? R.string.social_unpin : R.string.social_pin);
        menu.getMenu().add(0, 2, 1, c.preferences.hidden ? R.string.social_unhide : R.string.social_hide);
        menu.getMenu().add(0, 3, 2, c.preferences.muted ? R.string.social_unmute : R.string.social_mute);
        if ("GROUP".equals(c.type)) {
            menu.getMenu().add(0, 4, 3, R.string.social_group_details);
            menu.getMenu().add(0, 5, 4, R.string.social_create_poll);
        } else if (!c.peer.blocked) {
            menu.getMenu().add(0, 6, 3, R.string.social_audio_call);
            menu.getMenu().add(0, 7, 4, R.string.social_video_call);
        }
        menu.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case 1: model.preference(c, "pinned", !c.preferences.pinned); break;
                case 2: model.preference(c, "hidden", !c.preferences.hidden); break;
                case 3: model.preference(c, "muted", !c.preferences.muted); break;
                case 4: graph.navigator().open(Route.of(Route.Name.GroupDetails, c.id)); break;
                case 5: graph.navigator().open(Route.of(Route.Name.CreatePoll, c.id)); break;
                case 6: case 7:
                    graph.navigator().open(new Route(Route.Name.StartCall, c.id,
                            item.getItemId() == 6 ? "AUDIO" : "VIDEO"));
                    break;
                default: return false;
            }
            return true;
        });
        return menu;
    }

    @Override public void close() {
        if (closed) return;
        closed = true;
        list.close();
        View root = binding.getRoot();
        if (root.getParent() instanceof ViewGroup) ((ViewGroup) root.getParent()).removeView(root);
    }
}
