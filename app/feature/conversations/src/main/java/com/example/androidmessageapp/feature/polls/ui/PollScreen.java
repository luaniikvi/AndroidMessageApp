package com.example.androidmessageapp.feature.polls.ui;

import androidx.lifecycle.ViewModelProvider;
import androidx.appcompat.app.AppCompatActivity;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.example.androidmessageapp.foundation.ui.R;
import com.example.androidmessageapp.foundation.ui.databinding.SocialPollScreenBinding;
import com.example.androidmessageapp.foundation.contracts.Route;
import com.example.androidmessageapp.feature.conversations.ConversationsHost;
import com.example.androidmessageapp.feature.social.model.*;
import com.example.androidmessageapp.feature.social.ui.*;

public final class PollScreen implements SocialScreen {
    private final SocialPollScreenBinding binding;
    public PollScreen(AppCompatActivity activity, ConversationsHost graph, Route route) {
        binding = SocialPollScreenBinding.inflate(activity.getLayoutInflater()); Ui.content(activity, binding.getRoot()); binding.toolbar.setNavigationOnClickListener(v -> activity.finish());
        PollViewModel vm = new ViewModelProvider(activity, graph.factory(activity, route)).get(PollViewModel.class);
        PollOptionAdapter adapter = new PollOptionAdapter(vm::vote); Ui.list(binding.list, adapter, () -> { });
        Runnable permissions = () -> { Poll p = vm.poll.getValue(); Ui.visible(binding.close, p != null && !p.closed && Roles.closePoll(vm.role.getValue(), graph.actorId(), p.creatorId)); };
        vm.poll.observe(activity, poll -> {
            adapter.poll(poll); permissions.run();
            if (poll == null) { binding.question.setText(""); binding.status.setText(""); binding.voters.setText(""); return; }
            binding.question.setText(poll.question); binding.status.setText(poll.closed ? R.string.social_poll_closed : R.string.social_poll_open); binding.voters.setText(activity.getResources().getQuantityString(R.plurals.social_votes, (int) Math.min(Integer.MAX_VALUE, poll.totalVoters), poll.totalVoters));
        });
        vm.role.observe(activity, role -> permissions.run()); vm.loading.observe(activity, loading -> Ui.visible(binding.progress, Boolean.TRUE.equals(loading)));
        vm.error.observe(activity, error -> { Ui.error(binding.error, error); Ui.visible(binding.retry, error != null); }); binding.retry.setOnClickListener(v -> vm.refresh());
        vm.busy.observe(activity, busy -> binding.close.setEnabled(!Boolean.TRUE.equals(busy)));
        binding.close.setOnClickListener(v -> new MaterialAlertDialogBuilder(activity).setMessage(R.string.social_close_poll_confirm).setNegativeButton(R.string.social_cancel, null).setPositiveButton(R.string.social_confirm, (d, w) -> vm.close()).show());
        vm.accessLost.observe(activity, lost -> { if (Boolean.TRUE.equals(lost)) { Ui.content(activity, new android.widget.FrameLayout(activity)); activity.finish(); } });
    }
    @Override public void close() { binding.list.setAdapter(null); binding.list.clearOnScrollListeners(); }
}
