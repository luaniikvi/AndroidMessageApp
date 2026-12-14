package com.example.androidmessageapp.feature.chat.ui;

import android.content.Context;
import android.content.res.Resources;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;
import com.example.androidmessageapp.R;
import com.example.androidmessageapp.feature.chat.model.ChatMessage;
import com.example.androidmessageapp.feature.chat.model.MessageRow;
import java.time.ZoneId;
import java.util.List;

/** Stable identity and item-level updates; message text is never written to logs. */
final class ChatMessageAdapter extends ListAdapter<MessageRow, ChatMessageAdapter.Holder> {
    interface Actions {
        void retry(MessageRow row);
        /** Explicit discard of a permanently failed send; may be a no-op where not offered. */
        default void discard(MessageRow row) { }
        void openPoll(ChatMessage message);
        void select(ChatMessage message);
        void copy(ChatMessage message);
        void messageMenu(View anchor, ChatMessage message);
    }
    private Actions actions;
    private String selfUserId = "";
    private List<MessageRow> submittedRows = java.util.Collections.emptyList();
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
    void setSelfUserId(String selfUserId) { this.selfUserId = selfUserId == null ? "" : selfUserId; }
    int positionOf(String key) {
        List<MessageRow> rows = getCurrentList();
        for (int i = 0; i < rows.size(); i++) if (rows.get(i).stableKey.equals(key)) return i;
        return RecyclerView.NO_POSITION;
    }
    @NonNull @Override public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new Holder(LayoutInflater.from(parent.getContext())
                .inflate(R.layout.chat_message_row, parent, false));
    }
    @Override public void onBindViewHolder(@NonNull Holder holder, int position) {
        MessageRow row = getItem(position);
        holder.message.setText(label(holder.message.getContext(), row));
        boolean mine = row.message != null
                ? ChatMessageFormat.isMine(row.message.senderId, selfUserId) : true;
        holder.message.setTextAlignment(mine
                ? View.TEXT_ALIGNMENT_VIEW_END : View.TEXT_ALIGNMENT_VIEW_START);
        holder.retry.setVisibility(row.sendState == MessageRow.SendState.FAILED ? View.VISIBLE : View.GONE);
        holder.retry.setOnClickListener(v -> { if (actions != null) actions.retry(row); });
        holder.retry.setOnLongClickListener(v -> {
            if (actions == null || row.sendState != MessageRow.SendState.FAILED) return false;
            actions.discard(row);
            return true;
        });
        ChatMessage message = row.message;
        holder.itemView.setOnClickListener(v -> {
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

    private String label(Context context, MessageRow row) {
        String selfLabel = context.getString(R.string.chat_sender_self);
        if (row.message == null) {
            String body = row.pendingRequest != null ? row.pendingRequest.text
                    : row.pendingFileRequest == null ? "" : row.pendingFileRequest.text;
            String state = context.getString(row.sendState == MessageRow.SendState.FAILED
                    ? R.string.chat_message_not_sent : R.string.chat_message_sending);
            return selfLabel + "\n" + (body == null ? "" : body) + "\n" + state;
        }
        ChatMessage message = row.message;
        StringBuilder text = new StringBuilder();
        text.append(ChatMessageFormat.senderTag(message.senderId, selfUserId, selfLabel))
                .append(" \u00B7 ")
                .append(ChatMessageFormat.time(message.createdAt, ZoneId.systemDefault()));
        if (message.recalled) {
            return text.append('\n').append(context.getString(R.string.chat_message_recalled)).toString();
        }
        if (message.forwarded) {
            text.append('\n').append(context.getString(R.string.chat_message_forwarded));
        }
        if (message.pinned) {
            text.append('\n').append(context.getString(R.string.chat_message_pinned));
        }
        if (message.replyTo != null) {
            text.append('\n').append(replyLine(context, message.replyTo));
        }
        String body = body(context, message);
        if (!body.isEmpty()) text.append('\n').append(body);
        appendReceipts(context.getResources(), message, text);
        appendReactions(context.getResources(), message, text);
        return text.toString();
    }

    private static String body(Context context, ChatMessage message) {
        if (message.type == ChatMessage.Type.POLL) {
            return context.getString(R.string.chat_message_poll);
        }
        if (message.type == ChatMessage.Type.FILE) {
            StringBuilder body = new StringBuilder();
            if (message.text != null && !message.text.isEmpty()) body.append(message.text);
            for (ChatMessage.Attachment attachment : message.attachments) {
                if (body.length() > 0) body.append('\n');
                body.append(attachment.fileName);
            }
            return body.toString();
        }
        return message.text == null ? "" : message.text;
    }

    private static String replyLine(Context context, ChatMessage.ReplyPreview reply) {
        String preview;
        if (reply.recalled) {
            preview = context.getString(R.string.chat_message_reply_recalled);
        } else if (reply.type == ChatMessage.Type.FILE) {
            preview = context.getString(R.string.chat_message_reply_file);
        } else if (reply.type == ChatMessage.Type.POLL) {
            preview = context.getString(R.string.chat_message_reply_poll);
        } else {
            String text = ChatMessageFormat.preview(reply.textPreview);
            preview = text.isEmpty() ? context.getString(R.string.chat_message_reply_message) : text;
        }
        return context.getString(R.string.chat_message_reply_line, preview);
    }

    private static void appendReceipts(Resources resources, ChatMessage message, StringBuilder text) {
        if (message.receiptCounts.recipientCount <= 0) return;
        if (message.receiptCounts.readCount > 0) {
            text.append('\n').append(resources.getQuantityString(R.plurals.chat_message_seen_by,
                    message.receiptCounts.readCount, message.receiptCounts.readCount));
        } else if (message.receiptCounts.deliveredCount > 0) {
            text.append('\n').append(resources.getString(R.string.chat_message_delivered));
        }
    }

    private static void appendReactions(Resources resources, ChatMessage message, StringBuilder text) {
        if (message.reactions.isEmpty()) return;
        List<ChatMessageFormat.ReactionPart> parts = ChatMessageFormat.reactionParts(message.reactions);
        text.append('\n');
        for (int i = 0; i < parts.size(); i++) {
            ChatMessageFormat.ReactionPart part = parts.get(i);
            if (i > 0) text.append("  ");
            text.append(resources.getString(part.mine
                    ? R.string.chat_reaction_part_mine : R.string.chat_reaction_part,
                    part.emoji, part.count));
        }
    }

    private static boolean same(MessageRow a, MessageRow b) {
        return a.sendState == b.sendState && a.failure == b.failure && a.message == b.message
                && a.pendingRequest == b.pendingRequest && a.pendingFileRequest == b.pendingFileRequest;
    }
    static final class Holder extends RecyclerView.ViewHolder {
        final TextView message;
        final Button retry;
        Holder(@NonNull View itemView) {
            super(itemView); message = itemView.findViewById(R.id.chat_message_text);
            retry = itemView.findViewById(R.id.chat_message_retry);
        }
    }
}
