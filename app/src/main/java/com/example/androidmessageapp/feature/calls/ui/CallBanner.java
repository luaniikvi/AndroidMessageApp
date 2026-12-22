package com.example.androidmessageapp.feature.calls.ui;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import androidx.core.graphics.ColorUtils;
import android.widget.FrameLayout;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.lifecycle.DefaultLifecycleObserver;
import androidx.lifecycle.LifecycleOwner;
import androidx.lifecycle.Observer;
import com.example.androidmessageapp.R;
import com.example.androidmessageapp.core.contracts.ApiError;
import com.example.androidmessageapp.core.contracts.Callback;
import com.example.androidmessageapp.core.contracts.Route;
import com.example.androidmessageapp.core.contracts.Subscription;
import com.example.androidmessageapp.data.social.model.Conversation;
import com.example.androidmessageapp.databinding.CallBannerBinding;
import com.example.androidmessageapp.feature.calls.CallsHost;
import com.example.androidmessageapp.feature.calls.CallsRuntime;
import com.example.androidmessageapp.feature.calls.model.Call;
import java.time.Instant;

/** Shares the existing controller with the call screen. Never starts media or a new call. */
public final class CallBanner implements DefaultLifecycleObserver {
    private final AppCompatActivity activity;
    private final FrameLayout content;
    private final WindowInsetsControllerCompat bars;
    private final Observer<Call> observer = this::render;
    private final Runnable tick = this::updateTime;
    private CallsHost host;
    private CallBannerBinding banner;
    private View page;
    private int initialMargin;
    private boolean lightStatus;
    private Subscription lookup = Subscription.NONE;
    private Call call;
    private ValueAnimator slide, pulse;
    private boolean exiting, resumed;
    private float progress;
    private String displayedState;

    public static void attach(AppCompatActivity activity) {
        new CallBanner(activity);
    }

    private CallBanner(AppCompatActivity activity) {
        this.activity = activity;
        content = activity.findViewById(android.R.id.content);
        bars = WindowCompat.getInsetsController(activity.getWindow(), content);
        activity.getLifecycle().addObserver(this);
        CallsRuntime.sessions().observe(activity, next -> {
            if (host != null) host.calls().call.removeObserver(observer);
            hide();
            host = next;
            if (host != null) host.calls().call.observe(activity, observer);
        });
    }

    private boolean available(Call value) {
        return host != null && !host.isClosed() && host == CallsRuntime.current()
                && value != null && value.canControl && !value.ended()
                && (value.connectedAt != null || !value.expired(Instant.now()))
                && (!"RINGING".equals(value.state) || host.actorId().equals(value.callerId));
    }

