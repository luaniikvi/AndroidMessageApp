package com.example.androidmessageapp.feature.groups.ui;

import android.view.*;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.widget.PopupMenu;
import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.ViewModelProvider;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.example.androidmessageapp.foundation.ui.R;
import com.example.androidmessageapp.foundation.ui.databinding.*;
import com.example.androidmessageapp.foundation.contracts.*;
import com.example.androidmessageapp.feature.conversations.ConversationsHost;
import com.example.androidmessageapp.feature.n4.model.*;
import com.example.androidmessageapp.feature.n4.ui.*;
import java.util.*;

public final class GroupScreen implements N4Screen {
    private final N4ListScreenBinding binding;
    private final ActivityResultLauncher<String> photoPicker;
    private final Avatar avatar = new Avatar();
    public GroupScreen(AppCompatActivity activity, ConversationsHost graph, Route route) {
        binding = N4ListScreenBinding.inflate(activity.getLayoutInflater()); Ui.content(activity, binding.getRoot());
        GroupViewModel vm = new ViewModelProvider(activity, graph.factory(activity, route)).get(GroupViewModel.class);
        binding.toolbar.setTitle(R.string.n4_group_details); binding.toolbar.setNavigationOnClickListener(v -> activity.finish()); Ui.visible(binding.searchBox, false);
        MemberAdapter adapter = new MemberAdapter(graph.attachments(), (anchor, m) -> {
            Conversation c = vm.group.getValue(); if (c == null || Boolean.TRUE.equals(vm.busy.getValue())) return;
            PopupMenu menu = new PopupMenu(activity, anchor);
            if (Roles.remove(c.myRole, graph.actorId(), m)) menu.getMenu().add(0, 1, 0, R.string.n4_remove_member);
            if ("OWNER".equals(c.myRole) && !graph.actorId().equals(m.user.id)) { menu.getMenu().add(0, 2, 1, R.string.n4_change_role); menu.getMenu().add(0, 3, 2, R.string.n4_transfer); }
            menu.setOnMenuItemClickListener(item -> {
                if (item.getItemId() == 1) confirm(activity, R.string.n4_remove_confirm, () -> vm.remove(m));
                if (item.getItemId() == 2) {
                    int role = "ADMIN".equals(m.role) ? R.string.n4_member : R.string.n4_admin;
                    new MaterialAlertDialogBuilder(activity)
                            .setMessage(activity.getString(R.string.group_role_confirm, m.user.displayName, activity.getString(role)))
                            .setNegativeButton(R.string.n4_cancel, null)
                            .setPositiveButton(R.string.n4_confirm, (d, w) -> vm.role(m)).show();
                }
                if (item.getItemId() == 3) confirm(activity, R.string.n4_transfer_confirm, () -> vm.transfer(m)); return true;
            }); if (menu.getMenu().size() > 0) menu.show();
        });
        Ui.list(binding.list, adapter, vm::more); Ui.status(binding, vm, activity, vm::refresh);
        binding.empty.setText(R.string.group_empty);
        binding.action.setIconResource(R.drawable.messy_ic_plus);
        binding.action.setIconGravity(com.google.android.material.button.MaterialButton.ICON_GRAVITY_TEXT_START);
        Runnable renderMembers = () -> {
            Conversation group = vm.group.getValue();
            int count = vm.members.getValue().size();
            boolean busy = Boolean.TRUE.equals(vm.busy.getValue());
            boolean loading = Boolean.TRUE.equals(vm.loading.getValue());
            Ui.visible(binding.progress, loading || busy);
            binding.action.setEnabled(!busy && !loading && count < 100 && vm.canManage());
            if (group != null) {
                String role = activity.getString(Ui.role(group.myRole));
                binding.toolbar.setSubtitle(vm.allMembersLoaded()
                        ? activity.getString(R.string.group_members_role, role, count) : role);
            }
        };
        vm.members.observe(activity, rows -> { adapter.submitList(rows); renderMembers.run(); });
        vm.loading.observe(activity, loading -> renderMembers.run());
        photoPicker = activity.registerForActivityResult(new ActivityResultContracts.GetContent(), uri -> {
            if (uri == null || !vm.canManage() || !"content".equals(uri.getScheme())) return;
            String mime = activity.getContentResolver().getType(uri);
            if (!"image/jpeg".equals(mime) && !"image/png".equals(mime)) { vm.error.setValue(new ApiError("VALIDATION_ERROR", 422, null)); return; }
            vm.uploadAvatar(graph.attachments(), uri);
        });
        binding.action.setText(R.string.n4_add_members);
        binding.action.setOnClickListener(v -> {
            if (activity.getSupportFragmentManager().findFragmentByTag("n4_add_people") != null) return;
            ArrayList<String> excluded = new ArrayList<>(); for (Member m : vm.members.getValue()) excluded.add(m.user.id);
            PeopleDialog.create("n4_add_people_result", true, Math.max(0, 100 - vm.members.getValue().size()), new ArrayList<>(), excluded).show(activity.getSupportFragmentManager(), "n4_add_people");
        });
        activity.getSupportFragmentManager().setFragmentResultListener("n4_add_people_result", activity, (key, result) -> { ArrayList<String> ids = result.getStringArrayList(PeopleDialog.RESULT_IDS); if (ids != null && !ids.isEmpty()) vm.add(ids); });
        vm.group.observe(activity, c -> {
            if (c == null) { binding.toolbar.setTitle(R.string.n4_group_details); binding.toolbar.setSubtitle(null); binding.toolbar.getMenu().clear(); Ui.visible(binding.headerAvatar, false); Ui.visible(binding.action, false); avatar.close(); adapter.permissions(null, graph.actorId()); return; }
            adapter.permissions(c.myRole, graph.actorId());
            Ui.visible(binding.headerAvatar, true); avatar.bind(graph.attachments(), binding.headerAvatar, c.avatarAttachmentId, true);
            binding.toolbar.setTitle(c.title); renderMembers.run(); Ui.visible(binding.action, vm.canManage()); binding.toolbar.getMenu().clear();
            binding.toolbar.getMenu().add(0, 0, 0, R.string.n4_more);
            if (vm.canManage()) { binding.toolbar.getMenu().add(0, 1, 1, R.string.n4_rename); binding.toolbar.getMenu().add(0, 2, 2, R.string.n4_avatar); binding.toolbar.getMenu().add(0, 3, 3, R.string.n4_remove_avatar); }
            binding.toolbar.getMenu().add(0, 4, 4, R.string.n4_create_poll); binding.toolbar.getMenu().add(0, 5, 5, R.string.n4_leave);
        });
        binding.toolbar.setOnMenuItemClickListener(item -> {
            if (Boolean.TRUE.equals(vm.busy.getValue()) || vm.group.getValue() == null) return true;
            switch (item.getItemId()) {
                case 0: vm.more(); break;
                case 1:
                    N4OptionInputBinding input = N4OptionInputBinding.inflate(activity.getLayoutInflater()); Ui.visible(input.remove, false); input.box.setHint(R.string.n4_group_name); input.input.setText(vm.group.getValue().title);
                    androidx.appcompat.app.AlertDialog dialog = new MaterialAlertDialogBuilder(activity).setTitle(R.string.n4_rename).setView(input.getRoot()).setNegativeButton(R.string.n4_cancel, null).setPositiveButton(R.string.n4_save, null).create();
                    dialog.setOnShowListener(d -> dialog.getButton(-1).setOnClickListener(v -> { try { vm.rename(input.input.getText().toString()); dialog.dismiss(); } catch (IllegalArgumentException e) { input.box.setError(activity.getString(R.string.n4_error_validation)); } })); dialog.show(); break;
                case 2: photoPicker.launch("image/*"); break;
                case 3: confirm(activity, R.string.group_remove_avatar_confirm, () -> vm.avatar(null)); break;
                case 4: graph.navigator().open(Route.of(Route.Name.CreatePoll, route.id)); break;
                case 5: confirm(activity, R.string.n4_leave_confirm, vm::leave); break;
            } return true;
        });
        vm.busy.observe(activity, busy -> renderMembers.run());
        vm.accessLost.observe(activity, lost -> { if (Boolean.TRUE.equals(lost)) { Ui.content(activity, new android.widget.FrameLayout(activity)); activity.finish(); } });
    }
    private static void confirm(AppCompatActivity activity, int message, Runnable yes) { new MaterialAlertDialogBuilder(activity).setMessage(message).setNegativeButton(R.string.n4_cancel, null).setPositiveButton(R.string.n4_confirm, (d, w) -> yes.run()).show(); }
    @Override public void close() { avatar.close(); photoPicker.unregister(); binding.list.setAdapter(null); binding.list.clearOnScrollListeners(); }
}
