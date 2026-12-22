package com.example.androidmessageapp.feature.calls.ui;

import android.Manifest;
import android.content.pm.PackageManager;
import android.os.*;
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
    private boolean videoVisible;
    private final Avatar avatar = new Avatar();
    private final ActivityResultLauncher<String[]> permissions;
    private final Runnable ticker = new Runnable() { public void run() { duration(); handler.postDelayed(this, 1000); } };
    public CallScreen(AppCompatActivity activity, CallsHost graph, Route route) {
        this.activity = activity; this.graph = graph; this.route = route;
        graph.calls().error.setValue(null);
        binding = SocialCallScreenBinding.inflate(activity.getLayoutInflater()); Ui.content(activity, binding.getRoot()); binding.toolbar.setNavigationOnClickListener(v -> activity.finish());
        activity.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(ContextCompat.getColor(activity, R.color.messy_video)));
        // Calling uses a dark surface in both app themes. Keep system icons readable.
        androidx.core.view.WindowInsetsControllerCompat bars = androidx.core.view.WindowCompat.getInsetsController(activity.getWindow(), binding.getRoot());
        bars.setAppearanceLightStatusBars(false); bars.setAppearanceLightNavigationBars(false);
        activity.getWindow().setNavigationBarContrastEnforced(false);
        Ui.visible(binding.demo, graph.demo()); binding.name.setText(R.string.social_unknown_peer);
        vm = new ViewModelProvider(activity, graph.factory(activity, route)).get(CallStartViewModel.class);
        permissions = activity.registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(), result -> {
            String action = vm.pendingPermission(); vm.pendingPermission(null);
            // The returned map is authoritative: checkSelfPermission can still report the old
            // value inside this callback, which made a freshly granted permission look denied
            // until the app was restarted. It also drives the "grant permission" label.
            boolean allowed = granted(result);
            render();
            if (action != null && allowed) execute(action); else if (action != null) permissionDenied();
        });
        binding.start.setOnClickListener(v -> permission(route.name == Route.Name.StartCall ? "start" : "resume"));
        binding.accept.setOnClickListener(v -> permission("accept")); binding.reject.setOnClickListener(v -> graph.calls().reject());
        binding.end.setOnClickListener(v -> {
            Call c = graph.calls().call.getValue();
            if (c == null || !route.id.equals(c.id) || c.ended() || !c.canControl) activity.finish();
            else graph.calls().end();
        });
        binding.mic.setOnClickListener(v -> graph.calls().microphone(!Boolean.TRUE.equals(graph.calls().micEnabled.getValue())));
        binding.speaker.setOnClickListener(v -> graph.calls().speaker(!Boolean.TRUE.equals(graph.calls().speakerEnabled.getValue())));
        binding.camera.setOnClickListener(v -> graph.calls().camera(!Boolean.TRUE.equals(graph.calls().cameraEnabled.getValue()))); binding.switchCamera.setOnClickListener(v -> graph.calls().switchCamera());
        graph.calls().micEnabled.observe(activity, enabled -> controls());
        graph.calls().cameraEnabled.observe(activity, enabled -> controls());
        graph.calls().speakerEnabled.observe(activity, enabled -> controls());
        graph.calls().busy.observe(activity, busy -> render()); vm.busy.observe(activity, busy -> render());
        graph.calls().mediaReady.observe(activity, ready -> render()); graph.calls().ending.observe(activity, ending -> render());
        graph.calls().error.observe(activity, error -> { Ui.error(binding.error, error); render(); if (error != null && error.accessLost()) { binding.name.setText(R.string.social_unknown_peer); avatar.close(); activity.finish(); } }); vm.error.observe(activity, error -> {
            Ui.error(binding.error, error);
            render();
        });
        graph.calls().call.observe(activity, c -> render());
        vm.created.observe(activity, id -> { if (id != null && route.name == Route.Name.StartCall && vm.consumeNavigation()) { graph.navigator().open(Route.of(Route.Name.Call, id)); activity.finish(); } });
        if (route.name == Route.Name.Call) { graph.calls().open(route.id); }
        else loadName(route.id);
        render();
    }
    private String mode() { Call c = graph.calls().call.getValue(); return route.name == Route.Name.StartCall ? route.mode : c == null ? "AUDIO" : c.mode; }
    private boolean granted() { return granted(null); }
    /** Decides the current grant; a just-returned grant map overrides a stale live check. */
    private boolean granted(Map<String, Boolean> result) {
        List<String> required = new ArrayList<>();
        required.add(Manifest.permission.RECORD_AUDIO);
        if (mode().equals("VIDEO")) required.add(Manifest.permission.CAMERA);
        Map<String, Boolean> live = new HashMap<>();
        for (String permission : required) {
            live.put(permission, ContextCompat.checkSelfPermission(activity, permission)
                    == PackageManager.PERMISSION_GRANTED);
        }
        return CallPermissionRules.granted(required, result, live);
    }
    private void permission(String action) {
        if (mode().equals("VIDEO") && !activity.getPackageManager().hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)) { permissionDenied(); return; }
        if (granted()) { execute(action); return; }
        if (vm.pendingPermission() != null) return;
        vm.pendingPermission(action);
        List<String> needed = new ArrayList<>();
        if (ContextCompat.checkSelfPermission(activity, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
            needed.add(Manifest.permission.RECORD_AUDIO);
        if (mode().equals("VIDEO") && ContextCompat.checkSelfPermission(activity, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED)
            needed.add(Manifest.permission.CAMERA);
        permissions.launch(needed.toArray(new String[0]));
    }
    private void permissionDenied() {
        if (route.name == Route.Name.Call) {
            Call current = graph.calls().call.getValue();
            if (current != null && route.id.equals(current.id) && current.canControl && !current.ended())
                graph.calls().permissionDenied();
        }
        else vm.error.setValue(new ApiError("PERMISSION_DENIED", 403, null));
    }
    private void execute(String action) {
        if (action.equals("start")) vm.start(route.id, route.mode);
        else {
            Call c = graph.calls().call.getValue();
            if (c == null || !route.id.equals(c.id) || !c.canControl || c.ended()) return;
            if (action.equals("accept")) {
                if (!cExpired(c) && "RINGING".equals(c.state)) graph.calls().accept();
            } else graph.calls().resumeMedia();
        }
        render();
    }
    private void loadName(String id) {
        if (id.equals(namedConversation)) return; namedConversation = id; nameRequest.close();
        nameRequest = graph.conversations().get(id, new Callback<Conversation>() {
            public void onSuccess(Conversation c) {
                if (!id.equals(namedConversation)) return;
                binding.name.setText(c.title);
                if (videoVisible) binding.toolbar.setTitle(c.title);
                avatar.bind(graph.attachments(), binding.avatar, c.avatarAttachmentId, false);
            }
            public void onError(ApiError error) {
                if (id.equals(namedConversation)) binding.name.setText(R.string.social_unknown_peer);
            }
        });
    }
    private void control(com.google.android.material.button.MaterialButton button, Boolean value) {
        boolean enabled = Boolean.TRUE.equals(value);
        button.setChecked(enabled);
        androidx.core.view.ViewCompat.setStateDescription(button,
                activity.getString(enabled ? R.string.call_control_on : R.string.call_control_off));
    }
    private void controls() {
        boolean ready = Boolean.TRUE.equals(graph.calls().mediaReady.getValue())
                && !Boolean.TRUE.equals(graph.calls().ending.getValue());
        boolean camera = Boolean.TRUE.equals(graph.calls().cameraEnabled.getValue());
        binding.mic.setEnabled(ready);
        binding.speaker.setEnabled(ready);
        binding.camera.setEnabled(ready);
        binding.switchCamera.setEnabled(ready && camera);
        control(binding.mic, graph.calls().micEnabled.getValue());
        control(binding.speaker, graph.calls().speakerEnabled.getValue());
        control(binding.camera, camera);
        Ui.visible(binding.local, videoVisible && camera);
    }
    private void render() {
        Call c = graph.calls().call.getValue(); boolean starting = route.name == Route.Name.StartCall;
        // A new call preview must not display a previously ended call or its controls.
        boolean matches = !starting && c != null && route.id.equals(c.id);
        boolean ending = matches && Boolean.TRUE.equals(graph.calls().ending.getValue());
        boolean waiting = ending || Boolean.TRUE.equals(graph.calls().busy.getValue()) || Boolean.TRUE.equals(vm.busy.getValue());
        if (matches) loadName(c.conversationId);
        boolean incoming = matches && c.calleeId.equals(graph.actorId()) && c.state.equals("RINGING") && c.canControl;
        // Consume once, only after the authenticated call matches this private Activity.
        if (incoming && !waiting && !cExpired(c) && activity.getIntent().hasExtra("call_action")
                && activity.getLifecycle().getCurrentState().isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) {
            String command = activity.getIntent().getStringExtra("call_action");
            activity.getIntent().removeExtra("call_action");
            if ("accept".equals(command)) permission("accept");
            else if ("reject".equals(command)) graph.calls().reject();
        }
        boolean controlling = matches && c.canControl && !c.ended();
        if (matches) {
            activity.setShowWhenLocked(controlling && c.calleeId.equals(graph.actorId()));
            activity.setTurnScreenOn(incoming);
        }
        boolean media = controlling && !c.state.equals("RINGING") && graph.calls().hasConsent();
        ApiError startFailure = vm.error.getValue();
        boolean retryStart = starting && startFailure != null && !"STRANGER_CALLS_DISABLED".equals(startFailure.code);
        boolean resumeCall = controlling && !incoming && !graph.calls().hasConsent() && !ending && !c.state.equals("RINGING");
        Ui.visible(binding.start, retryStart || resumeCall);
        binding.start.setEnabled(!waiting); Ui.fade(binding.incoming, incoming); binding.accept.setEnabled(!waiting && !cExpired(c)); binding.reject.setEnabled(!waiting);
        boolean video = "VIDEO".equals(mode());
        binding.start.setText(!granted() ? R.string.social_grant_permission
                : starting ? R.string.social_retry : R.string.call_in_progress_action);
        binding.start.setIconResource(video ? R.drawable.social_ic_video : R.drawable.social_ic_call);
        Ui.visible(binding.callProgress, waiting || (!starting && !matches && graph.calls().error.getValue() == null)
                || (matches && "CONNECTING".equals(c.state)));
        Ui.fade(binding.callControls, media);
        Ui.visible(binding.camera, video);
        Ui.visible(binding.switchCamera, video);
        videoVisible = media && video && Boolean.TRUE.equals(graph.calls().mediaReady.getValue());
        Ui.visible(binding.remote, videoVisible);
        Ui.visible(binding.callProfile, !videoVisible);
        controls();
        if (videoVisible) binding.toolbar.setTitle(binding.name.getText());
        else {
            binding.toolbar.setSubtitle(null);
            binding.toolbar.setTitle(incoming ? (video ? R.string.social_incoming_video : R.string.social_incoming_audio)
                    : (video ? R.string.social_video_call : R.string.social_audio_call));
        }
        Ui.visible(binding.end, !incoming && !starting); binding.end.setEnabled(!waiting);
        binding.end.setText(matches && controlling ? (c.state.equals("RINGING") ? R.string.social_cancel : R.string.social_end_call) : R.string.social_back);
        binding.end.setIconResource(controlling ? R.drawable.call_ic_end : R.drawable.social_ic_back);
        binding.end.setBackgroundTintList(android.content.res.ColorStateList.valueOf(
                activity.getColor(controlling ? R.color.messy_red : R.color.call_controls_background)));
        if (starting && startFailure != null && granted()) binding.status.setText(null);
        else if (starting) binding.status.setText(granted() ? R.string.social_connection_wait
                : video ? R.string.call_access_video : R.string.call_access_audio);
        else if (ending) binding.status.setText(R.string.call_ending);
        else if (!matches) binding.status.setText(R.string.social_connection_wait);
        else if (!c.canControl && !c.ended()) binding.status.setText(R.string.social_call_taken);
        else if ("MISSED".equals(c.endReason) && c.callerId.equals(graph.actorId())) binding.status.setText(R.string.call_no_answer);
        else binding.status.setText(state(c));
        duration();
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
        if (binding.incoming.getVisibility() == android.view.View.VISIBLE && cExpired(c)) binding.accept.setEnabled(false);
        Ui.visible(binding.duration, show);
        if (show) {
            long seconds = c.durationSeconds(Instant.now());
            binding.duration.setText(activity.getString(R.string.social_duration, seconds / 60, seconds % 60));
        }
        if (videoVisible) binding.toolbar.setSubtitle(show && "ACTIVE".equals(c.state)
                ? binding.duration.getText() : binding.status.getText());
    }
    @Override public void onStart() {
        if (route.name == Route.Name.Call) graph.calls().attach(binding.local, binding.remote);
        else if (vm.pendingPermission() == null && vm.error.getValue() == null
                && vm.created.getValue() == null && !Boolean.TRUE.equals(vm.busy.getValue())) {
            permission("start");
        }
        handler.removeCallbacks(ticker);
        handler.post(ticker);
    }
    @Override public void onStop() { handler.removeCallbacks(ticker); if (route.name == Route.Name.Call) graph.calls().detach(binding.local); }
    @Override public void close() {
        handler.removeCallbacksAndMessages(null);
        binding.incoming.animate().cancel();
        binding.callControls.animate().cancel();
        permissions.unregister();
        namedConversation = null;
        nameRequest.close();
        avatar.close();
        if (route.name == Route.Name.Call) graph.calls().detach(binding.local);
    }
}
