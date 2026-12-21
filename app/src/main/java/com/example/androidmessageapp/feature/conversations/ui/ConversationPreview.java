package com.example.androidmessageapp.feature.conversations.ui;

import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.MenuItem;
import android.view.View;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.appcompat.widget.PopupMenu;
import com.example.androidmessageapp.R;
import com.example.androidmessageapp.feature.chat.ui.ChatMediaViews;
import com.example.androidmessageapp.feature.chat.model.ChatMessage;
import com.example.androidmessageapp.core.contracts.ApiError;
import com.example.androidmessageapp.core.contracts.Callback;
import com.example.androidmessageapp.core.contracts.Subscription;
import com.example.androidmessageapp.core.ui.Ui;
import com.example.androidmessageapp.data.social.model.Conversation;
import com.example.androidmessageapp.data.social.model.Page;
import com.example.androidmessageapp.feature.conversations.ConversationsHost;
import com.example.androidmessageapp.feature.conversations.data.ConversationRepository.PreviewMessage;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import com.example.androidmessageapp.core.ui.MessageTime;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

/** A read-only snapshot. Only the menu below it accepts conversation actions. */
final class ConversationPreview extends Dialog {
    private final ConversationsHost graph;
    private final Conversation conversation;
    private final LinearLayout messages;
    private final ScrollView scroll;
    private final int width;
    private final ChatMediaViews media;
    private Subscription request = Subscription.NONE;

