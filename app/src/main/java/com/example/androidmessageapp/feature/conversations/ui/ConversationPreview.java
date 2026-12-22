package com.example.androidmessageapp.feature.conversations.ui;

import android.app.Dialog;
import com.example.androidmessageapp.feature.chat.ui.ChatCallHistory;
import com.example.androidmessageapp.feature.chat.model.MessageRow;
import java.util.List;
import java.util.Collections;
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
import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

/** A snapshot without read receipts. Calling back requires a separate button tap. */
final class ConversationPreview extends Dialog {
    private final ConversationsHost graph;
    private final Conversation conversation;
    private final LinearLayout messages;
    private final int width;
    private final ChatMediaViews media;
    private Subscription history = Subscription.NONE, disk = Subscription.NONE;
    private java.util.Map<String,String> names = Collections.emptyMap();
    private List<MessageRow> items, calls = Collections.emptyList();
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
        messages = column();
        messages.setGravity(Gravity.CENTER);
        messages.setPadding(dp(8), dp(4), dp(8), dp(12));
        card.addView(messages, MATCH_PARENT, MATCH_PARENT);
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
        history.close();
        disk.close();
        request.close();
        if (messages.getChildAt(0) instanceof androidx.recyclerview.widget.RecyclerView)
            ((androidx.recyclerview.widget.RecyclerView) messages.getChildAt(0)).setAdapter(null);
        media.close();
        super.onStop();
    }

    private void render() {
        if (items == null) return;
        List<MessageRow> merged = MessageRow.interleave(items, calls);
        List<MessageRow> rows = merged.subList(Math.max(0, merged.size()-12), merged.size());
        boolean direct = conversation.peer != null;
        if (messages.getChildAt(0) instanceof androidx.recyclerview.widget.RecyclerView) {
            androidx.recyclerview.widget.RecyclerView list = (androidx.recyclerview.widget.RecyclerView) messages.getChildAt(0);
            if (!rows.isEmpty()) {
                media.updateSnapshot(list, direct, names, rows);
                return;
            }
            list.setAdapter(null);
        }
        messages.removeAllViews();
        if (rows.isEmpty()) {
            messages.addView(label(getContext().getString(R.string.social_no_message), 15, R.color.messy_sub));
        } else {
            messages.addView(media.snapshot(getContext(), graph.actorId(), conversation.title,
                    direct, names, direct && !conversation.peer.blocked ? video -> {
                        if (graph.isClosed()) return;
                        dismiss();
                        graph.navigator().open(new com.example.androidmessageapp.core.contracts.Route(
                                com.example.androidmessageapp.core.contracts.Route.Name.StartCall,
                                conversation.id, video ? "VIDEO" : "AUDIO"));
                    } : null, rows), MATCH_PARENT, MATCH_PARENT);
        }
    }

    private void showItems(List<ChatMessage> page) {
        items = new java.util.ArrayList<>();
        for (ChatMessage message : page) items.add(MessageRow.sent(message));
        render();
    }

    private void load() {
        history.close();
        disk.close();
        items = null;
        calls = Collections.emptyList();
        messages.removeAllViews();
        messages.addView(label(getContext().getString(R.string.chat_loading), 15, R.color.messy_sub));
        history = graph.conversations().timeline.watch(conversation.id, conversation.peer != null, snapshot -> {
            if (snapshot == null) {
                dismiss();
                return;
            }
            names = snapshot.names;
            calls = ChatCallHistory.rows(getContext(), graph.actorId(), conversation.id, snapshot.calls);
            if (items == null && !calls.isEmpty() && (conversation.summary.lastMessageAt == null
                    || !calls.get(calls.size()-1).call.time.isBefore(java.time.Instant.parse(conversation.summary.lastMessageAt))))
                items = Collections.emptyList();
            render();
        });
        disk = graph.conversations().cachedPreview(conversation.id, this::showItems);
        request = graph.conversations().preview(conversation.id, new Callback<Page<ChatMessage>>() {
            @Override public void onSuccess(Page<ChatMessage> page) {
                disk.close();
                showItems(page.items);
            }

            @Override public void onError(ApiError error) {
                if (error.accessLost()) {
                    disk.close();
                    history.close();
                    graph.conversations().timeline.forget(conversation.id);
                } else if (items != null || !calls.isEmpty()) {
                    if (items == null) showItems(Collections.emptyList());
                    return;
                }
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
