package com.example.androidmessageapp.feature.chat.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.Resources;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ImageView;
import com.example.androidmessageapp.feature.chat.data.Subscription;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.example.androidmessageapp.R;
import com.example.androidmessageapp.feature.chat.model.ChatMessage;
import com.example.androidmessageapp.feature.chat.model.MessageRow;
import com.example.androidmessageapp.feature.chat.platform.VoiceEnvelope;
import com.example.androidmessageapp.core.ui.MessageTime;
import java.time.ZoneId;
import java.time.LocalDate;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;

/** Stable identity and item-level updates; message text is never written to logs. */
final class ChatMessageAdapter extends ListAdapter<MessageRow, ChatMessageAdapter.Holder> {
    interface Actions {
        void retry(MessageRow row);
        /** Explicit discard of a permanently failed send; may be a no-op where not offered. */
        default void discard(MessageRow row) { }
        void openPoll(ChatMessage message);
        void select(ChatMessage message);
        default void jumpTo(String messageId) { }
        default Subscription thumbnail(ImageView image, ChatMessage.Attachment file) { return Subscription.NONE; }
        default Subscription original(String id, java.util.function.Consumer<ChatMessage> result) { return Subscription.NONE; }
        void copy(ChatMessage message);
        void messageMenu(View anchor, ChatMessage message);
        default boolean bindPreview(LinearLayout parent, ChatMessage.Attachment file) { return false; }
        default boolean supportsMedia() { return false; }
        default Subscription loadImage(ImageView view, ChatMessage.Attachment attachment) { return Subscription.NONE; }
        default void playAudio(ChatMessage.Attachment attachment) { }
    }
    private VoicePlayback playback;
    void setPlayback(VoicePlayback playback) { this.playback = playback; }
    private Actions actions;
    Runnable openHistory;
    private java.util.function.Consumer<Boolean> callBack;
    void callBack(java.util.function.Consumer<Boolean> action) {
        boolean changed = (callBack == null) != (action == null);
        callBack = action;
        if (changed) for (int i = 0; i < getItemCount(); i++)
            if (getItem(i).call != null) notifyItemChanged(i, "callback");
    }
    private String activeRoom;
    private Runnable joinGroup;
    void activeGroup(String id, Runnable join) {
        joinGroup = join;
        if (java.util.Objects.equals(activeRoom, id)) return;
        activeRoom = id;
        for (int i=0; i<getItemCount(); i++) {
            ChatMessage m = getItem(i).message;
            if (m != null && m.groupCall != null && m.groupCall.kind == ChatMessage.GroupEvent.Kind.START)
                notifyItemChanged(i, "room");
        }
    }
    private String nextSend;
    void animateSend(String stableKey) { nextSend = stableKey; }

    private String selfUserId = "";
    private List<MessageRow> submittedRows = java.util.Collections.emptyList();
    private boolean direct;
    private String directName;
    private HashMap<String, ChatMessage> originals = new HashMap<>();
    private java.util.function.Consumer<ChatMessage> pollOpen;
    void setPollOpen(java.util.function.Consumer<ChatMessage> open) { pollOpen = open; }

    void directName(String title) {
        if (java.util.Objects.equals(title, directName)) return;
        directName = title;
        if (getItemCount() > 0) notifyItemRangeChanged(0, getItemCount(), "sender");
    }

    String replyAuthor(Context context, String senderId) {
        String name = selfUserId.equals(senderId) ? context.getString(R.string.chat_reply_you)
                : direct ? directName : names.get(senderId);
        return name == null || name.trim().isEmpty() ? context.getString(R.string.chat_reply)
                : context.getString(R.string.chat_message_reply_line, name);
    }

    int messagePosition(String id) {
        List<MessageRow> rows = getCurrentList();
        for (int i = 0; i < rows.size(); i++) {
            ChatMessage message = rows.get(i).message;
            if (message != null && message.id.equals(id)) return i;
        }
        return RecyclerView.NO_POSITION;
    }

    private boolean timeline;
    private static final Object TIME_ONLY = new Object();
    private static final Object RECEIPT_ONLY = new Object();
    private long lastSeenSeq, lastSentSeq;
    private java.util.Map<String, String> names = java.util.Collections.emptyMap();

