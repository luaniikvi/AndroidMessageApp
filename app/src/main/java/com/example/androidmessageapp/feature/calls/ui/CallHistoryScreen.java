package com.example.androidmessageapp.feature.calls.ui;

import androidx.lifecycle.ViewModelProvider;
import com.example.androidmessageapp.R;
import com.example.androidmessageapp.databinding.N4ListScreenBinding;
import com.example.androidmessageapp.foundation.contracts.Route;
import com.example.androidmessageapp.feature.n4.N4Graph;
import com.example.androidmessageapp.feature.n4.ui.*;

public final class CallHistoryScreen implements N4Screen {
    private final N4ListScreenBinding binding;
    public CallHistoryScreen(N4Activity activity, N4Graph graph, Route route) {
        binding = N4ListScreenBinding.inflate(activity.getLayoutInflater()); activity.content(binding.getRoot()); binding.toolbar.setTitle(R.string.n4_history); binding.toolbar.setNavigationOnClickListener(v -> activity.finish()); Ui.visible(binding.searchBox, false);
        CallHistoryViewModel vm = new ViewModelProvider(activity, new N4ViewModelFactory(activity, graph, route)).get(CallHistoryViewModel.class);
        CallHistoryAdapter adapter = new CallHistoryAdapter(graph.actorId, graph.attachments, c -> graph.navigator.open(c.ended() ? new Route(Route.Name.StartCall, c.conversationId, c.mode) : Route.of(Route.Name.Call, c.id)));
        Ui.list(binding.list, adapter, vm::more); Ui.status(binding, vm, activity, vm::refresh);
        Runnable render = () -> { java.util.List<CallHistoryAdapter.Row> rows = new java.util.ArrayList<>(); for (com.example.androidmessageapp.feature.calls.model.Call call : vm.items.getValue()) rows.add(new CallHistoryAdapter.Row(call, vm.destinations.getValue().get(call.conversationId))); adapter.submitList(rows); Ui.visible(binding.empty, rows.isEmpty() && !Boolean.TRUE.equals(vm.loading.getValue())); };
        vm.items.observe(activity, rows -> render.run()); vm.destinations.observe(activity, rows -> render.run());
        binding.toolbar.getMenu().add(R.string.n4_more).setOnMenuItemClickListener(item -> { vm.more(); return true; });
    }
    @Override public void close() { binding.list.setAdapter(null); binding.list.clearOnScrollListeners(); }
}
