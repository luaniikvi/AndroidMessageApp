package com.example.androidmessageapp.feature.calls.ui;

import android.Manifest;
import android.content.pm.PackageManager;
import android.os.*;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.ViewModelProvider;
import androidx.appcompat.app.AppCompatActivity;
import com.example.androidmessageapp.R;
import com.example.androidmessageapp.databinding.SocialCallScreenBinding;
import com.example.androidmessageapp.core.contracts.*;
import com.example.androidmessageapp.feature.calls.model.Call;
import com.example.androidmessageapp.feature.calls.CallsHost;
import com.example.androidmessageapp.data.social.model.Conversation;
import com.example.androidmessageapp.core.ui.*;
import java.time.Instant;
import java.util.*;

public final class CallScreen implements SocialScreen {
    private final SocialCallScreenBinding binding;
    private final CallsHost graph;
    private final AppCompatActivity activity;
    private final Route route;
    private final CallStartViewModel vm;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Subscription nameRequest = Subscription.NONE;
    private String namedConversation;
    private final Avatar avatar = new Avatar();
    private final ActivityResultLauncher<String[]> permissions;
    private final Runnable ticker = new Runnable() { public void run() { duration(); handler.postDelayed(this, 1000); } };
    public CallScreen(AppCompatActivity activity, CallsHost graph, Route route) {
        this.activity = activity; this.graph = graph; this.route = route;
        graph.calls().error.setValue(null);
        binding = SocialCallScreenBinding.inflate(activity.getLayoutInflater());
        binding.local.setZOrderMediaOverlay(true);
        activity.setContentView(binding.getRoot());
        // Video extends behind system bars. Only controls and the small self view need safe insets.
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(binding.getRoot(), (root, insets) -> {
            androidx.core.graphics.Insets bars = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars()
                    | androidx.core.view.WindowInsetsCompat.Type.displayCutout());
            binding.callControls.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            layoutVideo();
            return insets;
        });
        binding.toolbar.setNavigationOnClickListener(v -> activity.finish());
        activity.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(ContextCompat.getColor(activity, R.color.social_call_background)));
        // Calling uses a dark surface in both app themes. Keep system icons readable.
        androidx.core.view.WindowInsetsControllerCompat bars = androidx.core.view.WindowCompat.getInsetsController(activity.getWindow(), binding.getRoot());
        bars.setAppearanceLightStatusBars(false); bars.setAppearanceLightNavigationBars(false);
        activity.getWindow().setNavigationBarContrastEnforced(false);
        Ui.visible(binding.demo, graph.demo()); binding.name.setText(R.string.social_unknown_peer);
        vm = new ViewModelProvider(activity, graph.factory(activity, route)).get(CallStartViewModel.class);
        permissions = activity.registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(), result -> {
            String action = vm.pendingPermission(); vm.pendingPermission(null);
            if (action != null && granted()) execute(action); else if (action != null) permissionDenied();
        });
        binding.start.setOnClickListener(v -> permission(route.name == Route.Name.StartCall ? "start" : "resume"));
        binding.accept.setOnClickListener(v -> permission("accept")); binding.reject.setOnClickListener(v -> graph.calls().reject());
        binding.end.setOnClickListener(v -> { Call c = graph.calls().call.getValue(); if (c == null || c.ended() || !c.canControl) activity.finish(); else graph.calls().end(); });
        binding.mic.setOnClickListener(v -> graph.calls().microphone(!Boolean.TRUE.equals(graph.calls().micEnabled.getValue())));
        binding.speaker.setOnClickListener(v -> graph.calls().speaker(!Boolean.TRUE.equals(graph.calls().speakerEnabled.getValue())));
        binding.camera.setOnClickListener(v -> graph.calls().camera(!Boolean.TRUE.equals(graph.calls().cameraEnabled.getValue()))); binding.switchCamera.setOnClickListener(v -> graph.calls().switchCamera());
        graph.calls().micEnabled.observe(activity, enabled -> binding.mic.setChecked(Boolean.TRUE.equals(enabled)));
        graph.calls().cameraEnabled.observe(activity, enabled -> { binding.camera.setChecked(Boolean.TRUE.equals(enabled)); render(); });
        graph.calls().remoteVideoReady.observe(activity, ready -> { layoutVideo(); render(); });
        graph.calls().speakerEnabled.observe(activity, enabled -> binding.speaker.setChecked(Boolean.TRUE.equals(enabled)));
        graph.calls().busy.observe(activity, busy -> render()); vm.busy.observe(activity, busy -> render());
        graph.calls().mediaReady.observe(activity, ready -> render()); graph.calls().ending.observe(activity, ending -> render());
        graph.calls().error.observe(activity, error -> { Ui.error(binding.error, error); render(); if (error != null && error.accessLost()) { binding.name.setText(R.string.social_unknown_peer); avatar.close(); activity.finish(); } }); vm.error.observe(activity, error -> Ui.error(binding.error, error));
        graph.calls().call.observe(activity, c -> render());
        vm.created.observe(activity, id -> { if (id != null && !activity.isFinishing() && route.name == Route.Name.StartCall && vm.consumeNavigation()) { graph.navigator().open(Route.of(Route.Name.Call, id)); activity.finish(); } });
        if (route.name == Route.Name.Call) { graph.calls().open(route.id); }
        else loadName(route.id);
        render();
    }
    private String mode() { Call c = graph.calls().call.getValue(); return route.name == Route.Name.StartCall ? route.mode : c == null ? "AUDIO" : c.mode; }
    private boolean granted() { return ContextCompat.checkSelfPermission(activity, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED && (!mode().equals("VIDEO") || ContextCompat.checkSelfPermission(activity, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED); }
    private void permission(String action) {
        if (mode().equals("VIDEO") && !activity.getPackageManager().hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)) { permissionDenied(); return; }
        if (granted()) { execute(action); return; }
        vm.pendingPermission(action); List<String> needed = new ArrayList<>(); needed.add(Manifest.permission.RECORD_AUDIO); if (mode().equals("VIDEO")) needed.add(Manifest.permission.CAMERA);
        if (Build.VERSION.SDK_INT >= 33) needed.add(Manifest.permission.POST_NOTIFICATIONS);
        permissions.launch(needed.toArray(new String[0]));
    }
    private void permissionDenied() {
        if (route.name == Route.Name.Call) graph.calls().permissionDenied();
        else vm.error.setValue(new ApiError("PERMISSION_DENIED", 403, null));
    }
    private void execute(String action) {
        if (action.equals("start")) vm.start(route.id, route.mode); else if (action.equals("accept")) graph.calls().accept(); else graph.calls().resumeMedia(); render();
    }
    private void loadName(String id) {
        if (id.equals(namedConversation)) return; namedConversation = id; nameRequest.close();
        nameRequest = graph.conversations().get(id, new Callback<Conversation>() {
            public void onSuccess(Conversation c) { binding.name.setText(c.title); avatar.bind(graph.attachments(), binding.avatar, c.avatarAttachmentId, false); }
            public void onError(ApiError error) { binding.name.setText(R.string.social_unknown_peer); }
        });
    }
    private int dp(int value) { return Math.round(value * activity.getResources().getDisplayMetrics().density); }
    private void layoutVideo() {
        boolean inset = Boolean.TRUE.equals(graph.calls().remoteVideoReady.getValue());
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) binding.local.getLayoutParams();
        int width = inset ? dp(96) : ViewGroup.LayoutParams.MATCH_PARENT;
        int height = inset ? dp(128) : ViewGroup.LayoutParams.MATCH_PARENT;
        int top = inset ? binding.callControls.getPaddingTop() + dp(12) : 0;
        int end = inset ? binding.callControls.getPaddingEnd() + dp(12) : 0;
        if (params.width == width && params.height == height && params.topMargin == top && params.getMarginEnd() == end) return;
        params.width = width; params.height = height;
        params.gravity = Gravity.TOP | Gravity.END;
        params.topMargin = top; params.setMarginEnd(end);
        binding.local.setLayoutParams(params);
    }
    private void render() {
        Call c = graph.calls().call.getValue(); boolean starting = route.name == Route.Name.StartCall;
        boolean matches = c != null && (starting || route.id.equals(c.id)); boolean waiting = Boolean.TRUE.equals(graph.calls().busy.getValue()) || Boolean.TRUE.equals(vm.busy.getValue());
        if (matches) loadName(c.conversationId);
        boolean incoming = matches && c.calleeId.equals(graph.actorId()) && c.state.equals("RINGING") && c.canControl;
        boolean controlling = matches && c.canControl && !c.ended();
        boolean media = controlling && !c.state.equals("RINGING") && graph.calls().hasConsent();
        boolean preview = !starting && controlling && c.callerId.equals(graph.actorId())
                && c.state.equals("RINGING") && c.mode.equals("VIDEO") && graph.calls().hasConsent();
        Ui.visible(binding.start, starting || (controlling && !incoming && !graph.calls().hasConsent() && !Boolean.TRUE.equals(graph.calls().ending.getValue()) && !c.state.equals("RINGING")));
        binding.start.setEnabled(!waiting); Ui.fade(binding.incoming, incoming); binding.accept.setEnabled(!waiting && !cExpired(c)); binding.reject.setEnabled(!waiting);
        binding.start.setText(granted() ? R.string.social_call_start : R.string.social_grant_permission);
        Ui.visible(binding.mic, media); Ui.visible(binding.speaker, media); Ui.visible(binding.camera, media && c.mode.equals("VIDEO")); Ui.visible(binding.switchCamera, media && c.mode.equals("VIDEO"));
        boolean controlsReady = Boolean.TRUE.equals(graph.calls().mediaReady.getValue()); binding.mic.setEnabled(controlsReady); binding.speaker.setEnabled(controlsReady); binding.camera.setEnabled(controlsReady); binding.switchCamera.setEnabled(controlsReady);
        boolean video = preview || (media && c.mode.equals("VIDEO"));
        Ui.visible(binding.local, video && Boolean.TRUE.equals(graph.calls().cameraEnabled.getValue()));
        Ui.visible(binding.remote, media && c.mode.equals("VIDEO"));
        Ui.visible(binding.avatar, !video);
        Ui.visible(binding.videoShade, video);
        binding.callInfo.setGravity(video ? Gravity.TOP | Gravity.CENTER_HORIZONTAL : Gravity.CENTER);
        binding.callInfo.setPaddingRelative(dp(24), video ? 0 : dp(24),
                video && Boolean.TRUE.equals(graph.calls().remoteVideoReady.getValue()) ? dp(116) : dp(24), dp(24));
        Ui.visible(binding.end, !incoming && !starting); binding.end.setEnabled(!waiting);
        binding.end.setText(matches && controlling ? (c.state.equals("RINGING") ? R.string.social_cancel : R.string.social_end_call) : R.string.social_back);
        if (starting) binding.status.setText(waiting ? R.string.social_connection_wait : R.string.social_permission);
        else if (!matches) binding.status.setText(R.string.social_connection_wait);
        else if (!c.canControl && !c.ended()) binding.status.setText(R.string.social_call_taken);
        else binding.status.setText(state(c)); duration();
    }
    private static boolean cExpired(Call call) { return call != null && call.expired(Instant.now()); }
    public static int state(Call c) {
        switch (c.state) {
            case "RINGING": return R.string.social_ringing;
            case "CONNECTING": return R.string.social_connecting;
            case "ACTIVE": return R.string.social_active;
            default:
                if ("MISSED".equals(c.endReason)) return R.string.social_missed;
                if ("DECLINED".equals(c.endReason)) return R.string.social_declined;
                if ("CONNECTION_FAILED".equals(c.endReason)) return R.string.social_failed;
                if ("CANCELLED".equals(c.endReason)) return R.string.social_cancelled;
                if ("DISCONNECTED".equals(c.endReason)) return R.string.social_disconnected;
                if ("PERMISSION_DENIED".equals(c.endReason)) return R.string.social_permission_denied;
                if ("SESSION_REVOKED".equals(c.endReason) || "ACCESS_REVOKED".equals(c.endReason)) return R.string.social_revoked;
                return R.string.social_ended;
        }
    }
    private void duration() {
        Call c = graph.calls().call.getValue(); boolean show = route.name == Route.Name.Call && c != null && route.id.equals(c.id) && c.connectedAt != null;
        Ui.visible(binding.duration, show); if (show) { long seconds = c.durationSeconds(Instant.now()); binding.duration.setText(activity.getString(R.string.social_duration, seconds / 60, seconds % 60)); }
    }
    @Override public void onStart() { if (route.name == Route.Name.Call) graph.calls().attach(binding.local, binding.remote); handler.removeCallbacks(ticker); handler.post(ticker); }
    @Override public void onStop() { handler.removeCallbacks(ticker); if (route.name == Route.Name.Call) graph.calls().detach(binding.local); }
    @Override public void close() { handler.removeCallbacksAndMessages(null); binding.incoming.animate().cancel(); permissions.unregister(); nameRequest.close(); avatar.close(); if (route.name == Route.Name.Call) graph.calls().detach(binding.local); }
}
