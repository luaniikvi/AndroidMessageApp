package com.example.androidmessageapp.feature.conversations.ui;

import android.view.View;
import android.view.ViewGroup;
import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.ViewModelProvider;
import com.example.androidmessageapp.feature.conversations.ConversationsHost;
import com.example.androidmessageapp.feature.n4.model.Conversation;
import com.example.androidmessageapp.feature.n4.ui.Ui;
import com.example.androidmessageapp.foundation.contracts.Route;
import com.example.androidmessageapp.foundation.ui.R;
import com.example.androidmessageapp.foundation.ui.databinding.N4ListScreenBinding;
import java.util.ArrayList;
import java.util.function.Consumer;

/** Read-only inbox beside an open thread. Room ownership stays with the chat surface. */
public final class ConversationPane implements AutoCloseable {
    private final N4ListScreenBinding binding;
    private final ConversationAdapter adapter;

    public ConversationPane(AppCompatActivity host, ConversationsHost graph, ViewGroup container,
                            String current, Consumer<String> select) {
        binding = N4ListScreenBinding.inflate(host.getLayoutInflater(), container, true);
        binding.toolbar.setTitle(R.string.messy_brand_name);
        binding.toolbar.setNavigationOnClickListener(v -> host.finish());
        ConversationsViewModel model = new ViewModelProvider(host,
                graph.factory(host, Route.of(Route.Name.Conversations, null)))
                .get(ConversationsViewModel.class);
        adapter = new ConversationAdapter(graph.attachments(), new ConversationAdapter.Actions() {
            @Override public void open(Conversation item) {
                if (graph.isClosed() || host.isFinishing() || item.preferences.hidden) return;
                select.accept(item.id);
                adapter.select(item.id);
            }
            @Override public void options(View anchor, Conversation item) { }
        }, true);
        adapter.select(current);
        Ui.list(binding.list, adapter, model::more);
        Ui.status(binding, model, host, model::refresh);
        Ui.textChange(binding.search, model::search);
        Runnable render = () -> {
            ArrayList<ConversationAdapter.Row> rows = new ArrayList<>();
            for (Conversation c : model.items.getValue()) {
                if (!c.preferences.hidden) rows.add(new ConversationAdapter.Row(c,
                        c.peer == null ? null : model.activity.getValue().get(c.peer.id)));
            }
            binding.empty.setText(model.isSearching() ? R.string.n4_no_results : R.string.n4_empty_conversations);
            adapter.submitList(rows);
        };
        model.items.observe(host, items -> render.run());
        model.activity.observe(host, values -> render.run());
    }

    @Override public void close() {
        binding.list.clearOnScrollListeners();
        binding.list.setAdapter(null);
    }
}