    ConversationPreview(Context context, ConversationsHost graph, Conversation conversation, PopupMenu menu) {
        super(context);
        this.graph = graph;
        this.conversation = conversation;
        media = new ChatMediaViews(context, graph.actorId(), conversation.id);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        Window window = getWindow();
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.setDimAmount(.62f);
        setCanceledOnTouchOutside(true);
        setTitle(conversation.title);
        int screen = context.getResources().getConfiguration().screenWidthDp;
        width = dp(Math.min(520, screen - 32));
        int height = dp(context.getResources().getConfiguration().screenHeightDp);
        LinearLayout body = column();
        body.setOnClickListener(v -> dismiss());
        LinearLayout card = column();
        card.setBackground(pill(R.color.messy_surface, 26));
        card.setClickable(true);
        card.setClipToOutline(true);
        body.addView(card, new LinearLayout.LayoutParams(MATCH_PARENT, 0, 1));
        TextView title = label(conversation.title, 16, R.color.messy_text);
        title.setSingleLine();
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        title.setPadding(dp(16), dp(12), dp(16), dp(8));
        card.addView(title);
        scroll = new ScrollView(context);
        scroll.setFillViewport(true);
        messages = column();
        messages.setGravity(Gravity.BOTTOM);
        messages.setPadding(dp(12), dp(8), dp(12), dp(14));
        scroll.addView(messages, MATCH_PARENT, WRAP_CONTENT);
        card.addView(scroll, MATCH_PARENT, MATCH_PARENT);
        if (menu != null) {
            ScrollView actions = new ScrollView(context);
            actions.setBackground(pill(R.color.messy_surface, 22));
            actions.setClipToOutline(true);
            LinearLayout choices = column();
            actions.addView(choices);
            for (int i = 0; i < menu.getMenu().size(); i++) {
                MenuItem item = menu.getMenu().getItem(i);
                TextView row = label(item.getTitle(), 16, R.color.messy_text);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setCompoundDrawablesRelativeWithIntrinsicBounds(icon(item.getItemId()), 0, 0, 0);
                row.setCompoundDrawableTintList(ColorStateList.valueOf(context.getColor(R.color.messy_text)));
                row.setCompoundDrawablePadding(dp(14));
                row.setPadding(dp(20), dp(6), dp(20), dp(6));
                row.setMinHeight(dp(48));
                row.setBackgroundResource(android.R.drawable.list_selector_background);
                row.setOnClickListener(v -> {
                    dismiss();
                    if (!graph.isClosed()) menu.getMenu().performIdentifierAction(item.getItemId(), 0);
                });
                choices.addView(row);
            }
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    Math.min(width, dp(268)), Math.min(dp(48 * choices.getChildCount()), height * 35 / 100));
            params.topMargin = dp(12);
            body.addView(actions, params);
        }
        setContentView(body);
        window.setLayout(width, height * 88 / 100);
    }

    @Override protected void onStart() {
        super.onStart();
        load();
    }

    @Override protected void onStop() {
        request.close();
        media.close();
        super.onStop();
    }

    private void load() {
        messages.removeAllViews();
        messages.addView(label(getContext().getString(R.string.chat_loading), 15, R.color.messy_sub));
        request = graph.conversations().preview(conversation.id, new Callback<Page<PreviewMessage>>() {
            @Override public void onSuccess(Page<PreviewMessage> page) {
                messages.removeAllViews();
                if (page.items.isEmpty()) {
                    messages.addView(label(getContext().getString(R.string.social_no_message), 15, R.color.messy_sub));
                }
                PreviewMessage previous = null;
                for (PreviewMessage message : page.items) {
                    addMessage(message, previous);
                    previous = message;
                }
                // Position the snapshot after measurement, before the first frame is drawn.
                androidx.core.view.OneShotPreDrawListener.add(scroll,
                        () -> scroll.scrollTo(0, messages.getHeight() - scroll.getHeight()));
            }

            @Override public void onError(ApiError error) {
                messages.removeAllViews();
                TextView status = label(getContext().getString(Ui.errorText(error)), 15, R.color.messy_sub);
                messages.addView(status);
                if (!error.accessLost()) {
                    TextView retry = label(getContext().getString(R.string.social_retry), 16, R.color.messy_ink);
                    retry.setMinHeight(dp(48));
                    retry.setOnClickListener(v -> load());
                    messages.addView(retry);
                }
            }
        });
    }

    private void addMessage(PreviewMessage message, PreviewMessage previous) {
        boolean mine = graph.actorId().equals(message.sender);
        ZoneId zone = ZoneId.systemDefault();
        Instant sent = Instant.parse(message.createdAt);
        boolean gap = MessageTime.startsGroup(previous == null ? null : Instant.parse(previous.createdAt), sent, zone);
        if (gap) {
            TextView time = label(MessageTime.label(sent, zone, LocalDate.now(zone),
                    getContext().getString(R.string.inbox_yesterday)), 12, R.color.messy_sub);
            time.setPadding(0, dp(12), 0, dp(6));
            messages.addView(time);
        }
        String content = message.text;
        if (message.recalled) content = getContext().getString(R.string.chat_message_recalled);
        else if ("POLL".equals(message.type)) content = getContext().getString(R.string.chat_message_poll);
        LinearLayout bubble = column();
        bubble.setGravity(mine ? Gravity.END : Gravity.START);
        for (ChatMessage.Attachment file : message.attachments) {
            if (!media.addPreview(bubble, file)) {
                content = "\uD83D\uDCCE " + file.fileName + (content == null || content.isEmpty() ? "" : "\n" + content);
            }
        }
        if (content != null && !content.isEmpty()) {
            TextView caption = label(content, 16, mine ? R.color.messy_white : R.color.messy_text);
            caption.setMaxWidth(width * 76 / 100);
            caption.setGravity(Gravity.START);
            caption.setPadding(dp(13), dp(8), dp(13), dp(8));
            caption.setBackground(pill(mine ? R.color.messy_brand_blue : R.color.messy_outline, 19));
            bubble.addView(caption);
        }
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT);
        params.gravity = mine ? Gravity.END : Gravity.START;
        params.topMargin = dp(gap || previous.sender.equals(message.sender) ? 2 : 9);
        messages.addView(bubble, params);
    }

    private static int icon(int action) {
        if (action == R.id.open_chat_bubble) return R.drawable.messy_ic_chat;
        switch (action) {
            case 1: return R.drawable.social_ic_pin;
            case 2: return R.drawable.messy_ic_eye;
            case 3: return R.drawable.social_ic_mute;
            case 4: return R.drawable.social_ic_group;
            case 5: return R.drawable.messy_ic_plus;
            case 6: return R.drawable.social_ic_call;
            case 7: return R.drawable.social_ic_video;
            default: return android.R.drawable.ic_menu_recent_history;
        }
    }

    private LinearLayout column() {
        LinearLayout column = new LinearLayout(getContext());
        column.setOrientation(LinearLayout.VERTICAL);
        return column;
    }

    private TextView label(CharSequence text, int size, int color) {
        TextView view = new TextView(getContext());
        view.setText(text);
        view.setTextSize(size);
        view.setTextColor(getContext().getColor(color));
        view.setGravity(Gravity.CENTER);
        return view;
    }

    private GradientDrawable pill(int color, int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(getContext().getColor(color));
        shape.setCornerRadius(dp(radius));
        return shape;
    }

    private int dp(int value) {
        return Math.round(value * getContext().getResources().getDisplayMetrics().density);
    }
}
