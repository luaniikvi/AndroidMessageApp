package com.example.androidmessageapp.navigation;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;

import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.Shader;
import android.graphics.RuntimeShader;
import android.view.animation.PathInterpolator;
import android.os.Build;
import android.util.AttributeSet;
import android.view.View;
import androidx.annotation.RequiresApi;
import com.example.androidmessageapp.R;

/** Samples the active tab behind the pill without blurring the navigation controls. */
public final class GlassNavigationBackground extends View {
    private View source;
    private final int[] sourcePosition = new int[2];
    private final int[] pillPosition = new int[2];
    private final android.view.ViewTreeObserver.OnScrollChangedListener scroll = this::invalidate;
    private RenderNode layer;

    private static final float WIDTH = 362f;
    private static final float LEFT = 1f;
    private static final float RIGHT = WIDTH - LEFT;
    private static final float TOP = 20f;
    private static final float BOTTOM = 70f;
    private static final float MID = (TOP + BOTTOM) / 2f;
    private static final float CAP_WIDTH = 29f;
    private static final float NOTCH_WIDTH = 43f;
    private static final float NOTCH_DEPTH = 15f;
    private static final int BLUR_RADIUS_DP = 14;
    // The source is blurred by 14dp. A third-resolution pass shades one ninth as many pixels.
    private static final float SAMPLE_SCALE = 1f / 3f;
    private static final PathInterpolator EASING = new PathInterpolator(.25f, .05f, .2f, 1f);
    private boolean backdropDirty = true;
    private float outlineCenter = Float.NaN;
    private final Path outline = new Path();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Shader tint;
    private final boolean dark;
    private final int backdropColor;
    private final Shader rim = new LinearGradient(0, 21, 0, 79,
            new int[]{0xE6ffffff, 0x1AFFFFFF, 0x3DFFFFFF, 0x8FDFF1FF},
            new float[]{0f, .32f, .72f, 1f}, Shader.TileMode.CLAMP);
    private View selected;
    private View movingIcon;
    private ValueAnimator movement;
    private float animatedCenter = Float.NaN;
    private Lens lens;

