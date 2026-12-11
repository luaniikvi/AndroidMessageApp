package com.example.androidmessageapp.chat.view;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;
import com.example.androidmessageapp.feature.chat.R;
import com.example.androidmessageapp.chat.models.ChatMessage;
import com.example.androidmessageapp.chat.models.MessageRow;
import java.util.ArrayList;
import java.util.List;

/** Stable identity and item-level updates; message text is never written to logs. */
final class ChatMessageAdapter extends ListAdapter<MessageRow, ChatMessageAdapter.Holder> {
    interface Actions {
        void retry(MessageRow row);
        void openPoll(ChatMessage message);
        void select(ChatMessage message);
        void copy(ChatMessage message);
        void messageMenu(View anchor, ChatMessage message);
    }
    private Actions actions;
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
        holder.message.setText(label(row));
        holder.retry.setVisibility(row.sendState == MessageRow.SendState.FAILED ? View.VISIBLE : View.GONE);
        holder.retry.setOnClickListener(v -> { if (actions != null) actions.retry(row); });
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
    private static String label(MessageRow row) {
        if (row.message == null) {
            String body = row.pendingRequest != null ? row.pendingRequest.text
                    : row.pendingFileRequest == null ? "" : row.pendingFileRequest.text;
            if (row.sendState == MessageRow.SendState.FAILED) return body + "\n" + "Not sent";
            return body + "\n" + "Sending…";
        }
        ChatMessage message = row.message;
        if (message.recalled) return "Message recalled";
        String body = message.type == ChatMessage.Type.FILE ? message.attachments.get(0).fileName
                : message.type == ChatMessage.Type.POLL ? "Poll" : message.text;
        if (message.forwarded) body = "Forwarded · " + body;
        if (message.replyTo != null) body = "Reply · " + body;
        if (message.pinned) body = "Pinned · " + body;
        if (message.receiptCounts.recipientCount > 0) {
            if (message.receiptCounts.readCount > 0) body += "\nSeen by " + message.receiptCounts.readCount;
            else if (message.receiptCounts.deliveredCount > 0) body += "\nDelivered";
        }
        if (!message.reactions.isEmpty()) body += "\nReactions: " + message.reactions.size();
        return body;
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
