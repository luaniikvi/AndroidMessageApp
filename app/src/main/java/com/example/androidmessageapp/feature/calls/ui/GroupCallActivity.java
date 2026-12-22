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

/** Only the bundled page handles media. Authentication and room identity stay native. */
public final class GroupCallActivity extends Activity {
    private final Handler main = new Handler(Looper.getMainLooper());
    private final String peer = UUID.randomUUID().toString();
    private final Runnable logout = () -> main.post(this::finish);
    private DeviceHost host;
    private WebView web;
    private String path, session;
    private boolean video, joined, stopped;
    private long seq, lastSuccess;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        host = (DeviceHost)getApplication();
        session = host.sessionStore().sessionId();
        String id = getIntent().getStringExtra("conversation");
        if (session == null || id == null || CallsRuntime.current() == null) { finish(); return; }
        Call current = CallsRuntime.current().calls().call.getValue();
        if (current != null && !current.ended()) { fail("Bạn đang có cuộc gọi khác"); return; }
        path = "group-calls/" + UUID.fromString(id);
        host.sessionStore().addCleanup(logout);
        video = getIntent().getBooleanExtra("video", false);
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
        for (int grant : results) if (grant != PackageManager.PERMISSION_GRANTED) { finish(); return; }
        if (results.length == 0) finish(); else open();
    }

    private void open() {
        web = new WebView(this);
        setContentView(web);
        try {
            loadRoom(web, peer, video, () -> !stopped, () -> main.postDelayed(this::poll, 250));
        } catch (java.io.IOException missing) { finish(); }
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
        web.setBackgroundColor(0xff0b2023);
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
                            && !(video && PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(resource))) {
                        request.deny(); return;
                    }
                }
                request.grant(request.getResources());
            }
        });
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { return true; }
            @Override public void onPageFinished(WebView v, String url) {
                if (!active.getAsBoolean()) return;
                v.evaluateJavascript("start('" + peer + "'," + video + ")", null);
                ready.run();
            }
        });
        web.loadDataWithBaseURL(origin,html,"text/html","UTF-8",null);
    }

    private void poll() {
        if (stopped || isFinishing()) return;
        web.evaluateJavascript("outgoing()", value -> {
            if (stopped) return;
            if ("false".equals(value)) { finish(); return; }
            if ("null".equals(value)) { main.postDelayed(this::poll,250); return; }
            try {
                JSONObject packet = new JSONObject(value);
                if (packet.has("error")) { fail("Không mở được mic hoặc camera"); return; }
                packet.put("peer",peer).put("video",video).put("seq",++seq).put("action",joined ? "sync" : "join");
                send(packet);
            } catch (JSONException invalid) { finish(); }
        });
    }
    private void send(JSONObject packet) {
        if (stopped || !session.equals(host.sessionStore().sessionId())) { finish(); return; }
        if (lastSuccess==0) lastSuccess = android.os.SystemClock.elapsedRealtime();
        host.deviceApi().request("POST",path,packet,true,(data,error) -> main.post(() -> {
            if (stopped) return;
            if (error != null || !(data instanceof JSONObject)) {
                if (error != null && (error.status==0 || error.status>=500)
                        && android.os.SystemClock.elapsedRealtime()-lastSuccess < 12000) {
                    main.postDelayed(() -> send(packet),1200);
                    return;
                }
                fail(error != null && "MODE_MISMATCH".equals(error.code)
                        ? "Hãy chọn đúng kiểu gọi thoại hoặc video đang diễn ra"
                        : "Không thể tham gia. Kiểm tra kết nối và giới hạn 4 người.");
                return;
            }
            joined = true;
            lastSuccess = android.os.SystemClock.elapsedRealtime();
            web.evaluateJavascript("receive(" + data + ")", null);
            main.postDelayed(this::poll,1100);
        }));
    }
    private void fail(String message) {
        Toast.makeText(this,message,Toast.LENGTH_LONG).show();
        finish();
    }
    @Override protected void onStop() {
        super.onStop();
        if (web != null) { shutdown(); finish(); }
    }
    private void shutdown() {
        if (stopped) return;
        stopped = true;
        main.removeCallbacksAndMessages(null);
        host.sessionStore().removeCleanup(logout);
        if (web!=null) {
            if (web.getParent() instanceof android.view.ViewGroup)
                ((android.view.ViewGroup) web.getParent()).removeView(web);
            web.destroy();
            if (session.equals(host.sessionStore().sessionId())) try {
                JSONObject leave = new JSONObject().put("action","leave").put("peer",peer).put("video",video)
                        .put("seq",++seq).put("ack",0).put("signals",new JSONArray());
                host.deviceApi().request("POST",path,leave,true,(data,error)->{});
            } catch (JSONException ignored) { }
        }
    }
    @Override protected void onDestroy() { shutdown(); super.onDestroy(); }
}