    public GlassNavigationBackground(Context context, AttributeSet attrs) {
        super(context, attrs);
        dark = (getResources().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        backdropColor = context.getColor(R.color.messy_background);
        tint = new LinearGradient(0, 21, 0, 79,
                dark ? new int[]{0x4A36495E, 0x2E22313F, 0x5C3A4D63}
                     : new int[]{0x66ffffff, 0x33f4f8fc, 0x4DDCEBFA},
                new float[]{0f, .53f, 1f}, Shader.TileMode.CLAMP);
    }

    void select(View tab, View icon) {
        if (selected == tab) return;
        float start = center();
        stopMovement();
        selected = tab;
        if (!isShown() || tab.getWidth() == 0 || !ValueAnimator.areAnimatorsEnabled()) {
            invalidate();
            return;
        }
        movingIcon = icon;
        float end = center();
        animatedCenter = start;
        icon.setTranslationX((start - end) * getWidth() / WIDTH);
        movement = ValueAnimator.ofFloat(start, end);
        movement.setDuration(300);
        movement.setInterpolator(EASING);
        movement.addUpdateListener(value -> {
            animatedCenter = (float) value.getAnimatedValue();
            icon.setTranslationX((animatedCenter - end) * getWidth() / WIDTH);
            invalidate();
        });
        movement.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator animation) {
                if (movement != animation) return;
                movingIcon.setTranslationX(0);
                movingIcon = null;
                movement = null;
                animatedCenter = Float.NaN;
                invalidate();
            }
        });
        movement.start();
    }

    private float center() {
        if (movement != null && !Float.isNaN(animatedCenter)) return animatedCenter;
        return selected == null || getWidth() == 0 ? 52
                : (selected.getLeft() + selected.getWidth() / 2f) * WIDTH / getWidth();
    }

    private void stopMovement() {
        ValueAnimator previous = movement;
        movement = null;
        if (previous != null) previous.cancel();
        if (movingIcon != null) movingIcon.setTranslationX(0);
        movingIcon = null;
        animatedCenter = Float.NaN;
    }

    void sample(View source) {
        this.source = source;
        backdropDirty = true;
        invalidate();
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        getViewTreeObserver().addOnScrollChangedListener(scroll);
    }

    @Override protected void onDetachedFromWindow() {
        getViewTreeObserver().removeOnScrollChangedListener(scroll);
        stopMovement();
        layer = null;
        lens = null;
        super.onDetachedFromWindow();
    }

    @Override protected void onDraw(Canvas canvas) {
        if (getWidth() == 0 || getHeight() == 0) return;
        float sx = getWidth() / WIDTH;
        float sy = getHeight() / 80f;
        float center = center();
        if (center != outlineCenter) {
            buildOutline(center);
            outlineCenter = center;
        }
        canvas.save();
        canvas.scale(sx, sy);
        paint.setShader(null);
        paint.setStyle(Paint.Style.FILL);
        canvas.save();
        canvas.clipPath(outline);
        if (Build.VERSION.SDK_INT >= 31 && canvas.isHardwareAccelerated() && source != null && source.isShown()) {
            canvas.scale(1 / sx, 1 / sy);
            drawBackdrop(canvas, sx, sy, center);
            canvas.scale(sx, sy);
        } else {
            paint.setColor(backdropColor);
            canvas.drawPath(outline, paint);
        }
        paint.setAlpha(255);
        paint.setShader(tint);
        canvas.drawPath(outline, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setShader(rim);
        paint.setAlpha(73);
        paint.setStrokeWidth(2.4f);
        canvas.drawPath(outline, paint);
        paint.setAlpha(255);
        canvas.restore();
        if (!dark) {
            paint.setShader(null);
            paint.setColor(0xe6000000);
        }
        paint.setStrokeWidth(dark ? 0.9f : 1.25f);
        canvas.drawPath(outline, paint);
        canvas.restore();
    }

    private void buildOutline(float center) {
        outline.rewind();
        outline.moveTo(LEFT, MID);
        for (int i = 1; i <= 24; i++) {
            float x = LEFT + CAP_WIDTH * (1 - (float) Math.cos(i * Math.PI / 48));
            outline.lineTo(x, topAt(x, center));
        }
        for (float x = LEFT + CAP_WIDTH + 2; x < RIGHT - CAP_WIDTH; x += 2) {
            outline.lineTo(x, topAt(x, center));
        }
        for (int i = 24; i >= 1; i--) {
            float x = RIGHT - CAP_WIDTH * (1 - (float) Math.cos(i * Math.PI / 48));
            outline.lineTo(x, topAt(x, center));
        }
        outline.lineTo(RIGHT, MID);
        outline.cubicTo(RIGHT, MID + 13, RIGHT - 13, BOTTOM, RIGHT - CAP_WIDTH, BOTTOM);
        outline.lineTo(LEFT + CAP_WIDTH, BOTTOM);
        outline.cubicTo(LEFT + 13, BOTTOM, LEFT, MID + 13, LEFT, MID);
        outline.close();
    }

    private static float topAt(float x, float center) {
        float cap = Math.max(0, 1 - Math.min(x - LEFT, RIGHT - x) / CAP_WIDTH);
        float arc = (float) Math.sqrt(Math.max(0, 1 - cap * cap));
        float valley = Math.max(0, 1 - Math.abs(x - center) / NOTCH_WIDTH);
        float notch = NOTCH_DEPTH * valley * valley * (3 - 2 * valley);
        return MID - arc * (MID - TOP - notch);
    }

    @RequiresApi(31) private void drawBackdrop(Canvas canvas, float sx, float sy, float center) {
        float density = getResources().getDisplayMetrics().density;
        float blurRadius = BLUR_RADIUS_DP * density * SAMPLE_SCALE;
        int bleed = Math.round(2 * blurRadius);
        if (layer == null) {
            layer = new RenderNode("Navigation backdrop");
            RenderEffect blur = RenderEffect.createBlurEffect(blurRadius,
                    blurRadius, Shader.TileMode.CLAMP);
            if (Build.VERSION.SDK_INT >= 33) lens = new Lens(layer, blur);
            else layer.setRenderEffect(blur);
        }
        int width = Math.round(getWidth() * SAMPLE_SCALE);
        int height = Math.round(getHeight() * SAMPLE_SCALE);
        if (layer.setPosition(-bleed, -bleed, width + bleed, height + bleed)) backdropDirty = true;
        // Reuse the destination's recording while only the notch moves. Refresh on the
        // final frame so any rows or avatars delivered mid-transition are included.
        if (movement == null || backdropDirty || !layer.hasDisplayList()) {
            getLocationInWindow(pillPosition);
            source.getLocationInWindow(sourcePosition);
            Canvas recording = layer.beginRecording();
            try {
                recording.drawColor(backdropColor);
                recording.translate(bleed, bleed);
                recording.scale(SAMPLE_SCALE, SAMPLE_SCALE);
                recording.translate(sourcePosition[0] - pillPosition[0], sourcePosition[1] - pillPosition[1]);
                source.draw(recording);
            } finally {
                layer.endRecording();
            }
            backdropDirty = false;
        }
        if (Build.VERSION.SDK_INT >= 33 && lens != null) {
            lens.configure(sx * SAMPLE_SCALE, sy * SAMPLE_SCALE, center, bleed);
        }
        canvas.save();
        canvas.scale(1 / SAMPLE_SCALE, 1 / SAMPLE_SCALE);
        canvas.drawRenderNode(layer);
        canvas.restore();
    }

    @RequiresApi(33)
    private static final class Lens {
        private final RenderNode layer;
        private final RenderEffect blur;
        private float lastX, lastY, lastCenter = Float.NaN;
        private int lastBleed;
        private final RuntimeShader shader = new RuntimeShader(String.join("\n",
                "uniform shader backdrop;",
                "uniform float2 scale;",
                "uniform float2 origin;",
                "uniform float notch;",
                "",
                "float edge(float2 p) {",
                "    float side = min(p.x - " + LEFT + ", " + RIGHT + " - p.x);",
                "    float cap = max(0.0, 1.0 - side / " + CAP_WIDTH + ");",
                "    float arc = sqrt(max(0.0, 1.0 - cap * cap));",
                "    float t = max(0.0, 1.0 - abs(p.x - notch) / " + NOTCH_WIDTH + ");",
                "    float dip = " + NOTCH_DEPTH + " * t * t * (3.0 - 2.0 * t);",
                "    float radius = " + (MID - TOP) + ";",
                "    float top = " + MID + " - arc * (radius - dip);",
                "    float2 q = float2(cap, (p.y - " + MID + ") / radius);",
                "    float capsule = (1.0 - length(q)) * radius;",
                "    return min(capsule, p.y - top);",
                "}",
                "",
                "half4 main(float2 point) {",
                "    float2 p = (point - origin) / scale;",
                "    float d = edge(p);",
                "    float2 n = float2(edge(p + float2(1, 0)) - edge(p - float2(1, 0)),",
                "                      edge(p + float2(0, 1)) - edge(p - float2(0, 1)));",
                "    n /= max(length(n), 0.001);",
                "    float bevel = 1.0 - smoothstep(0.0, 20.0, d);",
                "    half4 glass = backdrop.eval(point + n * scale * (bevel * bevel * 5.0));",
                "    float highlight = max(0.0, dot(n, float2(0.55, 0.83)));",
                "    glass.rgb = mix(glass.rgb, glass.a * half3(0.86, 0.95, 1.0),",
                "                    half(bevel * bevel * (0.05 + 0.17 * highlight)));",
                "    return glass;",
                "}"));

        Lens(RenderNode layer, RenderEffect blur) {
            this.layer = layer;
            this.blur = blur;
        }

        void configure(float sx, float sy, float center, int bleed) {
            if (sx == lastX && sy == lastY && center == lastCenter && bleed == lastBleed) return;
            lastX = sx;
            lastY = sy;
            lastCenter = center;
            lastBleed = bleed;
            shader.setFloatUniform("scale", sx, sy);
            shader.setFloatUniform("origin", bleed, bleed);
            shader.setFloatUniform("notch", center);
            layer.setRenderEffect(RenderEffect.createChainEffect(
                    RenderEffect.createRuntimeShaderEffect(shader, "backdrop"), blur));
        }
    }
}
