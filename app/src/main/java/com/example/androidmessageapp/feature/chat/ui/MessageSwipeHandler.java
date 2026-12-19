package com.example.androidmessageapp.feature.chat.ui;

import android.animation.ValueAnimator;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.animation.DecelerateInterpolator;
import androidx.annotation.NonNull;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.recyclerview.widget.RecyclerView;
import com.example.androidmessageapp.R;
import com.example.androidmessageapp.feature.chat.model.ChatMessage;
import java.util.function.Consumer;

/** Horizontal message actions never dismiss a row or change its adapter position. */
final class MessageSwipeHandler extends RecyclerView.ItemDecoration
        implements RecyclerView.OnItemTouchListener, RecyclerView.OnChildAttachStateChangeListener {
    private final RecyclerView list;
    private final ChatMessageAdapter adapter;
    private final String selfId;
    private final Consumer<ChatMessage> reply, forward;
    private final Drawable arrow;
    private final float density;
    private final int slop;
    private ChatMessageAdapter.Holder target;
    private String messageId;
    private float startX, startY, threshold;
    private boolean ready, replying;
    private ValueAnimator returning;

    MessageSwipeHandler(RecyclerView list, ChatMessageAdapter adapter, String selfId,
            Consumer<ChatMessage> reply, Consumer<ChatMessage> forward) {
        this.list = list;
        this.adapter = adapter;
        this.selfId = selfId;
        this.reply = reply;
        this.forward = forward;
        density = list.getResources().getDisplayMetrics().density;
        slop = ViewConfiguration.get(list.getContext()).getScaledTouchSlop();
        arrow = AppCompatResources.getDrawable(list.getContext(), R.drawable.chat_swipe_action).mutate();
        list.addItemDecoration(this);
        list.addOnItemTouchListener(this);
        list.addOnChildAttachStateChangeListener(this);
    }

    @Override public boolean onInterceptTouchEvent(@NonNull RecyclerView recycler, @NonNull MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                reset();
                View row = list.findChildViewUnder(event.getX(), event.getY());
                if (row == null || list.getScrollState() != RecyclerView.SCROLL_STATE_IDLE) return false;
                ChatMessageAdapter.Holder holder = (ChatMessageAdapter.Holder) list.getChildViewHolder(row);
                // Keep the space below the timestamp in the swipe target for short messages.
                if (holder.time.getVisibility() == View.VISIBLE
                        && event.getY() < row.getY() + holder.time.getBottom() - holder.time.getPaddingBottom()) return false;
                ChatMessage message = adapter.messageAt(holder.getBindingAdapterPosition());
                if (message == null || message.recalled) return false;
                // Leave a playing voice message's seek gesture to its waveform.
                View seek = row.findViewById(R.id.chat_voice_seek);
                if (seek != null && seek.isEnabled()) {
                    Rect bounds = new Rect();
                    seek.getDrawingRect(bounds);
                    list.offsetDescendantRectToMyCoords(seek, bounds);
                    if (bounds.contains((int) event.getX(), (int) event.getY())) return false;
                }
                target = holder;
                messageId = message.id;
                startX = event.getX();
                startY = event.getY();
                break;
            case MotionEvent.ACTION_MOVE:
                if (target == null) break;
                float dx = event.getX() - startX;
                float dy = event.getY() - startY;
                if (Math.max(Math.abs(dx), Math.abs(dy)) <= slop) break;
                if (Math.abs(dx) <= Math.abs(dy) * 1.25f || !drag(dx)) {
                    reset();
                    break;
                }
                if (list.getParent() != null) list.getParent().requestDisallowInterceptTouchEvent(true);
                return true;
            default:
                reset();
        }
        return false;
    }

    @Override public void onTouchEvent(@NonNull RecyclerView recycler, @NonNull MotionEvent event) {
        if (target == null || returning != null) return;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_MOVE:
                if (!drag(event.getX() - startX)) restore();
                break;
            case MotionEvent.ACTION_UP:
                float dx = event.getX() - startX;
                ChatMessage message = currentMessage();
                boolean commit = message != null && drag(dx) && ready;
                boolean doReply = replying;
                restore();
                if (commit) (doReply ? reply : forward).accept(message);
                break;
            default:
                // Cancellation, including a second pointer, can never invoke an action.
                restore();
        }
    }

    private ChatMessage currentMessage() {
        ChatMessage message = adapter.messageAt(target.getBindingAdapterPosition());
        return message != null && !message.recalled && message.id.equals(messageId) ? message : null;
    }

    private boolean drag(float dx) {
        ChatMessage message = currentMessage();
        if (message == null) return false;
        boolean mine = ChatMessageFormat.isMine(message.senderId, selfId);
        boolean isReply = mine ? dx < 0 : dx > 0;
        if (!isReply && (forward == null || message.type == ChatMessage.Type.POLL)) return false;

        float distance = Math.abs(dx);
        // On a short bubble the finger may start less than 56dp from the outward edge.
        float room = dx < 0 ? startX : list.getWidth() - startX;
        threshold = Math.max(24 * density, Math.min(56 * density, room * .75f));
        boolean crossed = distance >= threshold;
        if (crossed && (!ready || replying != isReply)) {
            target.itemView.performHapticFeedback(HapticFeedbackConstants.GESTURE_START);
        }
        ready = crossed;
        replying = isReply;
        // Resist overdrag. Even a single emoji stays visible when pulled toward the screen edge.
        float travel = Math.min(distance, threshold) + Math.max(0, distance - threshold) * .2f;
        float center = target.itemView.getLeft() + target.bubble.getLeft() + target.bubble.getWidth() / 2f;
        float limit = Math.min(76 * density, dx < 0 ? center : list.getWidth() - center);
        translateMessage(Math.copySign(Math.min(limit, travel), dx));
        list.invalidate();
        return true;
    }

    @Override public void onDrawOver(@NonNull Canvas canvas, @NonNull RecyclerView parent,
            @NonNull RecyclerView.State state) {
        if (target == null) return;
        View row = target.itemView;
        float offset = row.getTranslationX();
        if (offset == 0) return;
        View bubble = target.bubble;
        float center = row.getX() + (offset > 0 ? bubble.getLeft() - 22 * density
                : bubble.getRight() + 22 * density);
        float progress = ready ? 1f : Math.min(1f, Math.abs(offset) / threshold);
        int radius = Math.round((12 + 5 * progress) * density);
        canvas.save();
        canvas.translate(center, row.getY() + bubble.getTop() + bubble.getHeight() / 2f);
        if (!replying) canvas.scale(-1, 1);
        arrow.setBounds(-radius, -radius, radius, radius);
        arrow.setAlpha(Math.round(255 * progress));
        arrow.draw(canvas);
        canvas.restore();
    }

    private void translateMessage(float offset) {
        target.itemView.setTranslationX(offset);
        target.time.setTranslationX(-offset);
    }

    private void restore() {
        View row = target.itemView;
        if (!ValueAnimator.areAnimatorsEnabled() || row.getTranslationX() == 0) {
            reset();
            return;
        }
        ready = false;
        returning = ValueAnimator.ofFloat(row.getTranslationX(), 0);
        returning.setDuration(160);
        returning.setInterpolator(new DecelerateInterpolator());
        returning.addUpdateListener(animation -> {
            translateMessage((float) animation.getAnimatedValue());
            list.invalidate();
            if (animation.getAnimatedFraction() == 1f) {
                target = null;
                returning = null;
            }
        });
        returning.start();
    }

    void reset() {
        if (returning != null) returning.cancel();
        returning = null;
        if (target != null && target.itemView.getTranslationX() != 0) {
            translateMessage(0);
            list.invalidate();
        }
        target = null;
        ready = false;
    }

    @Override public void onChildViewDetachedFromWindow(@NonNull View view) {
        if (target != null && target.itemView == view) reset();
    }

    @Override public void onChildViewAttachedToWindow(@NonNull View view) { }
    @Override public void onRequestDisallowInterceptTouchEvent(boolean disallowIntercept) {
        if (disallowIntercept && returning == null) reset();
    }

    void close() {
        reset();
        list.removeOnItemTouchListener(this);
        list.removeOnChildAttachStateChangeListener(this);
        list.removeItemDecoration(this);
    }
}
