package com.example.androidmessageapp.feature.conversations.ui;

import android.view.View;
import android.view.ViewGroup;
import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.ViewModelProvider;
import androidx.lifecycle.ViewModelStore;
import com.example.androidmessageapp.feature.conversations.ConversationsHost;
import com.example.androidmessageapp.feature.n4.model.Conversation;
import com.example.androidmessageapp.foundation.contracts.Route;
import com.example.androidmessageapp.foundation.ui.R;
import com.example.androidmessageapp.foundation.ui.databinding.N4ListScreenBinding;
import java.util.function.Consumer;

/** Read-only inbox beside an open thread. Room ownership stays with the chat surface. */
public final class ConversationPane implements AutoCloseable {
    private final N4ListScreenBinding binding;
    private final ConversationAdapter adapter;
    private final InboxList list;
    private final ViewModelStore models = new ViewModelStore();
    private boolean closed;

    public ConversationPane(AppCompatActivity host, ConversationsHost graph, ViewGroup container,
                            String current, Consumer<String> select) {
        binding = N4ListScreenBinding.inflate(host.getLayoutInflater(), container, true);
        binding.toolbar.setTitle(R.string.messy_brand_name);
        binding.toolbar.setNavigationOnClickListener(v -> host.finish());
        // Scope subscriptions to the pane. A retained Activity store would keep them
        // alive after switching to a portrait layout with no list.
        ConversationsViewModel model = new ViewModelProvider(models,
                graph.factory(host, Route.of(Route.Name.Conversations, null)),
                host.getDefaultViewModelCreationExtras())
                .get(ConversationsViewModel.class);
        adapter = new ConversationAdapter(graph.attachments(), new ConversationAdapter.Actions() {
            @Override public void open(Conversation item) {
                if (closed || graph.isClosed() || host.isFinishing() || item.preferences.hidden) return;
                select.accept(item.id);
                adapter.select(item.id);
            }
            @Override public void options(View anchor, Conversation item) { }
        }, true);
        adapter.select(current);
        list = new InboxList(host, binding, model, adapter, false);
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
