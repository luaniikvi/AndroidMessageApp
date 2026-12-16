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
import android.view.animation.DecelerateInterpolator;
import android.os.Build;
import android.util.AttributeSet;
import android.view.View;
import androidx.annotation.RequiresApi;

/** Samples the active tab behind the pill without blurring the navigation controls. */
public final class GlassNavigationBackground extends View {
    private View source;
    private final int[] sourcePosition = new int[2];
    private final int[] pillPosition = new int[2];
    private final Runnable redraw = this::invalidate;
    private final android.view.ViewTreeObserver.OnScrollChangedListener scroll = redraw::run;
    private RenderNode layer;

    private static final float WIDTH = 362f;
    private final Path outline = new Path();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Shader tint;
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
        boolean dark = (getResources().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES;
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
        movement = ValueAnimator.ofFloat(start, end);
        movement.setDuration(280);
        movement.setInterpolator(new DecelerateInterpolator(1.7f));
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
        if (movement != null && movement.isRunning() && !Float.isNaN(animatedCenter)) return animatedCenter;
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
        buildOutline(center);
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
        paint.setStrokeWidth(0.9f);
        canvas.drawPath(outline, paint);
        canvas.restore();
    }

    private void buildOutline(float center) {
        outline.reset();
        outline.moveTo(1, topAt(1, center));
        for (int x = 2; x < WIDTH; x += 2) outline.lineTo(x, topAt(x, center));
        outline.lineTo(WIDTH - 1, 50);
        outline.cubicTo(WIDTH - 1, 66, WIDTH - 13, 79, WIDTH - 30, 79);
        outline.lineTo(30, 79);
        outline.cubicTo(13, 79, 1, 66, 1, 50);
        outline.close();
    }

    private static float topAt(float x, float center) {
        float end = Math.max(0, 30 - Math.min(x, WIDTH - x));
        float top = 50 - (float) Math.sqrt(29 * 29 - Math.min(29 * 29, end * end));
        float distance = Math.abs(x - center);
        float valley = Math.max(0, 1 - distance / 43);
        float bulge = valley * valley * (3 - 2 * valley);
        float notch = 32 + 15 * bulge;
        return Math.max(top, notch);
    }

    @RequiresApi(31) private void drawBackdrop(Canvas canvas, float sx, float sy, float center) {
        float density = getResources().getDisplayMetrics().density;
        int bleed = Math.round(14 * density);
        if (layer == null) {
            layer = new RenderNode("Navigation backdrop");
            RenderEffect blur = RenderEffect.createBlurEffect(14 * density, 14 * density, Shader.TileMode.CLAMP);
            if (Build.VERSION.SDK_INT >= 33) lens = new Lens(layer, blur);
            else layer.setRenderEffect(blur);
        }
        getLocationInWindow(pillPosition);
        source.getLocationInWindow(sourcePosition);
        layer.setPosition(-bleed, -bleed, getWidth() + bleed, getHeight() + bleed);
        Canvas recording = layer.beginRecording();
        try {
            recording.translate(sourcePosition[0] - pillPosition[0] + bleed,
                    sourcePosition[1] - pillPosition[1] + bleed);
            source.draw(recording);
        } finally {
            layer.endRecording();
        }
        if (Build.VERSION.SDK_INT >= 33 && lens != null) lens.configure(sx, sy, center, bleed);
        canvas.drawRenderNode(layer);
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
                "    float end = max(0.0, 30.0 - min(p.x, 362.0 - p.x));",
                "    float top = 50.0 - sqrt(max(0.0, 841.0 - end * end));",
                "    float t = max(0.0, 1.0 - abs(p.x - notch) / 43.0);",
                "    top = max(top, 32.0 + 15.0 * t * t * (3.0 - 2.0 * t));",
                "    float2 q = abs(p - float2(181.0, 50.0)) - float2(151.0, 0.0);",
                "    float capsule = 29.0 - length(max(q, 0.0));",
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
