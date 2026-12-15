package com.example.androidmessageapp.feature.conversations.groups.ui;

import android.os.Bundle;
import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.ViewModelProvider;
import com.example.androidmessageapp.R;
import com.example.androidmessageapp.databinding.SocialFormScreenBinding;
import com.example.androidmessageapp.core.contracts.Route;
import com.example.androidmessageapp.feature.conversations.ConversationsHost;
import com.example.androidmessageapp.feature.conversations.ConversationsRuntime;
import com.example.androidmessageapp.core.ui.*;
import java.util.*;

public final class CreateGroupActivity extends AppCompatActivity {
    private ConversationsHost graph;
    private SocialFormScreenBinding binding;
    private CreateGroupViewModel vm;
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state); EdgeToEdge.enable(this); graph = ConversationsRuntime.current();
        getWindow().setBackgroundDrawable(null);
        if (graph == null || graph.isClosed()) { finish(); return; }
        binding = SocialFormScreenBinding.inflate(getLayoutInflater()); Ui.content(this, binding.getRoot());
        vm = new ViewModelProvider(this, graph.factory(this, Route.of(Route.Name.Conversations, null))).get(CreateGroupViewModel.class);
        graph.valid().observe(this, valid -> { if (!Boolean.TRUE.equals(valid)) { binding.input.setText(""); binding.options.removeAllViews(); finish(); } });
        binding.toolbar.setTitle(R.string.social_new_group); binding.toolbar.setNavigationOnClickListener(v -> finish()); binding.helper.setText(R.string.social_max_members); binding.inputBox.setHint(R.string.social_group_name);
        binding.input.setSaveEnabled(false);
        binding.input.setText(vm.draft.get("name"));
        Ui.textChange(binding.input, text -> {
            vm.draft.set("name", text);
            if (binding.inputBox.getError() != null) binding.inputBox.setError(null);
        });
        binding.add.setText(R.string.social_select_people);
        binding.submit.setText(R.string.social_new_group);
        binding.add.setOnClickListener(v -> {
            if (getSupportFragmentManager().findFragmentByTag("social_group_people") != null) return;
            ArrayList<String> ids = vm.draft.get("members");
            PeopleDialog picker = PeopleDialog.create("social_create_group_people", true, 99,
                    ids == null ? new ArrayList<>() : ids, new ArrayList<>());
            picker.requireArguments().putStringArrayList(PeopleDialog.RESULT_NAMES, vm.draft.get("names"));
            picker.show(getSupportFragmentManager(), "social_group_people");
        });
        getSupportFragmentManager().setFragmentResultListener("social_create_group_people", this, (key, result) -> {
            vm.draft.set("members", result.getStringArrayList(PeopleDialog.RESULT_IDS)); vm.draft.set("names", result.getStringArrayList(PeopleDialog.RESULT_NAMES)); renderSelection();
        });
        binding.submit.setOnClickListener(v -> {
            String name = binding.input.getText().toString();
            if (name.codePoints().allMatch(c -> Character.isWhitespace(c) || Character.isSpaceChar(c))) {
                binding.inputBox.setError(getString(R.string.group_name_required));
                binding.input.requestFocus();
                return;
            }
            ArrayList<String> ids = vm.draft.get("members");
            vm.submit(name, ids == null ? Collections.emptyList() : ids);
        });
        vm.busy.observe(this, busy -> { Ui.visible(binding.progress, Boolean.TRUE.equals(busy)); binding.submit.setEnabled(!Boolean.TRUE.equals(busy)); binding.add.setEnabled(!Boolean.TRUE.equals(busy)); binding.input.setEnabled(!Boolean.TRUE.equals(busy)); });
        vm.error.observe(this, error -> { Ui.error(binding.error, error); Ui.fieldError(binding.inputBox, error, "name"); if (error != null && vm.draft.contains("key") && (error.httpStatus == 0 || error.httpStatus >= 500)) binding.error.setText(R.string.social_pending_retry); });
        vm.created.observe(this, c -> { if (c != null && !Boolean.TRUE.equals(vm.draft.get("navigated"))) { vm.draft.set("navigated", true); graph.navigator().open(Route.of(Route.Name.GroupDetails, c.id)); finish(); } }); renderSelection();
    }
    private void renderSelection() {
        binding.options.removeAllViews(); ArrayList<String> names = vm.draft.get("names"), ids = vm.draft.get("members");
        binding.sectionLabel.setText(getString(R.string.group_people_selected, ids == null ? 0 : ids.size()));
        if (ids == null || names == null) return;
        for (int i = 0; i < ids.size(); i++) {
            final int index = i; com.google.android.material.chip.Chip chip = (com.google.android.material.chip.Chip) getLayoutInflater().inflate(R.layout.social_selected_chip, binding.options, false);
            chip.setCloseIconContentDescription(getString(R.string.group_remove_person, names.get(i)));
            chip.setText(names.get(i)); chip.setOnCloseIconClickListener(v -> { if (Boolean.TRUE.equals(vm.busy.getValue())) return; ArrayList<String> nextIds = new ArrayList<>(ids), nextNames = new ArrayList<>(names); nextIds.remove(index); nextNames.remove(index); vm.draft.set("members", nextIds); vm.draft.set("names", nextNames); renderSelection(); }); binding.options.addView(chip);
        }
    }
    @Override protected void onStart() { super.onStart(); if (graph != null && !graph.isClosed()) graph.hostVisible(true); }
    @Override protected void onStop() { if (graph != null && !graph.isClosed()) graph.hostVisible(false); super.onStop(); }
    @Override protected void onDestroy() { binding = null; super.onDestroy(); }
}
