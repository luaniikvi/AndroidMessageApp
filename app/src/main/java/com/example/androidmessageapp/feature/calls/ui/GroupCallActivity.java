package com.example.androidmessageapp.feature.calls.ui;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.webkit.*;
import android.widget.Toast;
import com.example.androidmessageapp.feature.calls.CallsRuntime;
import com.example.androidmessageapp.feature.calls.model.Call;
import com.example.androidmessageapp.feature.device.DeviceHost;
import java.util.UUID;
import org.json.*;

import android.app.PictureInPictureParams;
import android.content.Context;
import android.content.Intent;
import android.media.AudioManager;
import android.media.AudioDeviceInfo;
import android.os.Build;
import android.os.SystemClock;
import android.util.Rational;
import com.example.androidmessageapp.R;
import com.example.androidmessageapp.di.ProductionBootstrap;
import com.example.androidmessageapp.di.StartupHost;
import com.example.androidmessageapp.feature.calls.platform.GroupCallService;
import com.example.androidmessageapp.feature.calls.platform.GroupInvite;
import com.example.androidmessageapp.feature.identity.AvatarHost;
import java.lang.ref.WeakReference;
import java.util.HashSet;
import java.util.concurrent.Executors;

/** Local WebRTC page, native authenticated signalling and media permissions. */
public final class GroupCallActivity extends androidx.activity.ComponentActivity {
    private static WeakReference<GroupCallActivity> current = new WeakReference<>(null);
    private final Handler main = new Handler(Looper.getMainLooper());
    private final String peer = UUID.randomUUID().toString();
    private final Runnable logout = () -> main.post(this::finish);
    private final Runnable pump = this::poll;
    private final HashSet<String> avatars = new HashSet<>();
    private final java.util.concurrent.ExecutorService images = Executors.newSingleThreadExecutor();
    private DeviceHost host;
    private WebView web;
    private String path, session, room, title, conversation;
    private boolean video, joined, stopped, loading, dirty, sent, resumed, pendingCamera, started;
    private long seq, lastSuccess;
    private AudioManager audio;
    private int oldMode;
    private boolean oldSpeaker;

