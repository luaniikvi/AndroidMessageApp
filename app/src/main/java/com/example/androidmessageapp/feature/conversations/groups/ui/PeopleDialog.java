package com.example.androidmessageapp.feature.conversations.groups.ui;

import android.os.Bundle;
import android.view.*;
import androidx.annotation.*;
import androidx.lifecycle.ViewModelProvider;
import com.google.android.material.bottomsheet.*;
import com.example.androidmessageapp.R;
import com.example.androidmessageapp.databinding.*;
import com.example.androidmessageapp.feature.conversations.ConversationsHost;
import com.example.androidmessageapp.feature.conversations.ConversationsRuntime;
import com.example.androidmessageapp.core.ui.*;
import com.example.androidmessageapp.core.contracts.Route;
import java.util.*;

public final class PeopleDialog extends BottomSheetDialogFragment {
    public static final String RESULT_IDS = "ids", RESULT_NAMES = "names";
    private SocialListScreenBinding binding;
    private PeopleViewModel vm;
    private PeopleAdapter adapter;
    public static PeopleDialog create(String requestKey, boolean multiple, int maximum, ArrayList<String> initial, ArrayList<String> excluded) {
        PeopleDialog dialog = new PeopleDialog(); Bundle args = new Bundle();
        args.putString("key", requestKey); args.putBoolean("multiple", multiple); args.putInt("maximum", maximum);
        args.putStringArrayList("initial", initial); args.putStringArrayList("excluded", excluded); dialog.setArguments(args); return dialog;
    }
    @Nullable @Override public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup parent, @Nullable Bundle state) {
        ConversationsHost graph = ConversationsRuntime.current(); if (graph == null || graph.isClosed()) { dismiss(); return null; }
        binding = SocialListScreenBinding.inflate(inflater, parent, false);
        vm = new ViewModelProvider(this, graph.factory(this, Route.of(Route.Name.Conversations, null))).get(PeopleViewModel.class);
        ArrayList<String> initial = requireArguments().getStringArrayList("initial");
        ArrayList<String> names = requireArguments().getStringArrayList(RESULT_NAMES);
        if (names != null) {
            for (int i = 0; i < Math.min(names.size(), initial.size()); i++)
                vm.names.putIfAbsent(initial.get(i), names.get(i));
        }
        if (state == null && vm.selected.getValue().isEmpty()) vm.selected.setValue(new ArrayList<>(initial));
        return binding.getRoot();
    }
    @Override public void onViewCreated(@NonNull View view, @Nullable Bundle saved) {
        ConversationsHost graph = ConversationsRuntime.current(); if (binding == null || graph == null) return;
        boolean multiple = requireArguments().getBoolean("multiple");
        binding.toolbar.setTitle(R.string.social_select_people); binding.searchBox.setHint(getString(R.string.social_search_people)); binding.toolbar.setNavigationOnClickListener(v -> dismiss());
        adapter = new PeopleAdapter(graph.attachments(), multiple, user -> {
            if (!multiple) { Bundle result = new Bundle(); result.putStringArrayList(RESULT_IDS, new ArrayList<>(Collections.singletonList(user.id))); result.putStringArrayList(RESULT_NAMES, new ArrayList<>(Collections.singletonList(user.displayName))); getParentFragmentManager().setFragmentResult(requireArguments().getString("key"), result); dismiss(); }
            else {
                int limit = requireArguments().getInt("maximum");
                if (vm.selected.getValue().size() >= limit && !vm.selected.getValue().contains(user.id)) {
                    com.google.android.material.snackbar.Snackbar.make(view,
                            getResources().getQuantityString(R.plurals.group_people_limit, limit, limit),
                            com.google.android.material.snackbar.Snackbar.LENGTH_SHORT).show();
                    return;
                }
                vm.toggle(user.id, limit);
            }
        });
        Ui.list(binding.list, adapter, vm::more); Ui.status(binding, vm, getViewLifecycleOwner(), vm::refresh);
        Ui.textChange(binding.search, text -> {
            binding.empty.setText(text.trim().isEmpty() ? R.string.group_people_empty : R.string.group_no_people);
            vm.search(text);
        });
        binding.empty.setText(R.string.group_people_empty);
        vm.users.observe(getViewLifecycleOwner(), users -> render()); vm.selected.observe(getViewLifecycleOwner(), selected -> render());
        Ui.visible(binding.action, multiple);
        binding.action.setOnClickListener(v -> {
            Bundle result = new Bundle(); ArrayList<String> ids = new ArrayList<>(vm.selected.getValue()); ArrayList<String> names = new ArrayList<>();
            ids.removeIf(id -> {
                for (com.example.androidmessageapp.data.social.model.UserPublic user : vm.users.getValue())
                    if (id.equals(user.id)) return !"FRIENDS".equals(user.relationship);
                // A selected friend may be outside the current search page. Keep it
                // and use the persisted name until its page is loaded again.
                return false;
            });
            for (String id : ids) names.add(vm.names.getOrDefault(id, getString(R.string.social_unknown_peer)));
            result.putStringArrayList(RESULT_IDS, ids); result.putStringArrayList(RESULT_NAMES, names);
            getParentFragmentManager().setFragmentResult(requireArguments().getString("key"), result); dismiss();
        });
    }
    private void render() {
        if (binding == null) return;
        Set<String> excluded = new HashSet<>(requireArguments().getStringArrayList("excluded"));
        List<PeopleAdapter.Row> rows = new ArrayList<>();
        for (com.example.androidmessageapp.data.social.model.UserPublic user : vm.users.getValue())
            if ("FRIENDS".equals(user.relationship) && !excluded.contains(user.id)) rows.add(new PeopleAdapter.Row(user, vm.selected.getValue().contains(user.id)));
        adapter.submitList(rows);
        Ui.visible(binding.empty, rows.isEmpty() && !Boolean.TRUE.equals(vm.loading.getValue()) && vm.error.getValue() == null);
        int selectedCount = vm.selected.getValue().size();
        binding.action.setText(getResources().getQuantityString(R.plurals.group_people_action,
                selectedCount, selectedCount));
        binding.selected.removeAllViews(); Ui.visible(binding.selectedScroll, !vm.selected.getValue().isEmpty());
        for (String id : vm.selected.getValue()) {
            com.google.android.material.chip.Chip chip = (com.google.android.material.chip.Chip) getLayoutInflater().inflate(R.layout.social_selected_chip, binding.selected, false);
            chip.setCloseIconContentDescription(getString(R.string.group_remove_person, vm.names.getOrDefault(id, getString(R.string.social_unknown_peer))));
            chip.setText(vm.names.getOrDefault(id, getString(R.string.social_unknown_peer))); chip.setOnCloseIconClickListener(v -> vm.toggle(id, requireArguments().getInt("maximum"))); binding.selected.addView(chip);
        }
    }
    @Override public void onStart() {
        super.onStart(); if (getDialog() instanceof BottomSheetDialog) {
            BottomSheetDialog dialog = (BottomSheetDialog) getDialog();
            android.widget.FrameLayout sheet = dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
            if (sheet != null) {
                sheet.getLayoutParams().height = (int) (getResources().getDisplayMetrics().heightPixels * .9);
                BottomSheetBehavior<?> behavior = BottomSheetBehavior.from(sheet);
                behavior.setDraggable(false);
                behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
            }
        }
        // The member list owns vertical gestures. Pull-to-refresh otherwise intercepts a
        // downward fling at the top and makes the whole sheet move instead of the list.
        if (binding != null) {
            binding.refresh.setEnabled(false);
            binding.list.setNestedScrollingEnabled(true);
        }
    }
    @Override public void onDestroyView() { if (binding != null) { binding.list.setAdapter(null); binding.list.clearOnScrollListeners(); } binding = null; adapter = null; super.onDestroyView(); }
}