    void setParticipants(boolean isDirect, java.util.Map<String, String> updated) {
        if (direct == isDirect && names.equals(updated)) return;
        direct = isDirect;
        names = new java.util.HashMap<>(updated);
        if (getItemCount() > 0) notifyItemRangeChanged(0, getItemCount(), "sender");
    }
    ChatMessageAdapter() {
        super(new DiffUtil.ItemCallback<MessageRow>() {
            @Override public boolean areItemsTheSame(@NonNull MessageRow a, @NonNull MessageRow b) {
                return a.stableKey.equals(b.stableKey);
            }
            @Override public boolean areContentsTheSame(@NonNull MessageRow a, @NonNull MessageRow b) {
                return same(a, b);
            }
        });
    }
    LinearLayoutManager attachTimeline(RecyclerView list, String actor) {
        LinearLayoutManager layout = new LinearLayoutManager(list.getContext());
        layout.setStackFromEnd(true);
        list.setSaveEnabled(false);
        list.setLayoutManager(layout);
        list.setItemAnimator(null);
        list.setAdapter(this);
        setSelfUserId(actor);
        setTimeline(true);
        addMessageSpacing(list);
        return layout;
    }

    void setActions(Actions actions) { this.actions = actions; }
    boolean hasSameRows(List<MessageRow> rows) {
        if (submittedRows.size() != rows.size()) return false;
        for (int i = 0; i < rows.size(); i++) {
            MessageRow old = submittedRows.get(i);
            MessageRow next = rows.get(i);
            if (!old.stableKey.equals(next.stableKey) || !same(old, next)) return false;
        }
        return true;
    }

    @Override public void submitList(List<MessageRow> rows, Runnable onCommit) {
        submittedRows = rows;
        super.submitList(rows, onCommit);
    }

