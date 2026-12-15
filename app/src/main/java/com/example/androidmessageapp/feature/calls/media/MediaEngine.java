package com.example.androidmessageapp.feature.calls.media;

import org.json.JSONObject;
import org.webrtc.SurfaceViewRenderer;

/** Only feature/calls implementations may create a PeerConnection. */
public interface MediaEngine extends AutoCloseable {
    /** Local camera only. No microphone, peer connection or outgoing tracks before acceptance. */
    default void preview(Runnable failed) { }
    void prepare(JSONObject iceConfig, boolean video, Listener listener);
    void updateIceConfig(JSONObject iceConfig, Runnable ready);
    void offer(boolean iceRestart);
    void remoteDescription(String type, String sdp);
    void remoteCandidate(JSONObject candidate);
    void microphone(boolean enabled);
    void camera(boolean enabled);
    void speaker(boolean enabled);
    void switchCamera();
    void attach(SurfaceViewRenderer local, SurfaceViewRenderer remote);
    void detach();
    @Override void close();
    interface Listener {
        void ready();
        void remoteVideoReady();
        void description(String type, String sdp);
        void candidate(JSONObject candidate);
        void connected();
        void disconnected();
        void failed();
    }
    interface Factory { MediaEngine create(); }
}
