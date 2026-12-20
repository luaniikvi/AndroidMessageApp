package com.example.androidmessageapp.feature.chat.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.TextView;
import com.example.androidmessageapp.R;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;

/** One short-lived menu owned by its chat surface, including during a room change. */
final class ChatActionSheet {
    private final BottomSheetDialog dialog;
    private final ViewGroup actions;
    private final ViewGroup reactions;

    ChatActionSheet(Context context, String text) {
        dialog = new BottomSheetDialog(context,
                com.example.androidmessageapp.R.style.ThemeOverlay_Messy_Sheet);
        dialog.setContentView(R.layout.chat_action_sheet);
        actions = dialog.findViewById(R.id.chat_sheet_actions);
        reactions = dialog.findViewById(R.id.chat_sheet_reactions);
        if (text != null && !text.isEmpty()) {
            TextView preview = actions.findViewById(R.id.chat_sheet_preview);
            preview.setText(text);
            preview.setVisibility(View.VISIBLE);
        }
    }

    void action(CharSequence label, boolean destructive, Runnable execute) {
        Button button = button(actions, execute);
        button.setText(label);
        if (destructive) {
            button.setTextColor(actions.getContext().getColor(
                    com.example.androidmessageapp.R.color.messy_danger));
        }
    }

    Button reaction(String keyword, int label, boolean mine, Runnable execute) {
        actions.findViewById(R.id.chat_reaction_scroll).setVisibility(View.VISIBLE);
        Button button = button(reactions, execute);
        button.getLayoutParams().width = ViewGroup.LayoutParams.WRAP_CONTENT;
        button.setGravity(Gravity.CENTER);
        button.setText(ChatMessageFormat.reactionEmoji(keyword));
        button.setTextSize(22f);
        button.setSelected(mine);
        String name = actions.getContext().getString(label);
        if (mine) {
            button.setBackgroundResource(R.drawable.chat_reaction_selected);
            name = actions.getContext().getString(R.string.chat_remove_reaction, name);
        }
        button.setContentDescription(name);
        button.setTooltipText(name);
        return button;
    }

    private Button button(ViewGroup parent, Runnable execute) {
        Button button = (Button) LayoutInflater.from(parent.getContext())
                .inflate(R.layout.chat_sheet_action, parent, false);
        button.setOnClickListener(view -> {
            if (!dialog.isShowing()) return;
            dismiss();
            execute.run();
        });
        parent.addView(button);
        return button;
    }

    void show(Runnable onDismiss) {
        dialog.setOnDismissListener(ignored -> onDismiss.run());
        dialog.getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);
        dialog.show();
        if (ValueAnimator.areAnimatorsEnabled()) {
            actions.setTranslationY(12f * actions.getResources().getDisplayMetrics().density);
            actions.setAlpha(0.55f);
            actions.animate().translationY(0f).alpha(1f).setDuration(200L).start();
        }
    }

    void dismiss() {
        actions.animate().cancel();
        dialog.dismiss();
    }
}
