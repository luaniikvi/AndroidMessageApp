package com.example.androidmessageapp.feature.conversations.ui;

import android.content.Intent;
import android.view.View;
import android.view.ViewGroup;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.PopupMenu;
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
 * {@link #close()} detaches every observer when another destination is selected.
 */
public final class ConversationsTab implements AutoCloseable {
    private static final int NEW_DIRECT = 10, NEW_GROUP = 11, HIDDEN = 12;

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
        binding.toolbar.setTitle(R.string.messy_brand_name);
        binding.toolbar.setLogo(R.drawable.messy_toolbar_logo);
        binding.toolbar.setTitleTextAppearance(host, R.style.Messy_Text_Display);
        binding.toolbar.setNavigationIcon(null);
        if (graph.demo()) binding.toolbar.setSubtitle(R.string.social_demo);
        model = new ViewModelProvider(host, graph.factory(host,
                Route.of(Route.Name.Conversations, null))).get(ConversationsViewModel.class);
        ConversationAdapter adapter = new ConversationAdapter(graph.attachments(), new ConversationAdapter.Actions() {
            public void open(Conversation c) { if (!closed && !graph.isClosed()) model.open(c); }
            public void options(View anchor, Conversation c) { ConversationsTab.this.options(anchor, c); }
        }, true);
        binding.toolbar.getMenu().add(0, NEW_DIRECT, 0, R.string.social_new_direct)
                .setIcon(R.drawable.messy_ic_plus).setShowAsAction(android.view.MenuItem.SHOW_AS_ACTION_IF_ROOM);
        binding.toolbar.getMenu().add(0, NEW_GROUP, 1, R.string.social_new_group);
        binding.toolbar.getMenu().add(0, HIDDEN, 2, R.string.social_hidden);
        binding.toolbar.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case NEW_DIRECT: pickDirect(); return true;
                case NEW_GROUP: host.startActivity(new Intent(host, CreateGroupActivity.class)); return true;
                case HIDDEN: toggleHidden(item); return true;
                default: return false;
            }
        });
        list = new InboxList(host, binding, model, adapter, true);

    }

    public View root() { return binding.getRoot(); }

    private void pickDirect() {
        if (host instanceof com.example.androidmessageapp.navigation.ShellActivity) {
            ((com.example.androidmessageapp.navigation.ShellActivity) host).openPeopleSearch();
        }
    }

    private void toggleHidden(android.view.MenuItem item) {
        model.hidden(!model.isHidden());
        list.syncFilter();
        binding.toolbar.setTitle(model.isHidden() ? R.string.social_hidden : R.string.messy_brand_name);
        item.setTitle(model.isHidden() ? R.string.social_show_all : R.string.social_hidden);
    }

    private void options(View anchor, Conversation c) {
        PopupMenu menu = new PopupMenu(host, anchor);
        menu.getMenu().add(0, 1, 0, c.preferences.pinned ? R.string.social_unpin : R.string.social_pin);
        menu.getMenu().add(0, 2, 1, c.preferences.hidden ? R.string.social_unhide : R.string.social_hide);
        menu.getMenu().add(0, 3, 2, c.preferences.muted ? R.string.social_unmute : R.string.social_mute);
        if ("GROUP".equals(c.type)) {
            menu.getMenu().add(0, 4, 3, R.string.social_group_details);
            menu.getMenu().add(0, 5, 4, R.string.social_create_poll);
        } else {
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
        menu.show();
    }

    @Override public void close() {
        if (closed) return;
        closed = true;
        list.close();
        View root = binding.getRoot();
        if (root.getParent() instanceof ViewGroup) ((ViewGroup) root.getParent()).removeView(root);
    }
}
