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
import com.example.androidmessageapp.feature.calls.model.CallPeer;
import com.example.androidmessageapp.feature.calls.model.Call;
import java.util.Map;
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
    private final Observer<List<Call>> items;
    private final Observer<Map<String, CallPeer>> destinations;
    private final Observer<Boolean> offline;
    private final Runnable releaseStatus;
    private boolean closed;
    private boolean active = true;
    private boolean pendingRender;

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
        releaseStatus = Ui.status(binding, model, host, model::refresh);
        items = rows -> render();
        destinations = rows -> render();
        offline = value -> binding.toolbar.setSubtitle(value ? host.getString(R.string.social_offline) : null);
        model.offline.observe(host, offline);
        model.items.observe(host, items);
        model.destinations.observe(host, destinations);
    }

    public View root() { return binding.getRoot(); }

    public void setActive(boolean active) {
        this.active = active;
        if (!active) binding.list.stopScroll();
        else if (pendingRender) render();
    }

    private void render() {
        if (closed) return;
        pendingRender = !active;
        if (pendingRender) return;
        List<CallHistoryAdapter.Row> rows = new ArrayList<>();
        Map<String, CallPeer> names = model.destinations.getValue();
        for (Call call : model.items.getValue())
            rows.add(new CallHistoryAdapter.Row(call, names.get(call.conversationId)));
        adapter.submitList(rows);
        Ui.visible(binding.empty, rows.isEmpty() && !Boolean.TRUE.equals(model.loading.getValue())
                && model.error.getValue() == null);
    }

    @Override public void close() {
        if (closed) return;
        closed = true;
        releaseStatus.run();
        model.offline.removeObserver(offline);
        model.items.removeObserver(items);
        model.destinations.removeObserver(destinations);
        binding.list.setAdapter(null);
        binding.list.clearOnScrollListeners();
        View root = binding.getRoot();
        if (root.getParent() instanceof ViewGroup) ((ViewGroup) root.getParent()).removeView(root);
    }
}
