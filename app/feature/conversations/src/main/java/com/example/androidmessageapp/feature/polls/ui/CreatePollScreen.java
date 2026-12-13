package com.example.androidmessageapp.feature.polls.ui;

import androidx.lifecycle.ViewModelProvider;
import androidx.appcompat.app.AppCompatActivity;
import com.example.androidmessageapp.foundation.ui.R;
import com.example.androidmessageapp.foundation.ui.databinding.*;
import com.example.androidmessageapp.foundation.contracts.Route;
import com.example.androidmessageapp.feature.conversations.ConversationsHost;
import com.example.androidmessageapp.feature.social.ui.*;
import java.util.List;

public final class CreatePollScreen implements SocialScreen {
    private final SocialFormScreenBinding binding;
    public CreatePollScreen(AppCompatActivity activity, ConversationsHost graph, Route route) {
        binding = SocialFormScreenBinding.inflate(activity.getLayoutInflater()); Ui.content(activity, binding.getRoot());
        CreatePollViewModel vm = new ViewModelProvider(activity, graph.factory(activity, route)).get(CreatePollViewModel.class);
        binding.toolbar.setTitle(R.string.social_create_poll); binding.toolbar.setNavigationOnClickListener(v -> activity.finish()); binding.inputBox.setHint(R.string.social_question); binding.helper.setText(R.string.social_poll_limits);
        binding.input.setSaveEnabled(false); binding.input.setText(vm.draft.get("question")); Ui.textChange(binding.input, text -> vm.draft.set("question", text));
        vm.options.observe(activity, options -> {
            binding.add.setEnabled(options.size() < 10 && !Boolean.TRUE.equals(vm.busy.getValue()));
            if (binding.options.getChildCount() == options.size()) return;
            binding.options.removeAllViews();
            for (int i = 0; i < options.size(); i++) {
                int index = i; SocialOptionInputBinding row = SocialOptionInputBinding.inflate(activity.getLayoutInflater(), binding.options, false);
                // Dynamic rows share layout IDs. SavedStateHandle restores each value by index.
                row.getRoot().setSaveFromParentEnabled(false);
                row.box.setHint(activity.getString(R.string.social_option_hint, i + 1)); row.input.setText(options.get(i));
                Ui.textChange(row.input, text -> vm.edit(index, text)); row.remove.setEnabled(options.size() > 2); row.remove.setOnClickListener(v -> vm.remove(index)); binding.options.addView(row.getRoot());
            }
        });
        binding.add.setOnClickListener(v -> vm.add()); binding.submit.setOnClickListener(v -> vm.submit(binding.input.getText().toString()));
        vm.busy.observe(activity, busy -> {
            boolean enabled = !Boolean.TRUE.equals(busy); Ui.visible(binding.progress, !enabled);
            binding.submit.setEnabled(enabled && Boolean.TRUE.equals(vm.allowed.getValue())); binding.input.setEnabled(enabled);
            binding.add.setEnabled(enabled && vm.options.getValue().size() < 10);
            for (int i = 0; i < binding.options.getChildCount(); i++) {
                SocialOptionInputBinding row = SocialOptionInputBinding.bind(binding.options.getChildAt(i));
                row.box.setEnabled(enabled); row.remove.setEnabled(enabled && vm.options.getValue().size() > 2);
            }
        });
        vm.allowed.observe(activity, allowed -> binding.submit.setEnabled(Boolean.TRUE.equals(allowed) && !Boolean.TRUE.equals(vm.busy.getValue())));
        vm.error.observe(activity, error -> {
            Ui.error(binding.error, error); Ui.fieldError(binding.inputBox, error, "question");
            if (error != null && vm.draft.contains("key") && (error.httpStatus == 0 || error.httpStatus >= 500)) binding.error.setText(R.string.social_pending_retry);
            if (error != null && error.accessLost()) { Ui.content(activity, new android.widget.FrameLayout(activity)); activity.finish(); }
        });
        vm.created.observe(activity, poll -> { if (poll != null && !Boolean.TRUE.equals(vm.draft.get("navigated"))) { vm.draft.set("navigated", true); graph.navigator().open(Route.of(Route.Name.PollDetails, poll.id)); activity.finish(); } });
    }
    @Override public void close() { }
}
