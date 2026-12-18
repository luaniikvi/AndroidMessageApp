package com.example.androidmessageapp.feature.conversations.ui;

import android.view.View;
import androidx.appcompat.widget.PopupMenu;
import android.view.ViewGroup;
import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.ViewModelProvider;
import androidx.lifecycle.ViewModelStore;
import com.example.androidmessageapp.feature.conversations.ConversationsHost;
import com.example.androidmessageapp.data.social.model.Conversation;
import com.example.androidmessageapp.core.contracts.Route;
import com.example.androidmessageapp.R;
import com.example.androidmessageapp.databinding.SocialListScreenBinding;
import java.util.function.Consumer;

/** Read-only inbox beside an open thread. Room ownership stays with the chat surface. */
public final class ConversationPane implements AutoCloseable {
    private final SocialListScreenBinding binding;
    private final ConversationAdapter adapter;
    private final InboxList list;
    private final ViewModelStore models = new ViewModelStore();
    private boolean closed;

    public ConversationPane(AppCompatActivity host, ConversationsHost graph, ViewGroup container,
                            String current, Consumer<String> select) {
        binding = SocialListScreenBinding.inflate(host.getLayoutInflater(), container, true);
        binding.toolbar.setTitle(R.string.messy_brand_name);
        binding.toolbar.setNavigationOnClickListener(v -> host.finish());
        // Scope subscriptions to the pane. A retained Activity store would keep them
        // alive after switching to a portrait layout with no list.
        ConversationsViewModel model = new ViewModelProvider(models,
                graph.factory(host, Route.of(Route.Name.Conversations, null)),
                host.getDefaultViewModelCreationExtras())
                .get(ConversationsViewModel.class);
        adapter = new ConversationAdapter(graph, new ConversationAdapter.Actions() {
            @Override public void open(Conversation item) {
                if (closed || graph.isClosed() || host.isFinishing() || item.preferences.hidden) return;
                select.accept(item.id);
                adapter.select(item.id);
            }
            @Override public PopupMenu options(View anchor, Conversation item) { return null; }
        }, InboxList.Mode.PANE);
        adapter.select(current);
        list = new InboxList(host, binding, model, adapter, InboxList.Mode.PANE);
    }

    public void select(String id) { if (!closed) adapter.select(id); }

    @Override public void close() {
        if (closed) return;
        closed = true;
        list.close();
        models.clear();
        View root = binding.getRoot();
        if (root.getParent() instanceof ViewGroup) ((ViewGroup) root.getParent()).removeView(root);
    }
}
