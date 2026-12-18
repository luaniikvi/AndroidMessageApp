package com.example.androidmessageapp.feature.calls.ui;

import androidx.lifecycle.ViewModelProvider;
import androidx.appcompat.app.AppCompatActivity;
import com.example.androidmessageapp.R;
import com.example.androidmessageapp.databinding.SocialListScreenBinding;
import com.example.androidmessageapp.core.contracts.Route;
import com.example.androidmessageapp.feature.calls.CallsHost;
import com.example.androidmessageapp.core.ui.*;

public final class CallHistoryScreen implements SocialScreen {
    private final SocialListScreenBinding binding;
    public CallHistoryScreen(AppCompatActivity activity, CallsHost graph, Route route) {
        binding = SocialListScreenBinding.inflate(activity.getLayoutInflater()); Ui.content(activity, binding.getRoot()); binding.toolbar.setTitle(R.string.social_history); binding.toolbar.setNavigationOnClickListener(v -> activity.finish()); Ui.visible(binding.searchBox, false);
        CallHistoryViewModel vm = new ViewModelProvider(activity, graph.factory(activity, route)).get(CallHistoryViewModel.class);
        binding.empty.setText(R.string.call_history_empty);
        CallHistoryAdapter adapter = new CallHistoryAdapter(graph.actorId(), graph.attachments(), c -> graph.navigator().open(c.ended() ? new Route(Route.Name.StartCall, c.conversationId, c.mode) : Route.of(Route.Name.Call, c.id)));
        Ui.list(binding.list, adapter, vm::more); Ui.status(binding, vm, activity, vm::refresh);
        vm.offline.observe(activity, value -> binding.toolbar.setSubtitle(value ? activity.getString(R.string.social_offline) : null));
        Runnable render = () -> {
            java.util.List<CallHistoryAdapter.Row> rows = new java.util.ArrayList<>();
            for (com.example.androidmessageapp.feature.calls.model.Call call : vm.items.getValue())
                rows.add(new CallHistoryAdapter.Row(call, vm.destinations.getValue().get(call.conversationId)));
            adapter.submitList(rows);
            Ui.visible(binding.empty, rows.isEmpty() && !Boolean.TRUE.equals(vm.loading.getValue()) && vm.error.getValue() == null);
        };
        vm.items.observe(activity, rows -> render.run()); vm.destinations.observe(activity, rows -> render.run());
        binding.toolbar.getMenu().add(R.string.social_more).setOnMenuItemClickListener(item -> { vm.more(); return true; });
    }
    @Override public void close() { binding.list.setAdapter(null); binding.list.clearOnScrollListeners(); }
}
