package com.example.androidmessageapp.feature.groups.ui;

import android.view.*;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.*;
import com.example.androidmessageapp.foundation.ui.databinding.N4PersonRowBinding;
import com.example.androidmessageapp.feature.n4.model.Member;
import com.example.androidmessageapp.feature.n4.ui.*;
import com.example.androidmessageapp.foundation.contracts.AttachmentGateway;
import java.util.*;

public final class MemberAdapter extends ListAdapter<Member, MemberAdapter.Holder> {
    public interface Actions { void options(View view, Member member); }
    private final Actions actions; private final AttachmentGateway attachments; private final Set<Holder> holders = new HashSet<>();
    private String actorRole, actorId;
    public void permissions(String role, String id) {
        boolean changed = !Objects.equals(role, actorRole) || !Objects.equals(id, actorId); actorRole = role; actorId = id;
        if (changed) notifyItemRangeChanged(0, getItemCount(), "permissions");
    }
    public MemberAdapter(AttachmentGateway attachments, Actions actions) {
        super(new DiffUtil.ItemCallback<Member>() {
            public boolean areItemsTheSame(@NonNull Member a, @NonNull Member b) { return a.user.id.equals(b.user.id); }
            public boolean areContentsTheSame(@NonNull Member a, @NonNull Member b) { return a.contentKey.equals(b.contentKey); }
        }); this.attachments = attachments; this.actions = actions;
    }
    @NonNull public Holder onCreateViewHolder(@NonNull ViewGroup parent, int type) { Holder h = new Holder(N4PersonRowBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false)); holders.add(h); return h; }
    public void onBindViewHolder(@NonNull Holder h, int position) {
        Member m = getItem(position); h.binding.name.setText(m.user.displayName); h.binding.role.setText(Ui.role(m.role)); Ui.visible(h.binding.check, false);
        h.binding.options.setContentDescription(h.itemView.getContext().getString(
                com.example.androidmessageapp.foundation.ui.R.string.group_options_person, m.user.displayName));
        h.binding.options.setOnClickListener(v -> actions.options(v, m)); h.avatar.bind(attachments, h.binding.avatar, m.user.avatarAttachmentId, false);
        Ui.visible(h.binding.options, actorId != null && (com.example.androidmessageapp.feature.n4.model.Roles.remove(actorRole, actorId, m) || ("OWNER".equals(actorRole) && !actorId.equals(m.user.id))));
    }
    @Override public void onViewRecycled(@NonNull Holder h) { h.avatar.close(); }
    @Override public void onDetachedFromRecyclerView(@NonNull RecyclerView view) { for (Holder h : holders) h.avatar.close(); holders.clear(); super.onDetachedFromRecyclerView(view); }
    static final class Holder extends RecyclerView.ViewHolder { final N4PersonRowBinding binding; final Avatar avatar = new Avatar(); Holder(N4PersonRowBinding b) { super(b.getRoot()); binding = b; } }
}