    private void render(Call value) {
        if (!available(value) || content.getChildCount() == 0) { dismiss(); return; }
        if (banner == null || exiting || !value.id.equals(call.id)) {
            hide();
            call = value;
            page = content.getChildAt(0);
            initialMargin = ((FrameLayout.LayoutParams) page.getLayoutParams()).topMargin;
            lightStatus = bars.isAppearanceLightStatusBars();
            bars.setAppearanceLightStatusBars(ColorUtils.calculateLuminance(activity.getColor(R.color.messy_mint)) > 0.5);
            banner = CallBannerBinding.inflate(activity.getLayoutInflater(), content, false);
            View strip = banner.getRoot();
            banner.callBannerIcon.setImageResource("VIDEO".equals(value.mode)
                    ? R.drawable.social_ic_video : R.drawable.social_ic_call);
            banner.callBannerName.setText(R.string.social_call_ongoing);
            ViewCompat.setOnApplyWindowInsetsListener(strip, (v, insets) -> {
                Insets safe = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                        | WindowInsetsCompat.Type.displayCutout());
                v.setPadding(safe.left, safe.top, safe.right, 0);
                return insets;
            });
            // Each page already handles system bars. Reserve only the extra row below them.
            strip.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
                if (banner == null || banner.getRoot() != v) return;
                if (ob == ot && slide == null && !exiting) transition(true);
                else position(progress);
            });
            strip.setOnClickListener(v -> {
                Call current = host.calls().call.getValue();
                if (available(current) && value.id.equals(current.id) && v.isEnabled()) {
                    v.setEnabled(false);
                    v.postDelayed(() -> v.setEnabled(true), 700);
                    host.navigator().open(Route.of(Route.Name.Call, current.id));
                }
            });
            content.addView(strip);
            strip.requestApplyInsets();
            startPulse();
            lookup = host.conversations().get(value.conversationId, new Callback<Conversation>() {
                @Override public void onSuccess(Conversation conversation) {
                    if (banner == null || banner.getRoot() != strip) return;
                    banner.callBannerName.setText(conversation.title);
                    strip.setContentDescription(activity.getString(R.string.call_in_progress_action)
                            + ", " + conversation.title);
                }
                @Override public void onError(ApiError error) { /* Keep the generic title offline. */ }
            });
        }
        call = value;
        if (displayedState != null && !displayedState.equals(value.state) && ValueAnimator.areAnimatorsEnabled()) {
            View timer = banner.callBannerTime;
            timer.animate().cancel();
            timer.setAlpha(0.4f);
            timer.setScaleX(0.9f);
            timer.setScaleY(0.9f);
            timer.animate().alpha(1).scaleX(1).scaleY(1).setDuration(200).start();
        }
        displayedState = value.state;
        updateTime();
    }

    private void margin(int top) {
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) page.getLayoutParams();
        if (params.topMargin == top) return;
        params.topMargin = top;
        page.setLayoutParams(params);
    }

    private void updateTime() {
        content.removeCallbacks(tick);
        if (!available(call)) { dismiss(); return; }
        if (call.connectedAt == null) {
            banner.callBannerTime.setText("RINGING".equals(call.state) ? R.string.call_banner_calling : R.string.social_connecting);
        } else {
            long seconds = call.durationSeconds(Instant.now());
            banner.callBannerTime.setText(activity.getString(R.string.social_duration, seconds / 60, seconds % 60));
        }
        content.postDelayed(tick, 1000);
    }

    private void position(float fraction) {
        progress = fraction;
        View strip = banner.getRoot();
        int row = strip.getHeight() - strip.getPaddingTop();
        int visible = Math.round(row * fraction);
        strip.setTranslationY(visible - row);
        strip.setAlpha(fraction);
        margin(initialMargin + visible);
    }

    private void transition(boolean show) {
        if (slide != null) slide.cancel();
        if (!ValueAnimator.areAnimatorsEnabled() || (!show && (!resumed || progress == 0))) {
            if (show) position(1); else hide();
            return;
        }
        slide = ValueAnimator.ofFloat(progress, show ? 1 : 0);
        slide.setDuration(show ? 260 : 180);
        slide.setInterpolator(new DecelerateInterpolator());
        slide.addUpdateListener(a -> position((float) a.getAnimatedValue()));
        slide.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator animation) {
                if (slide != animation) return;
                slide = null;
                if (!show) hide();
            }
        });
        slide.start();
    }

    private void startPulse() {
        if (!resumed || banner == null || exiting || pulse != null || !ValueAnimator.areAnimatorsEnabled()) return;
        View halo = banner.callBannerPulse;
        pulse = ValueAnimator.ofFloat(0, 1);
        pulse.setDuration(1800);
        pulse.setRepeatCount(ValueAnimator.INFINITE);
        pulse.addUpdateListener(a -> {
            float phase = (float) a.getAnimatedValue();
            halo.setScaleX(1 + 0.4f * phase);
            halo.setScaleY(halo.getScaleX());
            halo.setAlpha(0.32f * (1 - phase));
        });
        pulse.start();
    }

    private void stopPulse() {
        if (pulse == null) return;
        pulse.cancel();
        pulse = null;
        banner.callBannerPulse.setAlpha(0);
    }

    private void dismiss() {
        if (banner == null || exiting) return;
        exiting = true;
        banner.getRoot().setEnabled(false);
        content.removeCallbacks(tick);
        stopPulse();
        transition(false);
    }

    private void hide() {
        if (banner == null) return;
        content.removeCallbacks(tick);
        if (slide != null) {
            slide.removeAllListeners();
            slide.cancel();
            slide = null;
        }
        stopPulse();
        exiting = false;
        progress = 0;
        displayedState = null;
        lookup.close();
        lookup = Subscription.NONE;
        content.removeView(banner.getRoot());
        margin(initialMargin);
        bars.setAppearanceLightStatusBars(lightStatus);
        banner = null;
        page = null;
        call = null;
    }

    @Override public void onResume(LifecycleOwner owner) {
        resumed = true;
        startPulse();
        if (banner != null && !exiting) {
            banner.getRoot().setEnabled(true);
            updateTime();
        }
    }
    @Override public void onPause(LifecycleOwner owner) {
        resumed = false;
        stopPulse();
    }
    @Override public void onStop(LifecycleOwner owner) {
        content.removeCallbacks(tick);
        if (slide != null) slide.end();
    }
    @Override public void onDestroy(LifecycleOwner owner) { hide(); }
}
