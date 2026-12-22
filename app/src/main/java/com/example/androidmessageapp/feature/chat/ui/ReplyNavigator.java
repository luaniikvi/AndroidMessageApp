package com.example.androidmessageapp.feature.chat.ui;

import android.graphics.drawable.ColorDrawable;
import android.view.View;
import android.widget.Toast;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.LinearSmoothScroller;
import androidx.recyclerview.widget.RecyclerView;
import com.example.androidmessageapp.R;
import com.example.androidmessageapp.feature.chat.model.ChatSnapshot;
import com.example.androidmessageapp.feature.chat.model.MessageRow;
import java.util.HashSet;
import java.util.Set;

/** Follows opaque history cursors only while a user-requested jump is pending. */
final class ReplyNavigator {
    private final RecyclerView list;
    private final LinearLayoutManager layout;
    private final ChatMessageAdapter adapter;
    private final ChatViewModel model;
    private final View cancel;
    private final Set<String> requested = new HashSet<>();
    private String target;
    private int generation;
    private boolean scrolling;
    private View highlighted;
    private final Runnable advance = this::advance;
    private final Runnable clear = this::clearHighlight;

    ReplyNavigator(RecyclerView list, LinearLayoutManager layout, ChatMessageAdapter adapter,
            ChatViewModel model, View cancel) {
        this.list = list;
        this.layout = layout;
        this.adapter = adapter;
        this.model = model;
        this.cancel = cancel;
        cancel.setOnClickListener(v -> cancel());
    }

    void jump(String id) {
        cancel();
        target = id;
        changed();
    }

    void changed() {
        if (target == null || scrolling) return;
        list.removeCallbacks(advance);
        list.post(advance);
    }

    boolean active() { return target != null; }

    void cancel() {
        generation++;
        target = null;
        if (scrolling && list.getScrollState() == RecyclerView.SCROLL_STATE_SETTLING) list.stopScroll();
        scrolling = false;
        list.removeCallbacks(advance);
        requested.clear();
        cancel.setVisibility(View.GONE);
        clearHighlight();
    }

    private void advance() {
        if (target == null || scrolling) return;
        ChatSnapshot state = model.snapshot();
        if (!state.active || !state.searchQuery.isEmpty()) { cancel(); return; }
        boolean found = false;
        for (MessageRow row : state.messages) {
            if (row.message != null && target.equals(row.message.id)) { found = true; break; }
        }
        if (found) {
            int position = adapter.messagePosition(target);
            // A pending DiffUtil commit will call changed() again.
            if (position != RecyclerView.NO_POSITION && adapter.getCurrentList().size() == state.messages.size())
                scroll(position);
            return;
        }
        cancel.setVisibility(View.VISIBLE);
        if (state.loadingHistory) return;
        if (state.historyFailure != null && !requested.isEmpty()) { fail(R.string.chat_reply_failed); return; }
        if (state.historyLoaded && state.olderCursor == null) { fail(R.string.chat_reply_missing); return; }
        if (!requested.add(state.olderCursor)) { fail(R.string.chat_reply_failed); return; }
        model.older();
    }

    private void fail(int reason) {
        cancel();
        Toast.makeText(list.getContext(), reason, Toast.LENGTH_SHORT).show();
    }

    private void scroll(int position) {
        scrolling = true;
        cancel.setVisibility(View.GONE);
        int ticket = generation;
        if (Math.abs(layout.findFirstVisibleItemPosition() - position) > 12) {
            layout.scrollToPositionWithOffset(position, list.getHeight() / 3);
        }
        LinearSmoothScroller scroller = new LinearSmoothScroller(list.getContext()) {
            @Override public int calculateDtToFit(int start, int end, int top, int bottom, int preference) {
                return top - start + Math.max(0, (bottom - top - (end - start)) / 2);
            }
            @Override protected void onStop() {
                super.onStop();
                list.postOnAnimation(() -> finish(ticket));
            }
        };
        scroller.setTargetPosition(position);
        layout.startSmoothScroll(scroller);
    }

    private void finish(int ticket) {
        if (generation != ticket || target == null) return;
        // SmoothScroller stops when its final deceleration starts, before the row settles.
        if (list.getScrollState() == RecyclerView.SCROLL_STATE_SETTLING) {
            list.postOnAnimation(() -> finish(ticket));
            return;
        }
        int position = adapter.messagePosition(target);
        View row = position < 0 ? null : layout.findViewByPosition(position);
        if (row == null) { cancel(); return; }
        cancel();
        highlighted = row;
        row.setForeground(new ColorDrawable((row.getContext().getColor(R.color.messy_ink) & 0xffffff) | 0x30000000));
        list.postDelayed(clear, 1200);
    }

    private void clearHighlight() {
        list.removeCallbacks(clear);
        if (highlighted != null) highlighted.setForeground(null);
        highlighted = null;
    }
}
