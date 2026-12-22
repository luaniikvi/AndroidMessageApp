package com.example.androidmessageapp.feature.chat.ui;

import android.content.Context;
import com.example.androidmessageapp.R;
import com.example.androidmessageapp.feature.chat.model.MessageRow;
import com.example.androidmessageapp.feature.calls.model.Call;

public final class ChatCallHistory {
    private ChatCallHistory() {}

    public static java.util.List<MessageRow> rows(Context context, String actor, String id,
            java.util.List<Call> calls) {
        java.util.List<MessageRow> rows = new java.util.ArrayList<>();
        for (Call entry : calls) {
            if (!id.equals(entry.conversationId) || !entry.ended()) continue;
            boolean outgoing = entry.callerId.equals(actor);
            boolean video = "VIDEO".equals(entry.mode);
            boolean missed = entry.connectedAt == null && ("MISSED".equals(entry.endReason)
                    || "CANCELLED".equals(entry.endReason));
            int title = video ? R.string.chat_call_video : R.string.chat_call_audio;
            if (missed) title = outgoing ? (video ? R.string.chat_unanswered_video : R.string.chat_unanswered_audio)
                    : (video ? R.string.chat_missed_video : R.string.chat_missed_audio);
            long seconds = entry.durationSeconds(java.time.Instant.now());
            String subtitle = entry.connectedAt == null
                    ? android.text.format.DateFormat.getTimeFormat(context).format(java.util.Date.from(java.time.Instant.parse(entry.createdAt)))
                    : seconds < 60 ? context.getString(R.string.chat_call_seconds, seconds)
                    : context.getString(R.string.chat_call_minutes, seconds / 60, seconds % 60);
            if ("DECLINED".equals(entry.endReason)) subtitle = context.getString(R.string.social_declined) + " · " + subtitle;
            else if (!missed && entry.connectedAt == null) subtitle = context.getString(R.string.chat_call_failed) + " · " + subtitle;
            rows.add(MessageRow.call(entry.id, new MessageRow.CallEntry(java.time.Instant.parse(entry.createdAt),
                    context.getString(title),
                    subtitle, outgoing, missed, video)));
        }
        rows.sort(java.util.Comparator.comparing(row -> row.call.time));
        return rows;
    }
}