    public static Intent intent(Context context, String id, String title, boolean video, String room) {
        return new Intent(context,GroupCallActivity.class).putExtra("conversation",id).putExtra("title",title)
                .putExtra("video",video).putExtra("room",room);
    }
    public static boolean running(String peer) {
        GroupCallActivity active = current.get();
        return active != null && !active.stopped && active.peer.equals(peer);
    }
    public static void serviceFailed(String peer) {
        GroupCallActivity active = current.get();
        if (active != null && running(peer)) active.fail(active.getString(R.string.group_denied));
    }
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (state != null || "group.resume".equals(getIntent().getAction())) { finish(); return; }
        host = (DeviceHost)getApplication();
        if (host instanceof StartupHost) {
            ((StartupHost)host).startup().state().observe(this, status -> {
                if (status == ProductionBootstrap.State.READY && !started) begin();
                else if (status != ProductionBootstrap.State.READY && status != ProductionBootstrap.State.RESTORING) finish();
            });
        } else begin();
    }
    private void begin() {
        started = true;
        session = host.sessionStore().sessionId();
        conversation = getIntent().getStringExtra("conversation");
        String actor = getIntent().getStringExtra("actor");
        if (session == null || conversation == null || CallsRuntime.current() == null ||
                (actor != null && !actor.equals(host.sessionStore().userId()))) { finish(); return; }
        GroupCallActivity existing = current.get();
        if (existing != null && !existing.stopped) {
            if (conversation.equals(existing.conversation)) {
                startActivity(new Intent(this,GroupCallActivity.class).setAction("group.resume")
                        .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT | Intent.FLAG_ACTIVITY_SINGLE_TOP));
                finish();
            } else fail(getString(R.string.social_error_busy));
            return;
        }
        Call direct = CallsRuntime.current().calls().call.getValue();
        if (direct != null && !direct.ended()) { fail(getString(R.string.social_error_busy)); return; }
        current = new WeakReference<>(this);
        path = "group-calls/" + UUID.fromString(conversation);
        host.sessionStore().addCleanup(logout);
        video = getIntent().getBooleanExtra("video", false);
        room = getIntent().getStringExtra("room");
        title = getIntent().getStringExtra("title");
        if (title == null) title = getString(video ? R.string.group_video : R.string.group_audio);
        if (room != null) GroupInvite.dismiss(this,room);
        String[] needed = video ? new String[]{Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA}
                : new String[]{Manifest.permission.RECORD_AUDIO};
        for (String permission : needed) if (checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(needed, 1);
            return;
        }
        open();
    }

    @Override public void onRequestPermissionsResult(int code, String[] names, int[] results) {
        super.onRequestPermissionsResult(code,names,results);
        if (stopped || isFinishing()) return;
        if (code == 2) {
            if (results.length == 1 && results[0] == PackageManager.PERMISSION_GRANTED) {
                pendingCamera = true;
                if (resumed) enableCamera();
            } else js("cameraDenied()");
            return;
        }
        if (code != 1) return;
        for (int grant : results) if (grant != PackageManager.PERMISSION_GRANTED) { finish(); return; }
        if (results.length == 0) finish(); else open();
    }

    private boolean foreground(boolean camera) {
        try {
            startForegroundService(new Intent(this, GroupCallService.class)
                    .putExtra("title",title).putExtra("peer",peer).putExtra("camera",camera));
            return true;
        } catch (RuntimeException denied) { fail(getString(R.string.group_denied)); return false; }
    }

    private void open() {
        if (web != null || !foreground(video)) return;
        audio = getSystemService(AudioManager.class);
        oldMode = audio.getMode();
        oldSpeaker = audio.isSpeakerphoneOn();
        audio.setMode(AudioManager.MODE_IN_COMMUNICATION);
        web = new WebView(this);
        setContentView(web);
        web.addJavascriptInterface(new Controls(),"RoomControls");
        try {
            loadRoom(web, peer, video, () -> !stopped, () -> {
                js("configure(" + JSONObject.quote(title) + ")");
                speaker(video);
                schedule(180);
            });
        } catch (java.io.IOException missing) { finish(); }
        getOnBackPressedDispatcher().addCallback(this,new androidx.activity.OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() { minimize(); }
        });
    }

    @android.annotation.SuppressLint("SetJavaScriptEnabled")
    static void loadRoom(WebView web, String peer, boolean video, java.util.function.BooleanSupplier active,
            Runnable ready) throws java.io.IOException {
        String html;
        try (java.io.InputStream stream = web.getContext().getAssets().open("group-call.html");
             java.util.Scanner scanner = new java.util.Scanner(stream,"UTF-8")) {
            html = scanner.useDelimiter("\\A").next();
        }
        web.setKeepScreenOn(true);
        web.setBackgroundColor(0xffad895a);
        web.setOnApplyWindowInsetsListener((v, insets) -> {
            v.setPadding(0,insets.getSystemWindowInsetTop(),0,insets.getSystemWindowInsetBottom());
            return insets;
        });
        web.getSettings().setAllowFileAccess(false);
        web.getSettings().setAllowContentAccess(false);
        web.getSettings().setBlockNetworkLoads(true);
        web.getSettings().setMediaPlaybackRequiresUserGesture(false);
        web.getSettings().setJavaScriptEnabled(true);
        String origin = "https://appassets.androidplatform.net/";
        web.setWebChromeClient(new WebChromeClient() {
            @Override public void onPermissionRequest(PermissionRequest request) {
                if (!active.getAsBoolean() || !origin.equals(request.getOrigin().toString())) { request.deny(); return; }
                for (String resource : request.getResources()) {
                    if (!PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(resource)
                            && !(PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(resource)
                            && web.getContext().checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)) {
                        request.deny(); return;
                    }
                }
                request.grant(request.getResources());
            }
        });
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { return true; }
            @Override public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
                if (view.getContext() instanceof GroupCallActivity) ((GroupCallActivity)view.getContext()).finish();
                return true;
            }
            @Override public void onPageFinished(WebView v, String url) {
                if (!active.getAsBoolean()) return;
                v.evaluateJavascript("start('" + peer + "'," + video + ")", null);
                ready.run();
            }
        });
        web.loadDataWithBaseURL(origin,html,"text/html","UTF-8",null);
    }

    private void js(String script) {
        if (!stopped && web != null && !isFinishing()) web.evaluateJavascript(script,null);
    }
    private final class Controls {
        @JavascriptInterface public void changed() {
            main.post(() -> { if (loading) dirty = true; else schedule(100); });
        }
        @JavascriptInterface public void end() { main.post(GroupCallActivity.this::finish); }
        @JavascriptInterface public void minimize() { main.post(GroupCallActivity.this::minimize); }
        @JavascriptInterface public void speaker(boolean on) { main.post(() -> GroupCallActivity.this.speaker(on)); }
        @JavascriptInterface public void camera() {
            main.post(() -> {
                if (!resumed || stopped) return;
                if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) enableCamera();
                else requestPermissions(new String[]{Manifest.permission.CAMERA},2);
            });
        }
    }
    private void enableCamera() {
        pendingCamera = false;
        if (foreground(true)) js("openCamera()");
    }
    private void speaker(boolean on) {
        if (stopped || audio == null) return;
        if (Build.VERSION.SDK_INT >= 31) {
            if (!on) audio.clearCommunicationDevice();
            int type = on ? AudioDeviceInfo.TYPE_BUILTIN_SPEAKER : AudioDeviceInfo.TYPE_BUILTIN_EARPIECE;
            AudioDeviceInfo selected = audio.getCommunicationDevice();
            if (on || selected == null || selected.getType() == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER) {
                for (AudioDeviceInfo device:audio.getAvailableCommunicationDevices())
                    if (device.getType() == type) { audio.setCommunicationDevice(device); break; }
            }
        } else audio.setSpeakerphoneOn(on);
        js("speakerState(" + on + ")");
    }
    private void minimize() {
        if (!resumed || stopped || isInPictureInPictureMode()) return;
        if (getPackageManager().hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) {
            try {
                if (enterPictureInPictureMode(new PictureInPictureParams.Builder()
                        .setAspectRatio(new Rational(3,4)).build())) return;
            } catch (IllegalStateException | IllegalArgumentException ignored) { }
        }
        startActivity(com.example.androidmessageapp.feature.device.ChatRoute.intent(this,conversation));
    }
    @Override protected void onUserLeaveHint() {
        super.onUserLeaveHint();
        if (joined) minimize();
    }
    @Override public void onPictureInPictureModeChanged(boolean pip, android.content.res.Configuration config) {
        super.onPictureInPictureModeChanged(pip,config);
        js("document.body.classList.toggle('pip'," + pip + ")");
        if (!pip && !resumed && getLifecycle().getCurrentState() == androidx.lifecycle.Lifecycle.State.CREATED) finish();
    }
    @Override protected void onResume() {
        super.onResume();
        resumed = true;
        if (pendingCamera) enableCamera();
    }
    @Override protected void onPause() { resumed = false; super.onPause(); }

    private void schedule(long delay) {
        if (stopped || isFinishing()) return;
        main.removeCallbacks(pump);
        main.postDelayed(pump,delay);
    }
    private void poll() {
        if (stopped || isFinishing() || loading || web == null) return;
        loading = true;
        web.evaluateJavascript("outgoing()", value -> {
            if (stopped || isFinishing()) return;
            if ("false".equals(value)) { finish(); return; }
            if ("null".equals(value)) { loading = false; schedule(200); return; }
            try {
                JSONObject packet = new JSONObject(value);
                if (packet.has("error")) { fail(getString(R.string.group_denied)); return; }
                packet.put("peer",peer).put("video",video).put("seq",++seq).put("action",joined ? "sync" : "join");
                if (room != null) packet.put("roomId",room);
                send(packet);
            } catch (JSONException invalid) { finish(); }
        });
    }

    private void send(JSONObject packet) {
        if (stopped || !session.equals(host.sessionStore().sessionId())) { finish(); return; }
        if (lastSuccess == 0) lastSuccess = SystemClock.elapsedRealtime();
        sent = true;
        host.deviceApi().request("POST",path,packet,true,(data,error) -> main.post(() -> {
            if (stopped || isFinishing()) return;
            if (error != null || !(data instanceof JSONObject)) {
                if (error != null && (error.status==0 || error.status>=500 || error.status==429)
                        && SystemClock.elapsedRealtime()-lastSuccess < 12000) {
                    js("reconnecting()");
                    main.postDelayed(() -> send(packet),1200);
                    return;
                }
                fail(error != null && error.status==410 ? getString(R.string.group_closed)
                        : error != null && "MODE_MISMATCH".equals(error.code)
                        ? "Hãy tham gia từ thẻ cuộc gọi đang diễn ra trong nhóm"
                        : "Không thể tham gia. Kiểm tra kết nối và giới hạn 4 người.");
                return;
            }
            joined = true;
            lastSuccess = SystemClock.elapsedRealtime();
            JSONObject result = (JSONObject)data;
            room = result.optString("roomId",room);
            if (room != null) GroupInvite.dismiss(this,room);
            js("receive(" + result + ")");
            JSONArray peers = result.optJSONArray("peers");
            if (peers != null) loadAvatars(peers);
            loading = false;
            // Burst during negotiation, then back off to a lightweight heartbeat.
            schedule(dirty ? 100 : seq < 8 ? 420 : 1600);
            dirty = false;
        }));
    }

    private void loadAvatars(JSONArray peers) {
        if (!(host instanceof AvatarHost)) return;
        for (int i=0;i<peers.length();i++) {
            JSONObject p = peers.optJSONObject(i);
            if (p == null || p.isNull("avatar")) continue;
            String id = p.optString("id"), attachment = p.optString("avatar");
            if (!avatars.add(id)) continue;
            ((AvatarHost)host).loadAvatar(attachment,(data,error) -> main.post(() -> {
                if (stopped || !(data instanceof android.graphics.Bitmap)) return;
                images.execute(() -> {
                    java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
                    ((android.graphics.Bitmap)data).compress(android.graphics.Bitmap.CompressFormat.JPEG,82,out);
                    String image = android.util.Base64.encodeToString(out.toByteArray(),android.util.Base64.NO_WRAP);
                    main.post(() -> js("avatar(" + JSONObject.quote(id) + ",'" + image + "')"));
                });
            }));
        }
    }
    private void fail(String message) {
        Toast.makeText(this,message,Toast.LENGTH_LONG).show();
        finish();
    }

    private void shutdown() {
        if (stopped) return;
        stopped = true;
        main.removeCallbacksAndMessages(null);
        images.shutdownNow();
        if (host != null) host.sessionStore().removeCleanup(logout);
        if (current.get() == this) {
            current.clear();
            stopService(new Intent(this,GroupCallService.class));
        }
        if (web!=null) {
            web.removeJavascriptInterface("RoomControls");
            if (web.getParent() instanceof android.view.ViewGroup)
                ((android.view.ViewGroup) web.getParent()).removeView(web);
            web.destroy();
            if (sent && session.equals(host.sessionStore().sessionId())) try {
                JSONObject leave = new JSONObject().put("action","leave").put("peer",peer).put("video",video)
                        .put("seq",++seq).put("ack",0).put("signals",new JSONArray()).put("roomId",room);
                host.deviceApi().request("POST",path,leave,true,(data,error)->{});
            } catch (JSONException ignored) { }
        }
        if (audio != null) {
            if (Build.VERSION.SDK_INT >= 31) audio.clearCommunicationDevice();
            else audio.setSpeakerphoneOn(oldSpeaker);
            audio.setMode(oldMode);
        }
    }
    @Override public void finish() { shutdown(); super.finish(); }
    @Override protected void onDestroy() { shutdown(); super.onDestroy(); }
}
