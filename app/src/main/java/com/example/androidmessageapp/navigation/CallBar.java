package com.example.androidmessageapp.navigation;

import android.app.Activity;
import android.app.Application;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.lifecycle.Observer;
import com.example.androidmessageapp.feature.calls.core.CallController;
import com.example.androidmessageapp.feature.calls.model.Call;
import com.example.androidmessageapp.feature.calls.ui.CallScreen;
import com.example.androidmessageapp.core.contracts.Route;
import com.example.androidmessageapp.R;
import com.example.androidmessageapp.databinding.SocialCallBarBinding;

/** The call belongs to the session. The bar belongs only to the currently visible screen. */
public final class CallBar implements Application.ActivityLifecycleCallbacks, AutoCloseable {
    private final Application app;
    private final CallController calls;
    private final String actorId;
    private final Observer<Call> callObserver = ignored -> render();
    private final Observer<Boolean> busyObserver = ignored -> render();
    private Activity foreground;
    private SocialCallBarBinding bar;
    private View content;
    private int originalTop;

    public CallBar(Application app, CallController calls, String actorId) {
        this.app = app;
        this.calls = calls;
        this.actorId = actorId;
        app.registerActivityLifecycleCallbacks(this);
        calls.call.observeForever(callObserver);
        calls.busy.observeForever(busyObserver);
    }

    @Override public void onActivityResumed(Activity activity) {
        remove();
        foreground = activity;
        render();
    }

    private void render() {
        Call call = calls.call.getValue();
        if (foreground == null || foreground.isFinishing() || call == null || call.ended()
                || !call.canControl || (foreground instanceof SocialActivity && ((SocialActivity) foreground).showsCall())) {
            remove();
            return;
        }
        if (bar == null) {
            ViewGroup parent = foreground.findViewById(android.R.id.content);
            if (!(parent instanceof FrameLayout) || parent.getChildCount() == 0) return;
            content = parent.getChildAt(0);
            originalTop = ((ViewGroup.MarginLayoutParams) content.getLayoutParams()).topMargin;
            bar = SocialCallBarBinding.inflate(foreground.getLayoutInflater(), parent, false);
            View banner = bar.getRoot();
            // The screen already handles its own system bars. Move it down only by the bar height.
            banner.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
                if (bar != null && bar.getRoot() == v) offsetContent(b - t);
            });
            ViewCompat.setOnApplyWindowInsetsListener(banner, (view, insets) -> {
                Insets safe = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
                FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) view.getLayoutParams();
                if (params.topMargin != safe.top || params.leftMargin != safe.left || params.rightMargin != safe.right) {
                    params.setMargins(safe.left, safe.top, safe.right, 0);
                    view.setLayoutParams(params);
                }
                return insets;
            });
            parent.addView(banner);
            ViewCompat.requestApplyInsets(banner);
        }
        boolean ringing = "RINGING".equals(call.state);
        bar.callState.setText(CallScreen.state(call));
        bar.returnLabel.setCompoundDrawablesRelativeWithIntrinsicBounds(
                "VIDEO".equals(call.mode) ? R.drawable.social_ic_video : R.drawable.social_ic_call, 0, 0, 0);
        bar.endMinimizedCall.setText(!ringing ? R.string.social_end_call :
                call.callerId.equals(actorId) ? R.string.social_cancel : R.string.social_reject);
        bar.endMinimizedCall.setEnabled(!Boolean.TRUE.equals(calls.busy.getValue()));
        bar.returnCall.setOnClickListener(view -> {
            if (foreground != null && calls.call.getValue() == call) {
                foreground.startActivity(SocialActivity.intent(foreground, Route.of(Route.Name.Call, call.id)));
            }
        });
        bar.endMinimizedCall.setOnClickListener(view -> {
            if (calls.call.getValue() == call) calls.end();
        });
    }

    private void offsetContent(int height) {
        ViewGroup.MarginLayoutParams params = (ViewGroup.MarginLayoutParams) content.getLayoutParams();
        if (params.topMargin != originalTop + height) {
            params.topMargin = originalTop + height;
            content.setLayoutParams(params);
        }
    }

    private void remove() {
        if (bar == null) return;
        View banner = bar.getRoot();
        bar = null;
        if (banner.getParent() instanceof ViewGroup) ((ViewGroup) banner.getParent()).removeView(banner);
        offsetContent(0);
        content = null;
    }

    @Override public void onActivityPaused(Activity activity) {
        if (foreground == activity) { remove(); foreground = null; }
    }
    @Override public void onActivityCreated(Activity activity, Bundle state) { }
    @Override public void onActivityStarted(Activity activity) { }
    @Override public void onActivityStopped(Activity activity) { }
    @Override public void onActivitySaveInstanceState(Activity activity, Bundle state) { }
    @Override public void onActivityDestroyed(Activity activity) { onActivityPaused(activity); }
    @Override public void close() {
        app.unregisterActivityLifecycleCallbacks(this);
        calls.call.removeObserver(callObserver);
        calls.busy.removeObserver(busyObserver);
        remove();
        foreground = null;
    }
}
