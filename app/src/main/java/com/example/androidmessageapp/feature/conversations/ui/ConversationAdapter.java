package com.example.androidmessageapp.feature.conversations.ui;

import android.view.*;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.*;
import com.example.androidmessageapp.R;
import com.example.androidmessageapp.databinding.SocialConversationRowBinding;
import com.example.androidmessageapp.data.social.model.Conversation;
import com.example.androidmessageapp.core.ui.*;
import androidx.appcompat.widget.PopupMenu;
import com.example.androidmessageapp.feature.conversations.ConversationsHost;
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
    public interface Actions { void open(Conversation c); PopupMenu options(View anchor, Conversation c); }
    private final ConversationsHost graph;
    private final Actions actions;
    private final InboxList.Mode mode;
    private final Set<Holder> holders = new HashSet<>();
    public ConversationAdapter(ConversationsHost graph, Actions actions, InboxList.Mode mode) {
        super(new DiffUtil.ItemCallback<Row>() {
            public boolean areItemsTheSame(@NonNull Row a, @NonNull Row b) { return a.conversation.id.equals(b.conversation.id); }
            public boolean areContentsTheSame(@NonNull Row a, @NonNull Row b) { return a.conversation.contentKey.equals(b.conversation.contentKey) && Objects.equals(a.activity, b.activity); }
        }); this.graph = graph; this.actions = actions; this.mode = mode;
        setStateRestorationPolicy(StateRestorationPolicy.PREVENT_WHEN_EMPTY);
    }
    private String selected;
    private ConversationPreview preview;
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
        return new Holder(SocialConversationRowBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
    }
    @Override public void onBindViewHolder(@NonNull Holder h, int position) {
        holders.add(h);
        Row row = getItem(position); Conversation c = row.conversation; SocialConversationRowBinding b = h.binding;
        Context context = b.getRoot().getContext();
        boolean unread = c.summary.unreadCount > 0;
        b.getRoot().setSelected(c.id.equals(selected));
        bindAvatar(h, c);
        b.title.setText(c.title);
        b.title.setTypeface(h.titleFace, unread ? Typeface.BOLD : Typeface.NORMAL);
        b.preview.setText(c.summary.lastMessagePreview == null ? context.getString(R.string.social_no_message) : c.summary.lastMessagePreview);
        b.preview.setTypeface(h.previewFace, unread ? Typeface.BOLD : Typeface.NORMAL);
        b.preview.setTextColor(context.getColor(unread ? R.color.messy_text : R.color.messy_sub));
        b.time.setText(timestamp(context, c.summary.lastMessageAt));
        b.time.setTextColor(context.getColor(unread ? R.color.messy_ink : R.color.messy_sub));
        b.unread.setText(c.summary.unreadCount > 99 ? b.getRoot().getContext().getString(R.string.social_unread_cap) : java.text.NumberFormat.getIntegerInstance().format(c.summary.unreadCount)); b.unread.setContentDescription(b.getRoot().getResources().getQuantityString(R.plurals.social_unread, (int) Math.min(Integer.MAX_VALUE, c.summary.unreadCount), c.summary.unreadCount));
        Ui.visible(b.unread, unread);
        Ui.visible(b.pinned, c.preferences.pinned);
        Ui.visible(b.muted, c.preferences.muted);
        b.getRoot().setOnClickListener(v -> {
            graph.conversations().timeline.warm(c);
            actions.open(c);
        });
        if (mode != InboxList.Mode.PICKER) {
            b.getRoot().setOnLongClickListener(v -> {
                if (graph.isClosed()) return true;
                if (preview != null) preview.dismiss();
                preview = new ConversationPreview(context, graph, c, actions.options(b.options, c));
                preview.setOnDismissListener(dialog -> {
                    if (preview == dialog) preview = null;
                });
                preview.show();
                return true;
            });
        }
        boolean showOptions = mode == InboxList.Mode.TAB || mode == InboxList.Mode.SCREEN;
        if (showOptions) {
            b.options.setContentDescription(context.getString(R.string.inbox_options, c.title));
            b.options.setOnClickListener(v -> actions.options(v, c).show());
        }
        Ui.visible(b.options, showOptions);
        boolean online = "ONLINE".equals(row.activity);
        Ui.visible(b.presence, online);
        b.getRoot().setStateDescription(online ? context.getString(R.string.social_online)
                : "OFFLINE".equals(row.activity) ? context.getString(R.string.social_offline) : null);
    }
    private void bindAvatar(Holder h, Conversation c) {
        SocialConversationRowBinding b = h.binding;
        boolean group = "GROUP".equals(c.type);
        boolean initials = c.avatarAttachmentId == null && !c.title.trim().isEmpty();
        Ui.visible(b.inboxInitials, initials);
        Ui.visible(b.avatar, !initials);
        if (!initials) {
            h.avatar.bind(graph.attachments(), b.avatar, c.avatarAttachmentId, group);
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
    @Override public void onDetachedFromRecyclerView(@NonNull RecyclerView view) {
        if (preview != null) preview.dismiss();
        preview = null;
        for (Holder h : holders) h.avatar.close();
        holders.clear();
        super.onDetachedFromRecyclerView(view);
    }
    static final class Holder extends RecyclerView.ViewHolder {
        final SocialConversationRowBinding binding; final Avatar avatar = new Avatar();
        final Typeface titleFace, previewFace;
        Holder(SocialConversationRowBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
            titleFace = binding.title.getTypeface();
            previewFace = binding.preview.getTypeface();
        }
    }
}
