package com.example.androidmessageapp.feature.groups.ui;

import android.view.*;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.*;
import com.example.androidmessageapp.foundation.ui.databinding.SocialPersonRowBinding;
import com.example.androidmessageapp.feature.social.model.UserPublic;
import com.example.androidmessageapp.feature.social.ui.*;
import com.example.androidmessageapp.foundation.contracts.AttachmentGateway;
import java.util.*;
import java.util.function.Consumer;

public final class PeopleAdapter extends ListAdapter<PeopleAdapter.Row, PeopleAdapter.Holder> {
    public static final class Row {
        public final UserPublic user; public final boolean selected;
        public Row(UserPublic user, boolean selected) { this.user = user; this.selected = selected; }
    }
    private final AttachmentGateway attachments; private final boolean multiple; private final Consumer<UserPublic> click; private final Set<Holder> holders = new HashSet<>();
    public PeopleAdapter(AttachmentGateway attachments, boolean multiple, Consumer<UserPublic> click) {
        super(new DiffUtil.ItemCallback<Row>() {
            public boolean areItemsTheSame(@NonNull Row a, @NonNull Row b) { return a.user.id.equals(b.user.id); }
            public boolean areContentsTheSame(@NonNull Row a, @NonNull Row b) { return a.selected == b.selected && a.user.displayName.equals(b.user.displayName) && Objects.equals(a.user.avatarAttachmentId, b.user.avatarAttachmentId); }
        }); this.attachments = attachments; this.multiple = multiple; this.click = click;
    }
    @NonNull public Holder onCreateViewHolder(@NonNull ViewGroup parent, int type) { Holder h = new Holder(SocialPersonRowBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false)); holders.add(h); return h; }
    public void onBindViewHolder(@NonNull Holder h, int position) {
        Row row = getItem(position); h.binding.name.setText(row.user.displayName); h.binding.check.setChecked(row.selected);
        Ui.visible(h.binding.check, multiple);
        Ui.visible(h.binding.role, false); Ui.visible(h.binding.options, false);
        h.binding.getRoot().setSelected(row.selected); h.binding.getRoot().setOnClickListener(v -> click.accept(row.user));
        androidx.core.view.ViewCompat.setStateDescription(h.binding.getRoot(), row.selected ? h.binding.getRoot().getContext().getString(com.example.androidmessageapp.foundation.ui.R.string.social_selected_option) : null);
        h.avatar.bind(attachments, h.binding.avatar, row.user.avatarAttachmentId, false);
    }
    @Override public void onViewRecycled(@NonNull Holder h) { h.avatar.close(); }
    @Override public void onDetachedFromRecyclerView(@NonNull RecyclerView view) { for (Holder h : holders) h.avatar.close(); holders.clear(); super.onDetachedFromRecyclerView(view); }
    static final class Holder extends RecyclerView.ViewHolder {
        final SocialPersonRowBinding binding; final Avatar avatar = new Avatar();
        Holder(SocialPersonRowBinding b) { super(b.getRoot()); binding = b; }
    }
}
