package com.example.androidmessageapp.feature.calls.ui;

import android.view.View;
import android.view.ViewGroup;
import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.Observer;
import androidx.lifecycle.ViewModelProvider;
import com.example.androidmessageapp.R;
import com.example.androidmessageapp.core.contracts.Route;
import com.example.androidmessageapp.core.ui.Ui;
import com.example.androidmessageapp.databinding.SocialListScreenBinding;
import com.example.androidmessageapp.feature.calls.CallsHost;
import java.util.ArrayList;
import java.util.List;

/**
 * Call history as an embeddable tab surface. Same rows and redial behaviour as the standalone
 * screen, but bound to the launcher tab so switching destinations does not open a new Activity.
 */
public final class CallHistoryTab implements AutoCloseable {
    private final AppCompatActivity host;
    private final SocialListScreenBinding binding;
    private final CallHistoryViewModel model;
    private final CallHistoryAdapter adapter;
    private final Observer<java.util.List<com.example.androidmessageapp.feature.calls.model.Call>> items;
    private final Observer<java.util.Map<String, com.example.androidmessageapp.data.social.model.Conversation>> destinations;
    private boolean closed;

    public CallHistoryTab(AppCompatActivity host, CallsHost graph, ViewGroup container) {
        this.host = host;
        binding = SocialListScreenBinding.inflate(host.getLayoutInflater(), container, true);
        binding.toolbar.setTitle(R.string.social_tab_calls);
        binding.toolbar.setNavigationIcon(null);
        Ui.visible(binding.searchBox, false);
        binding.empty.setText(R.string.call_history_empty);
        model = new ViewModelProvider(host, graph.factory(host,
                Route.of(Route.Name.CallHistory, null))).get(CallHistoryViewModel.class);
        adapter = new CallHistoryAdapter(graph.actorId(), graph.attachments(), c -> {
            if (closed || graph.isClosed()) return;
            graph.navigator().open(c.ended()
                    ? new Route(Route.Name.StartCall, c.conversationId, c.mode)
                    : Route.of(Route.Name.Call, c.id));
        });
        Ui.list(binding.list, adapter, model::more);
        Ui.status(binding, model, host, model::refresh);
        binding.toolbar.getMenu().add(R.string.social_more).setOnMenuItemClickListener(item -> {
            model.more();
            return true;
        });
        items = rows -> render();
        destinations = rows -> render();
        model.items.observe(host, items);
        model.destinations.observe(host, destinations);
    }

    public View root() { return binding.getRoot(); }

    private void render() {
        if (closed) return;
        List<CallHistoryAdapter.Row> rows = new ArrayList<>();
        java.util.Map<String, com.example.androidmessageapp.data.social.model.Conversation> names =
                model.destinations.getValue() == null ? java.util.Collections.emptyMap() : model.destinations.getValue();
        java.util.List<com.example.androidmessageapp.feature.calls.model.Call> calls = model.items.getValue();
        for (com.example.androidmessageapp.feature.calls.model.Call call : calls == null
                ? java.util.Collections.<com.example.androidmessageapp.feature.calls.model.Call>emptyList() : calls)
            rows.add(new CallHistoryAdapter.Row(call, names.get(call.conversationId)));
        adapter.submitList(rows);
        Ui.visible(binding.empty, rows.isEmpty() && !Boolean.TRUE.equals(model.loading.getValue())
                && model.error.getValue() == null);
    }

    @Override public void close() {
        if (closed) return;
        closed = true;
        model.items.removeObserver(items);
        model.destinations.removeObserver(destinations);
        binding.list.setAdapter(null);
        binding.list.clearOnScrollListeners();
        View root = binding.getRoot();
        if (root.getParent() instanceof ViewGroup) ((ViewGroup) root.getParent()).removeView(root);
    }
}
