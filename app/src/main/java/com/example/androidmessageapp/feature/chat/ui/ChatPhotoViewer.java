package com.example.androidmessageapp.feature.chat.ui;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.graphics.drawable.Drawable;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;
import com.bumptech.glide.Glide;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.bumptech.glide.request.target.CustomTarget;
import com.bumptech.glide.request.transition.Transition;
import com.example.androidmessageapp.R;
import com.example.androidmessageapp.feature.chat.data.ChatMedia;
import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

/** Keeps the thumbnail visible while decoding a screen-sized copy from the cached original. */
final class ChatPhotoViewer extends Dialog {
    private final ZoomPhoto photo;
    private final CustomTarget<Bitmap> target;

    ChatPhotoViewer(ImageView thumbnail, ChatMedia.Item item) {
        super(thumbnail.getContext(), android.R.style.Theme_Material_NoActionBar_Fullscreen);
        Context context = getContext();
        Window window = getWindow();
        window.requestFeature(Window.FEATURE_NO_TITLE);
        FrameLayout frame = new FrameLayout(context);
        frame.setBackgroundColor(Color.BLACK);
        photo = new ZoomPhoto(context);
        photo.setContentDescription(thumbnail.getContentDescription());
        photo.setOnClickListener(v -> dismiss());
        frame.addView(photo, MATCH_PARENT, MATCH_PARENT);
        ProgressBar loading = new ProgressBar(context);
        frame.addView(loading, new FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.CENTER));
        TextView error = new TextView(context);
        error.setTextColor(Color.WHITE);
        error.setVisibility(View.GONE);
        error.setText(R.string.chat_attachment_unavailable);
        frame.addView(error, new FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.CENTER));
        ImageButton close = new ImageButton(context);
        close.setImageResource(R.drawable.social_ic_close);
        close.setColorFilter(Color.WHITE);
        close.setBackgroundColor(0x66000000);
        close.setContentDescription(context.getString(R.string.chat_back));
        close.setOnClickListener(v -> dismiss());
        int size = Math.round(52 * context.getResources().getDisplayMetrics().density);
        frame.addView(close, new FrameLayout.LayoutParams(size, size, Gravity.TOP | Gravity.START));
        frame.setOnApplyWindowInsetsListener((view, insets) -> {
            android.graphics.Insets safe = insets.getInsets(android.view.WindowInsets.Type.systemBars()
                    | android.view.WindowInsets.Type.displayCutout());
            close.setTranslationY(safe.top);
            close.setTranslationX(safe.left);
            return insets;
        });
        setContentView(frame);
        android.util.DisplayMetrics metrics = context.getResources().getDisplayMetrics();
        int edge = Math.min(3072, Math.max(metrics.widthPixels, metrics.heightPixels) * 2);
        target = new CustomTarget<Bitmap>(edge, edge) {
            @Override public void onResourceReady(Bitmap resource, Transition<? super Bitmap> transition) {
                loading.setVisibility(View.GONE);
                photo.setImageBitmap(resource);
            }
            @Override public void onLoadFailed(Drawable ignored) {
                loading.setVisibility(View.GONE);
                if (photo.getDrawable() == null) error.setVisibility(View.VISIBLE);
            }
            @Override public void onLoadCleared(Drawable ignored) { photo.setImageDrawable(null); }
        };
        // Each target owns its own Glide reference, even if RecyclerView recycles the original row.
        com.bumptech.glide.RequestManager glide = Glide.with(context.getApplicationContext());
        int small = thumbnail.getLayoutParams().width;
        glide.asBitmap().load(item).diskCacheStrategy(DiskCacheStrategy.DATA)
                .downsample(com.bumptech.glide.load.resource.bitmap.DownsampleStrategy.AT_MOST)
                .thumbnail(glide.asBitmap().load(item).override(small, small).centerCrop()
                        .diskCacheStrategy(DiskCacheStrategy.ALL))
                .dontAnimate().into(target);
    }

    @Override protected void onStop() {
        Glide.with(getContext().getApplicationContext()).clear(target);
        super.onStop();
    }

    private static final class ZoomPhoto extends androidx.appcompat.widget.AppCompatImageView {
        private final Matrix transform = new Matrix();
        private final ScaleGestureDetector pinch;
        private final GestureDetector gestures;
        private float zoom = 1, x, y;

        ZoomPhoto(Context context) {
            super(context);
            setScaleType(ScaleType.MATRIX);
            pinch = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                @Override public boolean onScale(ScaleGestureDetector detector) {
                    scale(zoom * detector.getScaleFactor(), detector.getFocusX(), detector.getFocusY());
                    return true;
                }
            });
            gestures = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
                @Override public boolean onDown(MotionEvent e) { return true; }
                @Override public boolean onSingleTapConfirmed(MotionEvent e) { return performClick(); }
                @Override public boolean onDoubleTap(MotionEvent e) {
                    scale(zoom > 1 ? 1 : 2.5f, e.getX(), e.getY());
                    return true;
                }
                @Override public boolean onScroll(MotionEvent start, MotionEvent e, float dx, float dy) {
                    if (!pinch.isInProgress() && zoom > 1) { x -= dx; y -= dy; update(); }
                    return true;
                }
            });
        }

        @Override public boolean onTouchEvent(MotionEvent event) {
            pinch.onTouchEvent(event);
            gestures.onTouchEvent(event);
            return true;
        }

        @Override public void setImageDrawable(Drawable drawable) {
            super.setImageDrawable(drawable);
            update();
        }
        @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
            super.onSizeChanged(w, h, oldW, oldH);
            update();
        }
        private void scale(float next, float fx, float fy) {
            next = Math.max(1, Math.min(5, next));
            float ratio = next / zoom;
            x = x * ratio + (fx - getWidth() / 2f) * (1 - ratio);
            y = y * ratio + (fy - getHeight() / 2f) * (1 - ratio);
            zoom = next;
            update();
        }
        private void update() {
            Drawable d = getDrawable();
            if (transform == null || d == null || getWidth() == 0 || getHeight() == 0) return;
            float w = d.getIntrinsicWidth(), h = d.getIntrinsicHeight();
            if (w <= 0 || h <= 0) return;
            float scale = zoom * Math.min(getWidth() / w, getHeight() / h);
            float dx = (getWidth() - w * scale) / 2, dy = (getHeight() - h * scale) / 2;
            x = dx >= 0 ? 0 : Math.max(dx, Math.min(-dx, x));
            y = dy >= 0 ? 0 : Math.max(dy, Math.min(-dy, y));
            transform.setScale(scale, scale);
            transform.postTranslate(dx + x, dy + y);
            setImageMatrix(transform);
        }
    }
}
