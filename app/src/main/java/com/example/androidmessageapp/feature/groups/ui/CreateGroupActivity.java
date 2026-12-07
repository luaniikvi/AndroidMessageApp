package com.example.androidmessageapp.feature.groups.ui;

import android.os.Bundle;
import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.*;
import androidx.lifecycle.ViewModelProvider;
import com.example.androidmessageapp.R;
import com.example.androidmessageapp.databinding.N4FormScreenBinding;
import com.example.androidmessageapp.foundation.contracts.Route;
import com.example.androidmessageapp.feature.n4.*;
import com.example.androidmessageapp.feature.n4.ui.*;
import java.util.*;

public final class CreateGroupActivity extends AppCompatActivity {
    private N4Graph graph;
    private N4FormScreenBinding binding;
    private CreateGroupViewModel vm;
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state); EdgeToEdge.enable(this); graph = N4Feature.current();
        getWindow().setBackgroundDrawable(null);
        if (graph == null || graph.isClosed()) { finish(); return; }
        binding = N4FormScreenBinding.inflate(getLayoutInflater()); setContentView(binding.getRoot());
        getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(com.google.android.material.color.MaterialColors.getColor(binding.getRoot(), com.google.android.material.R.attr.colorSurface)));
        ViewCompat.setOnApplyWindowInsetsListener(binding.getRoot(), (view, insets) -> { androidx.core.graphics.Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.ime()); view.setPadding(bars.left, bars.top, bars.right, bars.bottom); return insets; });
        vm = new ViewModelProvider(this, new N4ViewModelFactory(this, graph, Route.of(Route.Name.Conversations, null))).get(CreateGroupViewModel.class);
        graph.valid.observe(this, valid -> { if (!Boolean.TRUE.equals(valid)) { binding.input.setText(""); binding.options.removeAllViews(); finish(); } });
        binding.toolbar.setTitle(R.string.n4_new_group); binding.toolbar.setNavigationOnClickListener(v -> finish()); binding.helper.setText(R.string.n4_max_members); binding.inputBox.setHint(R.string.n4_group_name);
        binding.input.setSaveEnabled(false); binding.input.setText(vm.draft.get("name")); Ui.textChange(binding.input, text -> vm.draft.set("name", text)); binding.add.setText(R.string.n4_select_people);
        binding.add.setOnClickListener(v -> {
            if (getSupportFragmentManager().findFragmentByTag("n4_group_people") != null) return;
            ArrayList<String> ids = vm.draft.get("members");
            PeopleDialog.create("n4_create_group_people", true, 99, ids == null ? new ArrayList<>() : ids, new ArrayList<>()).show(getSupportFragmentManager(), "n4_group_people");
        });
        getSupportFragmentManager().setFragmentResultListener("n4_create_group_people", this, (key, result) -> {
            vm.draft.set("members", result.getStringArrayList(PeopleDialog.RESULT_IDS)); vm.draft.set("names", result.getStringArrayList(PeopleDialog.RESULT_NAMES)); renderSelection();
        });
        binding.submit.setOnClickListener(v -> { ArrayList<String> ids = vm.draft.get("members"); vm.submit(binding.input.getText().toString(), ids == null ? Collections.emptyList() : ids); });
        vm.busy.observe(this, busy -> { Ui.visible(binding.progress, Boolean.TRUE.equals(busy)); binding.submit.setEnabled(!Boolean.TRUE.equals(busy)); binding.add.setEnabled(!Boolean.TRUE.equals(busy)); binding.input.setEnabled(!Boolean.TRUE.equals(busy)); });
        vm.error.observe(this, error -> { Ui.error(binding.error, error); Ui.fieldError(binding.inputBox, error, "name"); if (error != null && vm.draft.contains("key") && (error.httpStatus == 0 || error.httpStatus >= 500)) binding.error.setText(R.string.n4_pending_retry); });
        vm.created.observe(this, c -> { if (c != null && !Boolean.TRUE.equals(vm.draft.get("navigated"))) { vm.draft.set("navigated", true); graph.navigator.open(Route.of(Route.Name.GroupDetails, c.id)); finish(); } }); renderSelection();
    }
    private void renderSelection() {
        binding.options.removeAllViews(); ArrayList<String> names = vm.draft.get("names"), ids = vm.draft.get("members");
        if (ids == null || names == null) return;
        for (int i = 0; i < ids.size(); i++) {
            final int index = i; com.google.android.material.chip.Chip chip = (com.google.android.material.chip.Chip) getLayoutInflater().inflate(R.layout.n4_selected_chip, binding.options, false);
            chip.setText(names.get(i)); chip.setOnCloseIconClickListener(v -> { if (Boolean.TRUE.equals(vm.busy.getValue())) return; ArrayList<String> nextIds = new ArrayList<>(ids), nextNames = new ArrayList<>(names); nextIds.remove(index); nextNames.remove(index); vm.draft.set("members", nextIds); vm.draft.set("names", nextNames); renderSelection(); }); binding.options.addView(chip);
        }
    }
    @Override protected void onStart() { super.onStart(); if (graph != null && !graph.isClosed()) graph.hostVisible(true); }
    @Override protected void onStop() { if (graph != null && !graph.isClosed()) graph.hostVisible(false); super.onStop(); }
    @Override protected void onDestroy() { binding = null; super.onDestroy(); }
}
