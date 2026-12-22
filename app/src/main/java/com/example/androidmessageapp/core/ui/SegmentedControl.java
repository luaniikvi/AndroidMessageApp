package com.example.androidmessageapp.core.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.animation.PathInterpolator;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import androidx.appcompat.widget.AppCompatRadioButton;
import com.example.androidmessageapp.R;

/** Equal-width Tally segments with native single-choice accessibility and keyboard handling. */
public final class SegmentedControl extends RadioGroup {
    private static final int SLIDE_DURATION = 320;
    private static final int PRESS_DURATION = 150;
    private static final float PRESS_SCALE = 0.96f;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF indicator = new RectF();
    private final ValueAnimator slide = ValueAnimator.ofFloat(0f, 1f);
    private final int ink, muted;
    private float startX, targetX, pillWidth;
    private final float density;

    public SegmentedControl(Context context, AttributeSet attrs) {
        super(context, attrs);
        density = getResources().getDisplayMetrics().density;
        fill.setColor(context.getColor(R.color.segment_selected));
        fill.setShadowLayer(2.5f * density, 0, density, 0x26000000);
        ink = context.getColor(R.color.segment_ink);
        muted = context.getColor(R.color.segment_muted);
        slide.setDuration(SLIDE_DURATION);
        slide.setInterpolator(new PathInterpolator(0.32f, 0f, 0.18f, 1f));
        slide.addUpdateListener(a -> move((float) a.getAnimatedValue()));
        setOrientation(HORIZONTAL);
        int inset = dp(4);
        setPadding(inset, inset, inset, inset);
        setBackground(pill(context.getColor(R.color.segment_track)));
    }

    private int dp(int value) { return Math.round(value * density); }
    private GradientDrawable pill(int color) {
        GradientDrawable shape = new GradientDrawable();
        shape.setCornerRadius(dp(100));
        shape.setColor(color);
        return shape;
    }

    public void addOption(int id, int label) {
        RadioButton option = new AppCompatRadioButton(getContext()) {
            @Override public void setPressed(boolean pressed) {
                if (isPressed() == pressed) return;
                super.setPressed(pressed);
                float scale = pressed ? PRESS_SCALE : 1f;
                animate().scaleX(scale).scaleY(scale).setDuration(PRESS_DURATION).start();
            }
        };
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
        option.setTextColor(muted);
        option.setBackground(null);
        option.setOnCheckedChangeListener((button, checked) -> {
            if (checked && button.isLaidOut()) select(button);
        });
        addView(option, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        View checked = findViewById(getCheckedRadioButtonId());
        if (checked == null) return;
        // The auto-sized labels can differ by a pixel in baseline. The pill follows the
        // track, so measuring a label again must never interrupt a horizontal slide.
        float width = (getWidth() - getPaddingLeft() - getPaddingRight()) / (float) getChildCount();
        float destination = checked.getLeft() + (checked.getWidth() - width) / 2f;
        if (indicator.isEmpty() || destination != targetX || pillWidth != width) {
            slide.cancel();
            pillWidth = width;
            targetX = destination;
            indicator.set(targetX, getPaddingTop(), targetX + width, getHeight() - getPaddingBottom());
            move(1f);
        } else {
            indicator.top = getPaddingTop();
            indicator.bottom = getHeight() - getPaddingBottom();
        }
    }

    private void select(View target) {
        slide.cancel();
        if (indicator.isEmpty()) {
            requestLayout();
            return;
        }
        startX = indicator.left;
        targetX = target.getLeft() + (target.getWidth() - pillWidth) / 2f;
        if (startX == targetX || !isShown() || !ValueAnimator.areAnimatorsEnabled()) move(1f);
        else slide.start();
    }

    private void move(float t) {
        indicator.left = startX + (targetX - startX) * t;
        indicator.right = indicator.left + pillWidth;
        for (int i = 0; i < getChildCount(); i++) {
            RadioButton option = (RadioButton) getChildAt(i);
            float center = (option.getLeft() + option.getRight()) / 2f;
            int color = center >= indicator.left && center < indicator.right ? ink : muted;
            if (option.getCurrentTextColor() != color) option.setTextColor(color);
        }
        invalidate();
    }

    @Override protected void dispatchDraw(Canvas canvas) {
        if (getCheckedRadioButtonId() != View.NO_ID && !indicator.isEmpty()) {
            float radius = indicator.height() / 2f;
            canvas.drawRoundRect(indicator, radius, radius, fill);
        }
        super.dispatchDraw(canvas);
    }

    @Override public void clearCheck() {
        super.clearCheck();
        slide.cancel();
        indicator.setEmpty();
        for (int i = 0; i < getChildCount(); i++) ((RadioButton) getChildAt(i)).setTextColor(muted);
        invalidate();
    }

    @Override protected void onDetachedFromWindow() {
        if (slide.isStarted()) slide.end();
        super.onDetachedFromWindow();
    }
}
