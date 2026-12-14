package com.example.androidmessageapp.feature.conversations.ui;

import android.view.*;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.*;
import com.example.androidmessageapp.foundation.ui.R;
import com.example.androidmessageapp.foundation.ui.databinding.N4ConversationRowBinding;
import com.example.androidmessageapp.feature.n4.model.Conversation;
import com.example.androidmessageapp.feature.n4.ui.*;
import com.example.androidmessageapp.foundation.contracts.AttachmentGateway;
import java.util.*;

public final class ConversationAdapter extends ListAdapter<ConversationAdapter.Row, ConversationAdapter.Holder> {
    public static final class Row {
        public final Conversation conversation; public final String activity;
        public Row(Conversation conversation, String activity) { this.conversation = conversation; this.activity = activity; }
    }
    public interface Actions { void open(Conversation c); void options(View anchor, Conversation c); }
    private final AttachmentGateway attachments;
    private final Actions actions;
    private final boolean picker;
    private final Set<Holder> holders = new HashSet<>();
    public ConversationAdapter(AttachmentGateway attachments, Actions actions, boolean picker) {
        super(new DiffUtil.ItemCallback<Row>() {
            public boolean areItemsTheSame(@NonNull Row a, @NonNull Row b) { return a.conversation.id.equals(b.conversation.id); }
            public boolean areContentsTheSame(@NonNull Row a, @NonNull Row b) { return a.conversation.contentKey.equals(b.conversation.contentKey) && Objects.equals(a.activity, b.activity); }
        }); this.attachments = attachments; this.actions = actions; this.picker = picker;
        setStateRestorationPolicy(StateRestorationPolicy.PREVENT_WHEN_EMPTY);
    }
    private String selected;
    public void select(String id) {
        String previous = selected;
        selected = id;
        for (int i = 0; i < getItemCount(); i++) {
            String row = getItem(i).conversation.id;
            if (row.equals(previous) || row.equals(id)) notifyItemChanged(i);
        }
    }
    @NonNull @Override public Holder onCreateViewHolder(@NonNull ViewGroup parent, int type) { Holder h = new Holder(N4ConversationRowBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false)); holders.add(h); return h; }
    @Override public void onBindViewHolder(@NonNull Holder h, int position) {
        Row row = getItem(position); Conversation c = row.conversation; N4ConversationRowBinding b = h.binding;
        b.getRoot().setSelected(c.id.equals(selected));
        h.avatar.bind(attachments, b.avatar, c.avatarAttachmentId, c.type.equals("GROUP"));
        b.title.setText(c.title); b.preview.setText(c.summary.lastMessagePreview == null ? b.getRoot().getContext().getString(R.string.n4_no_message) : c.summary.lastMessagePreview);
        b.time.setText(Ui.time(c.summary.lastMessageAt, false));
        b.unread.setText(c.summary.unreadCount > 99 ? b.getRoot().getContext().getString(R.string.n4_unread_cap) : java.text.NumberFormat.getIntegerInstance().format(c.summary.unreadCount)); b.unread.setContentDescription(b.getRoot().getResources().getQuantityString(R.plurals.n4_unread, (int) Math.min(Integer.MAX_VALUE, c.summary.unreadCount), c.summary.unreadCount));
        Ui.visible(b.unread, c.summary.unreadCount > 0); Ui.visible(b.pinned, c.preferences.pinned); Ui.visible(b.muted, c.preferences.muted);
        b.getRoot().setOnClickListener(v -> actions.open(c)); b.getRoot().setOnLongClickListener(v -> { actions.options(b.options, c); return true; });
        b.options.setOnClickListener(v -> actions.options(v, c));
        Ui.visible(b.options, !picker);
        Ui.visible(b.presence, row.activity != null && !"UNKNOWN".equals(row.activity)); b.presence.setText("ONLINE".equals(row.activity) ? R.string.n4_online : R.string.n4_offline);
    }
    @Override public void onViewRecycled(@NonNull Holder h) { h.avatar.close(); }
    @Override public void onDetachedFromRecyclerView(@NonNull RecyclerView view) { for (Holder h : holders) h.avatar.close(); holders.clear(); super.onDetachedFromRecyclerView(view); }
    static final class Holder extends RecyclerView.ViewHolder {
        final N4ConversationRowBinding binding; final Avatar avatar = new Avatar();
        Holder(N4ConversationRowBinding binding) { super(binding.getRoot()); this.binding = binding; }
    }
}
