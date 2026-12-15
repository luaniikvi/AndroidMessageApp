package com.example.androidmessageapp.feature.conversations.polls.ui;

import androidx.lifecycle.ViewModelProvider;
import androidx.appcompat.app.AppCompatActivity;
import com.example.androidmessageapp.R;
import com.example.androidmessageapp.databinding.*;
import com.example.androidmessageapp.core.contracts.Route;
import com.example.androidmessageapp.feature.conversations.ConversationsHost;
import com.example.androidmessageapp.core.ui.*;
import com.example.androidmessageapp.data.social.rules.InputRules;
import java.util.List;

public final class CreatePollScreen implements SocialScreen {
    private final SocialFormScreenBinding binding;
    public CreatePollScreen(AppCompatActivity activity, ConversationsHost graph, Route route) {
        binding = SocialFormScreenBinding.inflate(activity.getLayoutInflater()); Ui.content(activity, binding.getRoot());
        CreatePollViewModel vm = new ViewModelProvider(activity, graph.factory(activity, route)).get(CreatePollViewModel.class);
        binding.toolbar.setTitle(R.string.social_create_poll); binding.toolbar.setNavigationOnClickListener(v -> activity.finish()); binding.inputBox.setHint(R.string.social_question); binding.helper.setText(R.string.social_poll_limits);
        binding.submit.setText(R.string.social_create_poll);
        binding.input.setSaveEnabled(false);
        binding.input.setText(vm.draft.get("question"));
        Ui.textChange(binding.input, text -> {
            vm.draft.set("question", text);
            if (binding.inputBox.getError() != null) binding.inputBox.setError(null);
        });
        vm.options.observe(activity, options -> {
            binding.add.setEnabled(options.size() < 10 && !Boolean.TRUE.equals(vm.busy.getValue()));
            if (binding.options.getChildCount() == options.size()) return;
            binding.sectionLabel.setText(activity.getString(R.string.poll_option_count, options.size()));
            binding.options.removeAllViews();
            for (int i = 0; i < options.size(); i++) {
                int index = i; SocialOptionInputBinding row = SocialOptionInputBinding.inflate(activity.getLayoutInflater(), binding.options, false);
                // Dynamic rows share layout IDs. SavedStateHandle restores each value by index.
                row.getRoot().setSaveFromParentEnabled(false);
                row.box.setHint(activity.getString(R.string.social_option_hint, i + 1)); row.input.setText(options.get(i));
                Ui.textChange(row.input, text -> {
                    if (row.box.getError() != null) row.box.setError(null);
                    vm.edit(index, text);
                });
                row.remove.setVisibility(options.size() > 2 ? android.view.View.VISIBLE : android.view.View.INVISIBLE);
                row.remove.setContentDescription(activity.getString(R.string.poll_remove_number, i + 1));
                row.remove.setOnClickListener(v -> vm.remove(index));
                binding.options.addView(row.getRoot());
            }
        });
        binding.add.setOnClickListener(v -> {
            vm.add();
            int last = binding.options.getChildCount() - 1;
            if (last >= 0) SocialOptionInputBinding.bind(binding.options.getChildAt(last)).input.requestFocus();
        });
        binding.submit.setOnClickListener(v -> {
            String question = binding.input.getText().toString();
            try { InputRules.text(question, 200, "question"); }
            catch (IllegalArgumentException ex) {
                binding.inputBox.setError(activity.getString(R.string.poll_question_error));
                binding.input.requestFocus();
                return;
            }
            for (int i = 0; i < binding.options.getChildCount(); i++) {
                SocialOptionInputBinding row = SocialOptionInputBinding.bind(binding.options.getChildAt(i));
                try { InputRules.text(row.input.getText().toString().trim(), 100, "options"); }
                catch (IllegalArgumentException ex) {
                    row.box.setError(activity.getString(R.string.poll_option_error));
                    row.input.requestFocus();
                    return;
                }
            }
            vm.submit(question);
        });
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