    @Override public void submitList(List<MessageRow> rows) {
        submitList(rows, null);
    }
    void setSelfUserId(String selfUserId) {
        this.selfUserId = selfUserId == null ? "" : selfUserId;
        updateReceipts(getCurrentList());
    }
    int positionOf(String key) {
        List<MessageRow> rows = getCurrentList();
        for (int i = 0; i < rows.size(); i++) if (rows.get(i).stableKey.equals(key)) return i;
        return RecyclerView.NO_POSITION;
    }
    @NonNull @Override public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new Holder(LayoutInflater.from(parent.getContext())
                .inflate(R.layout.chat_message_row, parent, false));
    }
    @Override public void onViewRecycled(@NonNull Holder holder) {
        holder.clearMedia();
        holder.clearQuote();
        holder.itemView.setForeground(null);
        super.onViewRecycled(holder);
    }

    ChatMessage messageAt(int position) {
        return position >= 0 && position < getItemCount() ? getItem(position).message : null;
    }

    void setTimeline(boolean enabled) {
        if (timeline == enabled) return;
        timeline = enabled;
        notifyItemRangeChanged(0, getItemCount());
    }

    void refreshTimes() {
        if (timeline) notifyItemRangeChanged(0, getItemCount(), TIME_ONLY);
    }

    private void updateReceipts(List<MessageRow> rows) {
        long seen = 0, sent = 0;
        for (MessageRow row : rows) {
            ChatMessage message = row.message;
            if (message == null || message.recalled || !selfUserId.equals(message.senderId)) continue;
            sent = Math.max(sent, message.seq);
            if (message.receiptCounts.readCount > 0) seen = Math.max(seen, message.seq);
        }
        if (seen == sent) sent = 0;
        if (seen == lastSeenSeq && sent == lastSentSeq) return;
        long oldSeen = lastSeenSeq, oldSent = lastSentSeq;
        lastSeenSeq = seen;
        lastSentSeq = sent;
        // An unchanged older row can lose its label when the next message arrives.
        for (int i = 0; i < rows.size(); i++) {
            ChatMessage message = rows.get(i).message;
            if (message == null) continue;
            long seq = message.seq;
            if ((seq == oldSeen) != (seq == seen) || (seq == oldSent) != (seq == sent))
                notifyItemChanged(i, RECEIPT_ONLY);
        }
    }

    @Override public void onCurrentListChanged(@NonNull List<MessageRow> before, @NonNull List<MessageRow> after) {
        super.onCurrentListChanged(before, after);
        // A quote depends on a second row which DiffUtil cannot observe (recall, older pages).
        HashMap<String, ChatMessage> previous = originals;
        originals = new HashMap<>();
        for (MessageRow row : after) if (row.message != null) originals.put(row.message.id, row.message);
        if (!before.isEmpty()) for (int i = 0; i < after.size(); i++) {
            String id = replyId(after.get(i));
            if (id == null) continue;
            ChatMessage old = previous.get(id), next = originals.get(id);
            if (old != next && (old == null || next == null || old.revision != next.revision || old.recalled != next.recalled))
                notifyItemChanged(i, "quote");
        }
        updateReceipts(after);
        if (!timeline || before.isEmpty() || after.isEmpty()) return;
        // Appends and receipt updates leave existing timestamps in place.
        int common = 0;
        while (common < Math.min(before.size(), after.size())) {
            MessageRow old = before.get(common), next = after.get(common);
            if (!old.stableKey.equals(next.stableKey) || (old.message == null) != (next.message == null)
                    || (old.message != null && !old.message.createdAt.equals(next.message.createdAt))) break;
            common++;
        }
        if (common == before.size() || common == after.size()) return;
        // DiffUtil cannot see the previous row changing when older history is prepended.
        HashMap<String, Instant> predecessors = new HashMap<>();
        Instant last = null;
        for (MessageRow row : before) {
            predecessors.put(row.stableKey, last);
            last = timestamp(row);
        }
        last = null;
        for (int i = 0; i < after.size(); i++) {
            MessageRow row = after.get(i);
            if (predecessors.containsKey(row.stableKey)
                    && !java.util.Objects.equals(predecessors.get(row.stableKey), last)) {
                notifyItemChanged(i, TIME_ONLY);
            }
            last = timestamp(row);
        }
    }

    private static Instant timestamp(MessageRow row) {
        return row.call != null ? row.call.time : row.message == null ? null : row.message.createdAt;
    }

    private void bindTime(Holder holder, int position) {
        Instant current = timestamp(getItem(position));
        Instant previous = position == 0 ? null : timestamp(getItem(position - 1));
        ZoneId zone = ZoneId.systemDefault();
        boolean visible = timeline && current != null && MessageTime.startsGroup(previous, current, zone);
        show(holder.time, visible ? MessageTime.label(current, zone, LocalDate.now(zone),
                holder.itemView.getContext().getString(R.string.inbox_yesterday)) : "");
    }

    @Override public void onBindViewHolder(@NonNull Holder holder, int position, @NonNull List<Object> payloads) {
        if ((getItem(position).message != null && getItem(position).message.groupCall != null) || payloads.isEmpty() || payloads.stream().anyMatch(p -> p != TIME_ONLY && p != RECEIPT_ONLY)) {
            super.onBindViewHolder(holder, position, payloads);
            return;
        }
        if (payloads.contains(TIME_ONLY)) bindTime(holder, position);
        if (payloads.contains(RECEIPT_ONLY) && getItem(position).message != null) bindReceipt(holder, getItem(position).message);
    }

    void addMessageSpacing(RecyclerView list) {
        list.addItemDecoration(new RecyclerView.ItemDecoration() {
            @Override public void getItemOffsets(@NonNull android.graphics.Rect out, @NonNull View view,
                    @NonNull RecyclerView parent, @NonNull RecyclerView.State state) {
                int position = parent.getChildAdapterPosition(view);
                ChatMessage current = messageAt(position), previous = messageAt(position - 1);
                boolean grouped = direct && current != null && previous != null && !current.recalled
                        && !previous.recalled && current.senderId.equals(previous.senderId)
                        && current.seq == previous.seq + 1
                        && Math.abs(java.time.Duration.between(previous.createdAt, current.createdAt).getSeconds()) <= 120;
                if (position > 0 && position < getItemCount()) {
                    MessageRow.CallEntry a = getItem(position-1).call, b = getItem(position).call;
                    if (a != null && b != null && a.outgoing == b.outgoing)
                        grouped = !MessageTime.startsGroup(a.time, b.time, ZoneId.systemDefault());
                }
                float density = view.getResources().getDisplayMetrics().density;
                out.top = Math.round((grouped ? 2 : 8) * density);
            }
        });
    }

    @Override public void onBindViewHolder(@NonNull Holder holder, int position) {
        bindTime(holder, position);
        MessageRow row = getItem(position);
        Context context = holder.itemView.getContext();
        ChatMessage message = row.message;
        boolean hasMedia = message != null && !message.recalled && !message.attachments.isEmpty()
                && actions != null && actions.supportsMedia();
        boolean keepMedia = hasMedia && row.stableKey.equals(holder.boundKey) && holder.sameMedia(message);
        if (!keepMedia) holder.clearMedia();
        boolean mine = row.call != null ? row.call.outgoing : message == null || ChatMessageFormat.isMine(message.senderId, selfUserId);
        ((LinearLayout) holder.itemView).setGravity(mine ? Gravity.END : Gravity.START);
        boolean voiceOnly = message != null && !message.recalled && actions != null && actions.supportsMedia()
                && message.attachments.size() == 1 && message.attachments.get(0).mimeType.startsWith("audio/")
                && (message.text == null || message.text.isEmpty()) && message.replyTo == null;
        holder.bubble.setBackgroundResource(voiceOnly ? 0
                : mine ? R.drawable.messy_bubble_sent : R.drawable.messy_bubble_received);
        int horizontal = voiceOnly ? 0 : context.getResources().getDimensionPixelSize(R.dimen.social_space_12);
        int vertical = voiceOnly ? 0 : context.getResources().getDimensionPixelSize(R.dimen.social_space_8);
        holder.bubble.setPadding(horizontal, vertical, horizontal, vertical);
        boolean failed = row.sendState == MessageRow.SendState.FAILED;
        holder.meta.setTextColor(context.getColor(failed
                ? com.example.androidmessageapp.R.color.messy_danger
                : com.example.androidmessageapp.R.color.messy_sub));
        holder.message.setTextColor(context.getColor(message != null && message.recalled
                ? com.example.androidmessageapp.R.color.messy_sub
                : com.example.androidmessageapp.R.color.messy_text));
        holder.bubble.setVisibility(row.call == null ? View.VISIBLE : View.GONE);
        if (holder.card != null) holder.card.setVisibility(row.call == null ? View.GONE : View.VISIBLE);
        ChatMessage.GroupEvent event = message == null ? null : message.groupCall;
        if (event != null) {
            holder.clearQuote();
            holder.bubble.setVisibility(View.GONE);
            String sender = mine ? context.getString(R.string.chat_reply_you) : names.get(message.senderId);
            if (event.kind == ChatMessage.GroupEvent.Kind.START) {
                if (holder.card == null) holder.card = holder.itemView.<android.view.ViewStub>findViewById(R.id.chat_call_stub).inflate();
                holder.card.setVisibility(View.VISIBLE);
                boolean active = event.roomId.equals(activeRoom);
                holder.card.<TextView>findViewById(R.id.chat_call_title).setText(event.video
                        ? R.string.group_video : R.string.group_audio);
                TextView detail = holder.card.findViewById(R.id.chat_call_detail);
                detail.setText(active ? R.string.group_tap : R.string.group_started);
                if (sender != null) detail.setText(context.getString(R.string.chat_call_sender_detail, sender, detail.getText()));
                ImageView icon = holder.card.findViewById(R.id.chat_call_icon);
                icon.setImageResource(event.video ? R.drawable.social_ic_video : R.drawable.social_ic_call);
                icon.setBackgroundTintList(android.content.res.ColorStateList.valueOf(
                        context.getColor(active ? R.color.messy_mint : R.color.messy_muted)));
                TextView button = holder.card.findViewById(R.id.chat_call_back);
                button.setText(R.string.group_join);
                button.setVisibility(active && joinGroup != null ? View.VISIBLE : View.GONE);
                button.setOnClickListener(v -> { if (event.roomId.equals(activeRoom) && joinGroup != null) joinGroup.run(); });
            } else {
                ((LinearLayout)holder.itemView).setGravity(Gravity.CENTER_HORIZONTAL);
                String label;
                switch (event.kind) {
                    case JOIN: label = context.getString(R.string.group_joined, sender == null ? "" : sender); break;
                    case LEAVE: label = context.getString(R.string.group_left, sender == null ? "" : sender); break;
                    case VIDEO: label = context.getString(R.string.group_sharing, sender == null ? "" : sender); break;
                    default: label = context.getString(R.string.group_ended, event.seconds / 60, event.seconds % 60);
                }
                show(holder.time, label.trim());
            }
            holder.retry.setVisibility(View.GONE);
            holder.itemView.setOnClickListener(null);
            holder.itemView.setOnLongClickListener(null);
            return;
        }
        if (message != null && message.type == ChatMessage.Type.POLL && !message.recalled) {
            holder.bubble.setBackgroundResource(mine ? R.drawable.messy_bubble_sent : R.drawable.messy_bubble_received);
            holder.bubble.setPadding(context.getResources().getDimensionPixelSize(R.dimen.social_space_12),
                    context.getResources().getDimensionPixelSize(R.dimen.social_space_12),
                    context.getResources().getDimensionPixelSize(R.dimen.social_space_12),
                    context.getResources().getDimensionPixelSize(R.dimen.social_space_12));
            holder.message.setText(R.string.chat_message_poll);
            holder.message.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_TitleMedium);
            holder.meta.setText(R.string.social_poll_open);
            holder.meta.setVisibility(View.VISIBLE);
            holder.reactions.setVisibility(View.GONE);
            holder.itemView.setOnClickListener(v -> { if (pollOpen != null) pollOpen.accept(message); });
            holder.itemView.setOnLongClickListener(v -> { if (actions != null) actions.messageMenu(v, message); return true; });
            holder.retry.setVisibility(View.GONE);
            return;
        }
        if (row.call != null) {
            MessageRow.CallEntry entry = row.call;
            holder.clearQuote();
            if (holder.card == null) {
                holder.card = holder.itemView.<android.view.ViewStub>findViewById(R.id.chat_call_stub).inflate();
            }
            holder.card.<TextView>findViewById(R.id.chat_call_title).setText(entry.title);
            holder.card.<TextView>findViewById(R.id.chat_call_detail).setText(entry.subtitle);
            ImageView icon = holder.card.findViewById(R.id.chat_call_icon);
            icon.setImageResource(entry.video ? R.drawable.social_ic_video : R.drawable.social_ic_call);
            icon.setBackgroundTintList(android.content.res.ColorStateList.valueOf(
                    context.getColor(entry.missed ? R.color.messy_danger : R.color.messy_muted)));
            TextView button = holder.card.findViewById(R.id.chat_call_back);
            button.setText(R.string.social_call_back);
            button.setVisibility(callBack == null ? View.GONE : View.VISIBLE);
            button.setOnClickListener(v -> { if (callBack != null) callBack.accept(entry.video); });
        } else if (message == null) {
            String pending = row.pendingRequest != null ? row.pendingRequest.text
                    : row.pendingFileRequest == null ? null : row.pendingFileRequest.text;
            holder.message.setVisibility(View.VISIBLE);
            holder.message.setText(pending == null || pending.isEmpty()
                    ? context.getString(R.string.chat_pending_file) : pending);
            holder.meta.setVisibility(View.VISIBLE);
            holder.meta.setText(failed ? R.string.chat_message_not_sent : R.string.chat_message_sending);
            show(holder.author, "");
            bindQuote(holder, row);
            show(holder.reactions, "");
        } else {
            StringBuilder sender = new StringBuilder();
            if (!mine && !direct) {
                String name = names.get(message.senderId);
                if (name != null && !name.trim().isEmpty()) sender.append(name);
            }
            if (message.forwarded) appendTag(sender, context.getString(R.string.chat_message_forwarded));
            if (message.pinned) appendTag(sender, context.getString(R.string.chat_message_pinned));
            show(holder.author, sender.toString());
            bindQuote(holder, row);
            show(holder.message, message.recalled
                    ? context.getString(R.string.chat_message_recalled) : body(context, message));
            if (hasMedia && !keepMedia) {
                bindMedia(holder, message, context);
                holder.boundMedia = message.attachments;
            }
            bindReceipt(holder, message);
            StringBuilder reactions = new StringBuilder();
            appendReactions(context.getResources(), message, reactions);
            show(holder.reactions, reactions.toString());
        }
        // Consume an animation key exactly once, even when a receipt arrives during layout.
        if (!row.stableKey.equals(holder.boundKey)) {
            holder.bubble.animate().cancel();
            holder.bubble.setAlpha(1f);
            holder.bubble.setTranslationY(0f);
            holder.boundKey = row.stableKey;
        }
        if (row.stableKey.equals(nextSend)) {
            nextSend = null;
            if (ValueAnimator.areAnimatorsEnabled()) {
                holder.bubble.setTranslationY(6f * context.getResources().getDisplayMetrics().density);
                holder.bubble.setAlpha(0f);
                holder.bubble.animate().translationY(0f).alpha(1f).setDuration(160L).start();
            }
        }
        // TalkBack needs an explicit sender because alignment alone carries no semantics.
        holder.message.setContentDescription(mine
                ? context.getString(R.string.chat_sender_self) + ", " + holder.message.getText() : null);
        holder.retry.setVisibility(failed ? View.VISIBLE : View.GONE);
        holder.retry.setOnClickListener(v -> { if (actions != null) actions.retry(row); });
        holder.retry.setOnLongClickListener(v -> {
            if (actions == null || row.sendState != MessageRow.SendState.FAILED) return false;
            actions.discard(row);
            return true;
        });
        holder.itemView.setOnClickListener(v -> {
            if (row.call != null && openHistory != null) { openHistory.run(); return; }
            if (actions == null || message == null) return;
            if (message.type == ChatMessage.Type.POLL && !message.recalled) actions.openPoll(message);
            else actions.select(message);
        });
        holder.itemView.setOnLongClickListener(v -> {
            if (actions == null || message == null) return false;
            actions.messageMenu(v, message);
            return true;
        });
    }

    private static void show(TextView view, String text) {
        view.setText(text);
        view.setVisibility(text.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private static void appendTag(StringBuilder text, String value) {
        if (text.length() > 0) text.append(" · ");
        text.append(value);
    }

    private void bindMedia(Holder holder, ChatMessage message, Context context) {
        for (ChatMessage.Attachment attachment : message.attachments) {
            if (actions.bindPreview(holder.media, attachment)) continue;
            if (attachment.mimeType.startsWith("image/")) {
                ImageView preview = ChatMediaViews.addImage(holder.media, attachment);
                preview.setOnLongClickListener(v -> holder.itemView.performLongClick());
                holder.mediaRequests.add(actions.loadImage(preview, attachment));
            } else if (attachment.mimeType.startsWith("audio/")) {
                View clip = LayoutInflater.from(context).inflate(R.layout.chat_message_play, holder.media, false);
                Button play = clip.findViewById(R.id.chat_voice_play);
                VoiceWaveform wave = clip.findViewById(R.id.chat_voice_seek);
                wave.setBars(VoiceEnvelope.preview(attachment.fileName));
                play.setOnClickListener(v -> { if (actions != null) actions.playAudio(attachment); });
                play.setOnLongClickListener(v -> holder.itemView.performLongClick());
                if (playback != null) {
                    holder.mediaRequests.add(playback.bind(attachment.id, play, wave,
                            clip.findViewById(R.id.chat_voice_duration), VoiceEnvelope.duration(attachment.fileName),
                            R.string.chat_voice_play));
                }
                holder.media.addView(clip);
            }
        }
    }

    private String body(Context context, ChatMessage message) {
        if (message.type == ChatMessage.Type.POLL) {
            return context.getString(R.string.chat_message_poll);
        }
        if (message.type == ChatMessage.Type.FILE) {
            StringBuilder body = new StringBuilder();
            if (message.text != null && !message.text.isEmpty()) body.append(message.text);
            for (ChatMessage.Attachment attachment : message.attachments) {
                if (actions != null && actions.supportsMedia()
                        && (attachment.mimeType.startsWith("image/") || attachment.mimeType.startsWith("audio/"))) continue;
                if (body.length() > 0) body.append('\n');
                body.append(attachment.fileName);
            }
            return body.toString();
        }
        return message.text == null ? "" : message.text;
    }

    private static String replyId(MessageRow row) {
        if (row.message != null) return row.message.replyTo == null ? null : row.message.replyTo.messageId;
        if (row.pendingRequest != null) return row.pendingRequest.replyToMessageId;
        return row.pendingFileRequest == null ? null : row.pendingFileRequest.replyToMessageId;
    }

    private void bindQuote(Holder holder, MessageRow row) {
        holder.clearQuote();
        String id = replyId(row);
        if (id == null) return;
        ChatMessage original = originals.get(id);
        ChatMessage message = row.message;
        if (message == null && original == null) return;
        ChatMessage.ReplyPreview reply = message != null ? message.replyTo
                : new ChatMessage.ReplyPreview(id, original.senderId, original.text, original.type, original.recalled);
        holder.quote.setVisibility(View.VISIBLE);
        holder.quote.setOnClickListener(v -> { if (actions != null) actions.jumpTo(reply.messageId); });
        holder.quote.setOnLongClickListener(v -> holder.itemView.performLongClick());
        renderQuote(holder, reply, original);
        if (message != null && original == null && !reply.recalled && reply.type == ChatMessage.Type.FILE && actions != null) {
            int generation = holder.quoteGeneration;
            holder.lookup = actions.original(reply.messageId, loaded -> {
                if (generation == holder.quoteGeneration && loaded.id.equals(reply.messageId)
                        && loaded.conversationId.equals(message.conversationId)) renderQuote(holder, reply, loaded);
            });
        }
    }

    private void renderQuote(Holder holder, ChatMessage.ReplyPreview reply, ChatMessage original) {
        Context context = holder.itemView.getContext();
        String author = replyAuthor(context, original == null ? reply.senderId : original.senderId);
        boolean recalled = reply.recalled || (original != null && original.recalled);
        String body = recalled ? context.getString(R.string.chat_message_reply_recalled)
                : original != null ? quoteBody(context, original) : quoteText(context, reply.type, reply.textPreview);
        holder.quoteAuthor.setText(author);
        holder.quoteBody.setText(body);
        holder.quote.setContentDescription(context.getString(R.string.chat_jump_reply, author, body));
        ChatMessage.Attachment photo = recalled ? null : photo(original);
        if (photo != null && actions != null && actions.supportsMedia()) {
            holder.thumbnail.setVisibility(View.VISIBLE);
            holder.imageRequest = actions.thumbnail(holder.thumbnail, photo);
        }
    }

    static ChatMessage.Attachment photo(ChatMessage message) {
        if (message != null && !message.recalled) for (ChatMessage.Attachment file : message.attachments)
            if (file.mimeType.startsWith("image/")) return file;
        return null;
    }

    static String quoteBody(Context context, ChatMessage message) {
        if (message.recalled) return context.getString(R.string.chat_message_reply_recalled);
        if (message.type == ChatMessage.Type.FILE && ChatMessageFormat.preview(message.text).isEmpty()) {
            if (photo(message) != null) return context.getString(R.string.chat_quote_photo);
            if (!message.attachments.isEmpty()) {
                ChatMessage.Attachment file = message.attachments.get(0);
                if (file.mimeType.startsWith("audio/")) return context.getString(R.string.chat_quote_voice);
                if (!file.fileName.isEmpty()) return file.fileName;
            }
        }
        return quoteText(context, message.type, message.text);
    }

    private static String quoteText(Context context, ChatMessage.Type type, String text) {
        String preview = ChatMessageFormat.preview(text);
        if (!preview.isEmpty()) return preview;
        return context.getString(type == ChatMessage.Type.FILE ? R.string.chat_message_reply_file
                : type == ChatMessage.Type.POLL ? R.string.chat_message_reply_poll : R.string.chat_message_reply_message);
    }

    private void bindReceipt(Holder holder, ChatMessage message) {
        Resources resources = holder.itemView.getResources();
        StringBuilder meta = new StringBuilder(timeline ? "" : ChatMessageFormat.time(message.createdAt, ZoneId.systemDefault()));
        if (message.seq == lastSeenSeq) {
            int count = message.receiptCounts.readCount;
            appendTag(meta, direct ? resources.getString(R.string.chat_direct_seen)
                    : resources.getQuantityString(R.plurals.chat_message_seen_by, count, count));
        } else if (message.seq == lastSentSeq) {
            appendTag(meta, resources.getString(!direct && message.receiptCounts.deliveredCount > 0
                    ? R.string.chat_message_delivered : R.string.chat_message_sent));
        }
        show(holder.meta, meta.toString());
    }

    private static void appendReactions(Resources resources, ChatMessage message, StringBuilder text) {
        if (message.reactions.isEmpty()) return;
        List<ChatMessageFormat.ReactionPart> parts = ChatMessageFormat.reactionParts(message.reactions);
        for (int i = 0; i < parts.size(); i++) {
            ChatMessageFormat.ReactionPart part = parts.get(i);
            if (i > 0) text.append("  ");
            text.append(resources.getString(part.mine
                    ? R.string.chat_reaction_part_mine : R.string.chat_reaction_part,
                    part.emoji, part.count));
        }
    }

    private static boolean same(MessageRow a, MessageRow b) {
        return a.call == b.call && a.sendState == b.sendState && a.failure == b.failure && a.message == b.message
                && a.pendingRequest == b.pendingRequest && a.pendingFileRequest == b.pendingFileRequest;
    }
    static final class Holder extends RecyclerView.ViewHolder {
        final TextView message, author, quoteAuthor, quoteBody, meta, reactions, time;
        final View quote;
        final ImageView thumbnail;
        int quoteGeneration;
        Subscription lookup = Subscription.NONE, imageRequest = Subscription.NONE;
        void clearQuote() {
            quoteGeneration++;
            lookup.close();
            imageRequest.close();
            lookup = imageRequest = Subscription.NONE;
            thumbnail.setImageDrawable(null);
            thumbnail.setVisibility(View.GONE);
            quote.setOnClickListener(null);
            quote.setOnLongClickListener(null);
            quote.setVisibility(View.GONE);
            quote.setContentDescription(null);
            quoteBody.setText(null);
            quoteAuthor.setText(null);
        }
        View card;
        final View bubble;
        final LinearLayout media;
        final java.util.List<Subscription> mediaRequests = new java.util.ArrayList<>();
        List<ChatMessage.Attachment> boundMedia = java.util.Collections.emptyList();
        boolean sameMedia(ChatMessage next) {
            if (boundMedia.size() != next.attachments.size()) return false;
            for (int i = 0; i < boundMedia.size(); i++) {
                ChatMessage.Attachment old = boundMedia.get(i), file = next.attachments.get(i);
                if (!old.id.equals(file.id) || !old.mimeType.equals(file.mimeType)
                        || !old.fileName.equals(file.fileName) || old.sizeBytes != file.sizeBytes) return false;
            }
            return true;
        }
        void clearMedia() {
            boundMedia = java.util.Collections.emptyList();
            for (Subscription request : mediaRequests) request.close();
            mediaRequests.clear();
            media.removeAllViews();
        }
        String boundKey;
        final Button retry;
        Holder(@NonNull View itemView) {
            super(itemView);
            time = itemView.findViewById(R.id.chat_time_separator);
            message = itemView.findViewById(R.id.chat_message_text);
            bubble = itemView.findViewById(R.id.chat_message_bubble);
            media = itemView.findViewById(R.id.chat_message_media);
            author = itemView.findViewById(R.id.chat_message_author);
            quote = itemView.findViewById(R.id.chat_message_quote);
            quoteAuthor = itemView.findViewById(R.id.chat_quote_author);
            quoteBody = itemView.findViewById(R.id.chat_quote_body);
            thumbnail = itemView.findViewById(R.id.chat_quote_image);
            thumbnail.setClipToOutline(true);
            meta = itemView.findViewById(R.id.chat_message_meta);
            reactions = itemView.findViewById(R.id.chat_message_reactions);
            retry = itemView.findViewById(R.id.chat_message_retry);
        }
    }
}
