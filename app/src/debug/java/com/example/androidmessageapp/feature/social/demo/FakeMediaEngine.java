package com.example.androidmessageapp.feature.social.demo;

import android.os.Handler;
import android.os.Looper;
import com.example.androidmessageapp.feature.calls.media.MediaEngine;
import org.json.JSONObject;
import org.webrtc.SurfaceViewRenderer;

/** UI simulation only: no PeerConnection, capture, actual SDP relay or actual media. */
public final class FakeMediaEngine implements MediaEngine {
    private final Handler main = new Handler(Looper.getMainLooper());
    private Listener listener;
    public void prepare(JSONObject config, boolean video, Listener listener) { this.listener = listener; main.post(listener::ready); main.postDelayed(listener::connected, 400); }
    public void offer(boolean restart) { listener.description("OFFER", "v=0\r\n"); }
    public void updateIceConfig(JSONObject config, Runnable ready) { main.post(ready); }
    public void remoteDescription(String type, String sdp) { if (type.equals("OFFER")) listener.description("ANSWER", "v=0\r\n"); }
    public void remoteCandidate(JSONObject candidate) { }
    public void microphone(boolean enabled) { }
    public void camera(boolean enabled) { }
    public void speaker(boolean enabled) { }
    public void switchCamera() { }
    public void attach(SurfaceViewRenderer local, SurfaceViewRenderer remote) { }
    public void detach() { }
    public void close() { main.removeCallbacksAndMessages(null); listener = null; }
}
