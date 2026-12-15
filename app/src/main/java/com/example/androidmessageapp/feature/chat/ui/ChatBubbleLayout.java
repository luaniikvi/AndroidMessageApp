package com.example.androidmessageapp.feature.chat.ui;

import android.content.Context;
import android.util.AttributeSet;
import android.widget.LinearLayout;

/** Fit short messages to their content and cap long ones relative to the actual chat pane. */
public final class ChatBubbleLayout extends LinearLayout {
    public ChatBubbleLayout(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        if (MeasureSpec.getMode(widthSpec) == MeasureSpec.AT_MOST) {
            int maxWidth = Math.round(MeasureSpec.getSize(widthSpec) * 0.78f);
            widthSpec = MeasureSpec.makeMeasureSpec(maxWidth, MeasureSpec.AT_MOST);
        }
        super.onMeasure(widthSpec, heightSpec);
    }
}
