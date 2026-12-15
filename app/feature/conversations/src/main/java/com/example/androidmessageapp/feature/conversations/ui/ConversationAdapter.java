package com.example.androidmessageapp.feature.conversations.ui;

import android.view.*;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.*;
import com.example.androidmessageapp.foundation.ui.R;
import com.example.androidmessageapp.foundation.ui.databinding.N4ConversationRowBinding;
import com.example.androidmessageapp.feature.n4.model.Conversation;
import com.example.androidmessageapp.feature.n4.ui.*;
import com.example.androidmessageapp.foundation.contracts.AttachmentGateway;
import java.util.*;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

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
        if (Objects.equals(selected, id)) return;
        String previous = selected;
        selected = id;
        for (int i = 0; i < getItemCount(); i++) {
            String row = getItem(i).conversation.id;
            if (row.equals(previous) || row.equals(id)) notifyItemChanged(i);
        }
    }
    @NonNull @Override public Holder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
        return new Holder(N4ConversationRowBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
    }
    @Override public void onBindViewHolder(@NonNull Holder h, int position) {
        holders.add(h);
        Row row = getItem(position); Conversation c = row.conversation; N4ConversationRowBinding b = h.binding;
        Context context = b.getRoot().getContext();
        boolean unread = c.summary.unreadCount > 0;
        b.getRoot().setSelected(c.id.equals(selected));
        bindAvatar(h, c);
        b.title.setText(c.title);
        b.title.setTypeface(h.titleFace, unread ? Typeface.BOLD : Typeface.NORMAL);
        b.preview.setText(c.summary.lastMessagePreview == null ? context.getString(R.string.n4_no_message) : c.summary.lastMessagePreview);
        b.preview.setTypeface(h.previewFace, unread ? Typeface.BOLD : Typeface.NORMAL);
        b.preview.setTextColor(context.getColor(unread ? R.color.messy_text : R.color.messy_sub));
        b.time.setText(timestamp(context, c.summary.lastMessageAt));
        b.time.setTextColor(context.getColor(unread ? R.color.messy_ink : R.color.messy_sub));
        b.unread.setText(c.summary.unreadCount > 99 ? b.getRoot().getContext().getString(R.string.n4_unread_cap) : java.text.NumberFormat.getIntegerInstance().format(c.summary.unreadCount)); b.unread.setContentDescription(b.getRoot().getResources().getQuantityString(R.plurals.n4_unread, (int) Math.min(Integer.MAX_VALUE, c.summary.unreadCount), c.summary.unreadCount));
        Ui.visible(b.unread, unread);
        Ui.visible(b.pinned, c.preferences.pinned);
        Ui.visible(b.muted, c.preferences.muted);
        b.getRoot().setOnClickListener(v -> actions.open(c));
        if (!picker) {
            b.getRoot().setOnLongClickListener(v -> { actions.options(b.options, c); return true; });
            b.options.setContentDescription(context.getString(R.string.inbox_options, c.title));
            b.options.setOnClickListener(v -> actions.options(v, c));
        }
        Ui.visible(b.options, !picker);
        boolean online = "ONLINE".equals(row.activity);
        Ui.visible(b.presence, online);
        b.getRoot().setStateDescription(online ? context.getString(R.string.n4_online)
                : "OFFLINE".equals(row.activity) ? context.getString(R.string.n4_offline) : null);
    }
    private void bindAvatar(Holder h, Conversation c) {
        N4ConversationRowBinding b = h.binding;
        boolean group = "GROUP".equals(c.type);
        boolean initials = c.avatarAttachmentId == null && !c.title.trim().isEmpty();
        Ui.visible(b.inboxInitials, initials);
        Ui.visible(b.avatar, !initials);
        if (!initials) {
            h.avatar.bind(attachments, b.avatar, c.avatarAttachmentId, group);
            return;
        }
        h.avatar.close();
        b.avatar.setImageDrawable(null);
        String[] words = c.title.trim().split("\\s+");
        StringBuilder label = new StringBuilder().appendCodePoint(words[0].codePointAt(0));
        if (words.length > 1) label.appendCodePoint(words[words.length - 1].codePointAt(0));
        b.inboxInitials.setText(label.toString().toUpperCase(Locale.getDefault()));
        Context context = b.getRoot().getContext();
        b.inboxInitials.setBackgroundTintList(ColorStateList.valueOf(
                context.getColor(group ? R.color.messy_mint : R.color.messy_secondary)));
        b.inboxInitials.setTextColor(context.getColor(group ? R.color.messy_accept : R.color.messy_ink));
    }
    private static String timestamp(Context context, String value) {
        if (value == null) return "";
        ZoneId zone = ZoneId.systemDefault();
        LocalDate date = Instant.parse(value).atZone(zone).toLocalDate();
        LocalDate now = LocalDate.now(zone);
        if (date.equals(now)) return Ui.time(value, false);
        if (date.equals(now.minusDays(1))) return context.getString(R.string.inbox_yesterday);
        return date.format(DateTimeFormatter.ofPattern(now.getYear() == date.getYear() ? "dd/MM" : "dd/MM/yy"));
    }
    @Override public void onViewRecycled(@NonNull Holder h) { h.avatar.close(); holders.remove(h); }
    @Override public void onDetachedFromRecyclerView(@NonNull RecyclerView view) { for (Holder h : holders) h.avatar.close(); holders.clear(); super.onDetachedFromRecyclerView(view); }
    static final class Holder extends RecyclerView.ViewHolder {
        final N4ConversationRowBinding binding; final Avatar avatar = new Avatar();
        final Typeface titleFace, previewFace;
        Holder(N4ConversationRowBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
            titleFace = binding.title.getTypeface();
            previewFace = binding.preview.getTypeface();
        }
    }
}
