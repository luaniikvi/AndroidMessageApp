package com.example.androidmessageapp.feature.chat.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;
import androidx.appcompat.widget.AppCompatSeekBar;

/** Native seek gestures and accessibility, with rounded amplitude bars in place of the track. */
public final class VoiceWaveform extends AppCompatSeekBar {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private String bars = "";

    public VoiceWaveform(Context context, AttributeSet attrs) {
        super(context, attrs);
        setThumb(null);
        setProgressDrawable(null);
        setPadding(0, 0, 0, 0);
        paint.setStrokeCap(Paint.Cap.ROUND);
    }

    public void setBars(String value) {
        bars = value;
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        int count = bars.isEmpty() ? 24 : bars.length();
        float step = (float) getWidth() / count;
        float density = getResources().getDisplayMetrics().density;
        float middle = getHeight() / 2f;
        paint.setStrokeWidth(Math.min(step * .62f, 3f * density));
        float progress = (float) getProgress() / Math.max(1, getMax());
        for (int i = 0; i < count; i++) {
            int level = bars.isEmpty() ? 3 : Character.digit(bars.charAt(i), 16);
            float half = density * (1 + level * .8f);
            float x = step * (i + .5f);
            paint.setColor(progress > 0 && i >= count * progress ? 0x88ffffff : 0xffffffff);
            canvas.drawLine(x, middle - half, x, middle + half, paint);
        }
    }
}
