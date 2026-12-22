package com.example.androidmessageapp.core.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import com.example.androidmessageapp.R;

/** Equal-width Tally segments with native single-choice accessibility and keyboard handling. */
public final class SegmentedControl extends RadioGroup {
    private final int track, selected;
    private final float density;

    public SegmentedControl(Context context, AttributeSet attrs) {
        super(context, attrs);
        density = getResources().getDisplayMetrics().density;
        track = context.getColor(R.color.segment_track);
        selected = context.getColor(R.color.segment_selected);
        setOrientation(HORIZONTAL);
        int inset = dp(4);
        setPadding(inset, inset, inset, inset);
        setBackground(pill(track));
    }

    private int dp(int value) { return Math.round(value * density); }
    private GradientDrawable pill(int color) {
        GradientDrawable shape = new GradientDrawable();
        shape.setCornerRadius(dp(100));
        shape.setColor(color);
        return shape;
    }

    public void addOption(int id, int label) {
        RadioButton option = new RadioButton(getContext());
        option.setId(id);
        option.setSaveEnabled(false);
        option.setButtonDrawable(null);
        option.setMinWidth(0);
        option.setMinimumWidth(0);
        option.setMinHeight(dp(44));
        option.setMinimumHeight(dp(44));
        option.setGravity(Gravity.CENTER);
        option.setPadding(dp(4), 0, dp(4), 0);
        option.setSingleLine();
        option.setHorizontallyScrolling(false);
        option.setAutoSizeTextTypeUniformWithConfiguration(10, 14, 1, TypedValue.COMPLEX_UNIT_SP);
        option.setTypeface(Typeface.create(getResources().getFont(R.font.dm_sans), 600, false));
        option.setText(label);
        int ink = getContext().getColor(R.color.segment_ink);
        option.setTextColor(new ColorStateList(new int[][]{{android.R.attr.state_checked}, {}},
                new int[]{ink, getContext().getColor(R.color.segment_muted)}));
        GradientDrawable surface = pill(track);
        option.setBackground(new RippleDrawable(ColorStateList.valueOf((ink & 0xffffff) | 0x20000000), surface, null));
        ValueAnimator fade = new ValueAnimator();
        fade.setDuration(150);
        fade.addUpdateListener(a -> surface.setColor((int) a.getAnimatedValue()));
        option.setOnCheckedChangeListener((button, checked) -> {
            fade.cancel();
            int target = checked ? selected : track;
            if (!button.isShown() || !button.isLaidOut() || !ValueAnimator.areAnimatorsEnabled()) {
                surface.setColor(target);
                return;
            }
            fade.setIntValues(surface.getColor().getDefaultColor(), target);
            fade.setEvaluator(new android.animation.ArgbEvaluator());
            fade.start();
        });
        addView(option, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
    }
}
