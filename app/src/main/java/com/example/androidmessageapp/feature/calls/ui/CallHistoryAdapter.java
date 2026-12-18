package com.example.androidmessageapp.feature.calls.ui;

import android.view.*;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.*;
import com.example.androidmessageapp.R;
import com.example.androidmessageapp.databinding.SocialConversationRowBinding;
import com.example.androidmessageapp.feature.calls.model.Call;
import com.example.androidmessageapp.core.ui.Ui;
import com.example.androidmessageapp.core.ui.Avatar;
import com.example.androidmessageapp.feature.calls.model.CallPeer;
import com.example.androidmessageapp.core.contracts.AttachmentGateway;
import java.time.Instant;
import java.util.function.Consumer;

public final class CallHistoryAdapter extends ListAdapter<CallHistoryAdapter.Row, CallHistoryAdapter.Holder> {
    public static final class Row {
        final Call call; final CallPeer conversation;
        public Row(Call call, CallPeer conversation) { this.call = call; this.conversation = conversation; }
        boolean sameContent(Row other) {
            if (!call.contentKey.equals(other.call.contentKey)) return false;
            if (conversation == null || other.conversation == null) return conversation == other.conversation;
            return conversation.title.equals(other.conversation.title)
                    && java.util.Objects.equals(conversation.avatarAttachmentId, other.conversation.avatarAttachmentId);
        }
    }
    private final String actorId; private final Consumer<Call> redial; private final AttachmentGateway attachments;
    private final java.util.Set<Holder> holders = new java.util.HashSet<>();
    public CallHistoryAdapter(String actorId, AttachmentGateway attachments, Consumer<Call> redial) {
        super(new DiffUtil.ItemCallback<Row>() {
            public boolean areItemsTheSame(@NonNull Row a, @NonNull Row b) { return a.call.id.equals(b.call.id); }
            public boolean areContentsTheSame(@NonNull Row a, @NonNull Row b) { return a.sameContent(b); }
        }); this.actorId = actorId; this.attachments = attachments; this.redial = redial;
    }
    @NonNull public Holder onCreateViewHolder(@NonNull ViewGroup parent, int type) { Holder h = new Holder(SocialConversationRowBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false)); holders.add(h); return h; }
    public void onBindViewHolder(@NonNull Holder h, int position) {
        Row row = getItem(position); Call c = row.call; android.content.Context context = h.b.getRoot().getContext();
        int direction = c.callerId.equals(actorId) ? R.string.social_outgoing : R.string.social_incoming;
        if (c.calleeId.equals(actorId) && "MISSED".equals(c.endReason)) direction = R.string.social_missed;
        else if ("DECLINED".equals(c.endReason)) direction = R.string.social_declined;
        boolean video = "VIDEO".equals(c.mode);
        boolean missed = direction == R.string.social_missed;
        h.b.title.setText(row.conversation == null ? context.getString(R.string.social_unknown_peer) : row.conversation.title);
        h.b.title.setTextColor(context.getColor(missed ? R.color.messy_danger : R.color.messy_text));
        h.b.preview.setMaxLines(2);
        h.b.preview.setText(context.getString(R.string.social_history_row, context.getString(direction),
                context.getString(video ? R.string.social_video_call : R.string.social_audio_call), Ui.time(c.createdAt, true)));
        h.avatar.bind(attachments, h.b.avatar, row.conversation == null ? null : row.conversation.avatarAttachmentId, false);
        long seconds = c.durationSeconds(Instant.now()); h.b.time.setText(context.getString(R.string.social_duration, seconds / 60, seconds % 60));
        Ui.visible(h.b.time, c.connectedAt != null);
        Ui.visible(h.b.unread, false); Ui.visible(h.b.pinned, false); Ui.visible(h.b.muted, false);
        h.b.options.setImageResource(video ? R.drawable.social_ic_video : R.drawable.social_ic_call);
        h.b.options.setImageTintList(android.content.res.ColorStateList.valueOf(context.getColor(R.color.messy_ink)));
        h.b.options.setContentDescription(context.getString(c.ended() ? R.string.social_call_back : R.string.call_in_progress_action));
        h.b.options.setOnClickListener(v -> redial.accept(c));
        h.b.getRoot().setOnClickListener(v -> redial.accept(c));
    }
    @Override public void onViewRecycled(@NonNull Holder holder) { holder.avatar.close(); }
    @Override public void onDetachedFromRecyclerView(@NonNull RecyclerView view) { for (Holder holder : holders) holder.avatar.close(); holders.clear(); super.onDetachedFromRecyclerView(view); }
    static final class Holder extends RecyclerView.ViewHolder { final SocialConversationRowBinding b; final Avatar avatar = new Avatar(); Holder(SocialConversationRowBinding b) { super(b.getRoot()); this.b = b; } }
}
