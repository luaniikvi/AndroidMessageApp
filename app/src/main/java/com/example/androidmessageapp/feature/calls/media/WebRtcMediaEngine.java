package com.example.androidmessageapp.feature.calls.media;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.MediaRecorder;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import androidx.core.content.ContextCompat;
import com.example.androidmessageapp.BuildConfig;
import com.example.androidmessageapp.data.social.Json;
import org.json.*;
import org.webrtc.*;
import org.webrtc.audio.AudioProcessingOptions;
import org.webrtc.audio.AudioProcessingComponentOptions;
import org.webrtc.audio.AudioProcessingMode;
import org.webrtc.audio.JavaAudioDeviceModule;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/** Serial signaling/media operations; Activity renderers are attached separately from capture. */
public final class WebRtcMediaEngine implements MediaEngine {
    private final Context context;
    private final AudioManager audio;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService serial = Executors.newSingleThreadExecutor();
    private final AtomicBoolean closed = new AtomicBoolean();
    private Listener listener;
    private PeerConnectionFactory factory;
    private PeerConnection peer;
    private EglBase egl;
    private AudioSource audioSource;
    private AudioTrack audioTrack;
    private VideoSource videoSource;
    private VideoTrack localTrack, remoteTrack;
    private CameraVideoCapturer capturer;
    private SurfaceTextureHelper texture;
    private SurfaceViewRenderer localRenderer, remoteRenderer;
    private boolean renderersInitialized, remoteSet;
    private volatile long descriptionGeneration;
    private int oldMode;
    private boolean oldSpeaker;
    private boolean audioConfigured;
    private AudioFocusRequest audioFocus;
    private final Runnable audioCheck = this::checkAudio;
    private final List<IceCandidate> bufferedIce = new ArrayList<>();
    private final boolean diagnostics, relayOnly;
    public WebRtcMediaEngine(Context context) {
        this(context, false, false);
    }
    private WebRtcMediaEngine(Context context, boolean diagnostics, boolean relayOnly) {
        this.context = context.getApplicationContext(); audio = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
        this.diagnostics = diagnostics; this.relayOnly = relayOnly;
    }
    /** Debug harness only; release builds refuse diagnostics. */
    public static WebRtcMediaEngine forDiagnostics(Context context, boolean relayOnly) {
        Context app = context.getApplicationContext();
        if (app == null || (app.getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) == 0) throw new IllegalArgumentException("Media diagnostics require a debuggable app");
        return new WebRtcMediaEngine(app, true, relayOnly);
    }
    private void post(Runnable task) { if (!closed.get()) { try { serial.execute(() -> { if (!closed.get()) { try { task.run(); } catch (RuntimeException e) { emit(() -> listener.failed()); } } }); } catch (java.util.concurrent.RejectedExecutionException ignored) { } } }
    private void emit(Runnable task) { main.post(() -> { if (!closed.get() && listener != null) task.run(); }); }
    @Override public void prepare(JSONObject config, boolean video, Listener listener) {
        this.listener = listener;
        post(() -> {
            if (peer != null) return;
            if (ContextCompat.checkSelfPermission(context, android.Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED
                    || (video && ContextCompat.checkSelfPermission(context, android.Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED)) { emit(listener::failed); return; }
            List<PeerConnection.IceServer> servers;
            try {
                servers = iceServers(config);
            } catch (Exception e) { emit(listener::failed); return; }
            PeerConnectionFactory.initialize(PeerConnectionFactory.InitializationOptions.builder(context).createInitializationOptions());
            egl = EglBase.create();
            // Avoid stacking vendor voice processing on WebRTC's echo and noise filters.
            JavaAudioDeviceModule devices = JavaAudioDeviceModule.builder(context)
                    .setAudioSource(MediaRecorder.AudioSource.MIC)
                    .setUseHardwareAcousticEchoCanceler(false)
                    .setUseHardwareNoiseSuppressor(false)
                    .createAudioDeviceModule();
            try {
                factory = PeerConnectionFactory.builder().setAudioDeviceModule(devices)
                        .setVideoEncoderFactory(new DefaultVideoEncoderFactory(egl.getEglBaseContext(), true, true))
                        .setVideoDecoderFactory(new DefaultVideoDecoderFactory(egl.getEglBaseContext())).createPeerConnectionFactory();
            } finally {
                devices.release();
            }
            PeerConnection.RTCConfiguration rtc = configuration(servers);
            peer = factory.createPeerConnection(rtc, new PeerConnection.Observer() {
                public void onSignalingChange(PeerConnection.SignalingState state) { }
                public void onIceConnectionChange(PeerConnection.IceConnectionState state) {
                    if (state == PeerConnection.IceConnectionState.CONNECTED || state == PeerConnection.IceConnectionState.COMPLETED) emit(() -> {
                        listener.connected();
                        if (BuildConfig.DEBUG && !closed.get()) {
                            main.removeCallbacks(audioCheck);
                            main.postDelayed(audioCheck, 3000);
                            main.postDelayed(audioCheck, 10000);
                        }
                    });
                    else if (state == PeerConnection.IceConnectionState.DISCONNECTED) emit(listener::disconnected);
                    else if (state == PeerConnection.IceConnectionState.FAILED) emit(listener::failed);
                }
                public void onIceConnectionReceivingChange(boolean receiving) { }
                public void onIceGatheringChange(PeerConnection.IceGatheringState state) { }
                public void onIceCandidate(IceCandidate ice) { emit(() -> listener.candidate(Json.object("candidate", ice.sdp, "sdpMid", ice.sdpMid, "sdpMLineIndex", ice.sdpMLineIndex))); }
                public void onIceCandidatesRemoved(IceCandidate[] candidates) { }
                public void onAddStream(MediaStream stream) { }
                public void onRemoveStream(MediaStream stream) { }
                public void onDataChannel(DataChannel channel) { channel.close(); }
                public void onRenegotiationNeeded() { }
                public void onAddTrack(RtpReceiver receiver, MediaStream[] streams) {
                    MediaStreamTrack received = receiver.track();
                    if (received instanceof AudioTrack) {
                        // The receiver owns this track. Playout is independent of video surfaces.
                        received.setEnabled(true);
                        ((AudioTrack) received).setVolume(1.0);
                    } else if (received instanceof VideoTrack) {
                        VideoTrack track = (VideoTrack) received;
                        main.post(() -> { if (closed.get()) return; if (remoteTrack != null && remoteRenderer != null) remoteTrack.removeSink(remoteRenderer); remoteTrack = track; bindRenderers(); });
                    }
                }
                public void onTrack(RtpTransceiver transceiver) { onAddTrack(transceiver.getReceiver(), new MediaStream[0]); }
            });
            if (peer == null) { emit(listener::failed); return; }
            audioFocus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
                    .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                    .setOnAudioFocusChangeListener(change -> { if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) emit(listener::failed); }, main).build();
            if (audio.requestAudioFocus(audioFocus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) { emit(listener::failed); return; }
            oldMode = audio.getMode(); oldSpeaker = audio.isSpeakerphoneOn(); audio.setMode(AudioManager.MODE_IN_COMMUNICATION); audioConfigured = true;
            peer.setAudioPlayout(true);
            peer.setAudioRecording(true);
            audioSource = factory.createAudioSource(new MediaConstraints());
            audioTrack = factory.createAudioTrack("call_audio", audioSource);
            // Match the disabled vendor effects above even on OEMs that prefer platform DSP.
            AudioProcessingComponentOptions software = new AudioProcessingComponentOptions(true, AudioProcessingMode.SOFTWARE);
            audioTrack.setAudioProcessingOptions(new AudioProcessingOptions(software, software, software, software));
            audioTrack.setEnabled(true);
            peer.addTrack(audioTrack, Collections.singletonList("call_stream"));
            if (video) {
                CameraEnumerator enumerator = new Camera2Enumerator(context);
                String[] names = enumerator.getDeviceNames();
                String device = null; for (String name : names) if (enumerator.isFrontFacing(name)) { device = name; break; }
                if (device == null && names.length > 0) device = names[0];
                if (device == null) { emit(listener::failed); return; }
                capturer = enumerator.createCapturer(device, null);
                if (capturer == null) { emit(listener::failed); return; }
                videoSource = factory.createVideoSource(false); texture = SurfaceTextureHelper.create("CallCamera", egl.getEglBaseContext());
                capturer.initialize(texture, context, videoSource.getCapturerObserver()); startCamera();
                localTrack = factory.createVideoTrack("call_video", videoSource); peer.addTrack(localTrack, Collections.singletonList("call_stream"));
            }
            main.post(this::bindRenderers); emit(listener::ready);
        });
    }
    private final VideoQuality quality = new VideoQuality();
    private final Runnable videoCheck = this::checkVideo;
    private void startCamera() {
        VideoQuality.Level level = quality.level;
        capturer.startCapture(level.width, level.height, level.fps);
        main.removeCallbacks(videoCheck);
        main.postDelayed(videoCheck, 2000);
    }
    private void checkVideo() {
        if (closed.get()) return;
        main.postDelayed(videoCheck, 2000);
        post(() -> {
            try {
                peer.getStats(report -> post(() -> {
                    if (localTrack == null || !localTrack.enabled()) return;
                    VideoQuality.Level before = quality.level;
                    try {
                        VideoQuality.Level next = quality.read(report);
                        if (before != next) capturer.changeCaptureFormat(next.width, next.height, next.fps);
                    } catch (RuntimeException unsupported) { quality.level = before; }
                }));
            } catch (RuntimeException ignored) { /* Keep the current format. */ }
        });
    }

    private void checkAudio() {
        if (!BuildConfig.DEBUG || closed.get()) return;
        try {
            serial.execute(() -> {
                if (closed.get() || peer == null) return;
                try {
                    peer.getStats(report -> {
                        if (!closed.get()) android.util.Log.d("CallAudio", CallAudioStats.summary(report));
                    });
                } catch (RuntimeException ignored) { /* Diagnostics must not interrupt a call. */ }
            });
        } catch (java.util.concurrent.RejectedExecutionException ignored) { /* Call closed. */ }
    }
    private List<PeerConnection.IceServer> iceServers(JSONObject config) throws JSONException {
        com.example.androidmessageapp.feature.calls.model.IceConfiguration parsed = new com.example.androidmessageapp.feature.calls.model.IceConfiguration(config, Instant.now());
        List<PeerConnection.IceServer> result = new ArrayList<>();
        for (com.example.androidmessageapp.feature.calls.model.IceConfiguration.Server server : parsed.servers) {
            PeerConnection.IceServer.Builder builder = PeerConnection.IceServer.builder(server.urls);
            if (server.username != null) builder.setUsername(server.username); if (server.credential != null) builder.setPassword(server.credential);
            result.add(builder.createIceServer());
        }
        return result;
    }
    private PeerConnection.RTCConfiguration configuration(List<PeerConnection.IceServer> servers) {
        PeerConnection.RTCConfiguration rtc = new PeerConnection.RTCConfiguration(servers);
        rtc.sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN;
        IceDiagnostics.relayOnly(rtc, diagnostics && relayOnly);
        return rtc;
    }
    @Override public void updateIceConfig(JSONObject config, Runnable updated) { post(() -> {
        if (peer == null) return;
        try {
            PeerConnection.RTCConfiguration rtc = configuration(iceServers(config));
            if (peer.setConfiguration(rtc)) emit(updated); else emit(() -> listener.failed());
        } catch (JSONException e) { emit(() -> listener.failed()); }
    }); }
    /** Debug harness only: returns address-free selected-pair evidence without affecting call lifecycle. */
    public void selectedCandidatePair(Consumer<IceDiagnostics.CandidatePair> result) {
        if (!diagnostics) throw new IllegalStateException();
        Objects.requireNonNull(result);
        if (closed.get()) return;
        try {
            serial.execute(() -> {
                if (closed.get()) return;
                PeerConnection current = peer;
                if (current == null) { deliver(result, IceDiagnostics.CandidatePair.unavailable()); return; }
                try { current.getStats(report -> deliver(result, IceDiagnostics.selectedCandidatePair(report))); }
                catch (RuntimeException e) { deliver(result, IceDiagnostics.CandidatePair.unavailable()); }
            });
        } catch (java.util.concurrent.RejectedExecutionException ignored) { }
    }
    private void deliver(Consumer<IceDiagnostics.CandidatePair> result, IceDiagnostics.CandidatePair pair) {
        main.post(() -> { if (!closed.get()) result.accept(pair); });
    }
    @Override public void offer(boolean restart) { post(() -> {
        if (peer == null) return;
        remoteSet = false; bufferedIce.clear(); long generation = ++descriptionGeneration;
        MediaConstraints constraints = new MediaConstraints(); if (restart) constraints.mandatory.add(new MediaConstraints.KeyValuePair("IceRestart", "true"));
        peer.createOffer(descriptionObserver(generation), constraints);
    }); }
    private SdpObserver descriptionObserver(long generation) {
        return new SdpAdapter() {
            @Override public void onCreateSuccess(SessionDescription sdp) { post(() -> {
                if (generation != descriptionGeneration || peer == null) return;
                peer.setLocalDescription(new SdpAdapter() {
                    @Override public void onSetSuccess() { emit(() -> { if (generation == descriptionGeneration) listener.description(sdp.type.canonicalForm().toUpperCase(Locale.ROOT), sdp.description); }); }
                    @Override public void onSetFailure(String error) { emit(() -> { if (generation == descriptionGeneration) listener.failed(); }); }
                }, sdp);
            }); }
            @Override public void onCreateFailure(String error) { emit(() -> { if (generation == descriptionGeneration) listener.failed(); }); }
        };
    }
    @Override public void remoteDescription(String type, String sdp) { post(() -> {
        if (peer == null) return; remoteSet = false; long generation = ++descriptionGeneration;
        if (type.equals("OFFER")) bufferedIce.clear();
        peer.setRemoteDescription(new SdpAdapter() {
            @Override public void onSetSuccess() { post(() -> {
                if (generation != descriptionGeneration || peer == null) return;
                remoteSet = true; for (IceCandidate ice : bufferedIce) peer.addIceCandidate(ice); bufferedIce.clear();
                if (type.equals("OFFER")) peer.createAnswer(descriptionObserver(generation), new MediaConstraints());
            }); }
            @Override public void onSetFailure(String error) { emit(() -> { if (generation == descriptionGeneration) listener.failed(); }); }
        }, new SessionDescription(type.equals("OFFER") ? SessionDescription.Type.OFFER : SessionDescription.Type.ANSWER, sdp));
    }); }
    @Override public void remoteCandidate(JSONObject candidate) { post(() -> {
        try {
            Object line = candidate.get("sdpMLineIndex");
            IceCandidate ice = new IceCandidate(Json.nullable(candidate, "sdpMid"), line == JSONObject.NULL ? 0 : candidate.getInt("sdpMLineIndex"), Json.text(candidate, "candidate"));
            if (remoteSet && peer != null) peer.addIceCandidate(ice); else if (bufferedIce.size() < 128) bufferedIce.add(ice); else emit(listener::failed);
        } catch (JSONException e) { emit(listener::failed); }
    }); }
    @Override public void microphone(boolean enabled) { post(() -> { if (audioTrack != null) audioTrack.setEnabled(enabled); }); }
    @Override public void camera(boolean enabled) { post(() -> {
        if (localTrack == null || capturer == null) return;
        localTrack.setEnabled(enabled);
        try { if (enabled) startCamera(); else { main.removeCallbacks(videoCheck); capturer.stopCapture(); } }
        catch (InterruptedException e) { Thread.currentThread().interrupt(); emit(listener::failed); }
    }); }
    @Override public void speaker(boolean enabled) { post(() -> {
        if (Build.VERSION.SDK_INT >= 31) {
            if (enabled) { for (AudioDeviceInfo device : audio.getAvailableCommunicationDevices()) if (device.getType() == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER) { audio.setCommunicationDevice(device); break; } }
            else {
                audio.clearCommunicationDevice();
                int[] preferred = { AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_BUILTIN_EARPIECE };
                boolean routed = false;
                for (int type : preferred) { if (routed) break; for (AudioDeviceInfo device : audio.getAvailableCommunicationDevices()) if (device.getType() == type) { routed = audio.setCommunicationDevice(device); if (routed) break; } }
            }
        } else audio.setSpeakerphoneOn(enabled);
    }); }
    @Override public void switchCamera() { post(() -> { if (capturer != null) capturer.switchCamera(new CameraVideoCapturer.CameraSwitchHandler() {
        public void onCameraSwitchDone(boolean front) { main.post(() -> { if (!closed.get() && localRenderer != null && renderersInitialized) localRenderer.setMirror(front); }); }
        public void onCameraSwitchError(String error) { emit(() -> listener.failed()); }
    }); }); }
    @Override public void attach(SurfaceViewRenderer local, SurfaceViewRenderer remote) {
        detach(); localRenderer = local; remoteRenderer = remote; bindRenderers();
    }
    private void bindRenderers() {
        if (closed.get() || egl == null || localRenderer == null || remoteRenderer == null) return;
        if (!renderersInitialized) {
            localRenderer.init(egl.getEglBaseContext(), null); remoteRenderer.init(egl.getEglBaseContext(), null);
            localRenderer.setMirror(true); localRenderer.setZOrderMediaOverlay(true); renderersInitialized = true;
        }
        if (localTrack != null) { localTrack.removeSink(localRenderer); localTrack.addSink(localRenderer); }
        if (remoteTrack != null) { remoteTrack.removeSink(remoteRenderer); remoteTrack.addSink(remoteRenderer); }
    }
    @Override public void detach() {
        if (renderersInitialized) {
            if (localTrack != null) releaseSafely(() -> localTrack.removeSink(localRenderer));
            if (remoteTrack != null) releaseSafely(() -> remoteTrack.removeSink(remoteRenderer));
            releaseSafely(localRenderer::release); releaseSafely(remoteRenderer::release); renderersInitialized = false;
        }
        localRenderer = null; remoteRenderer = null;
    }
    @Override public void close() {
        if (!closed.compareAndSet(false, true)) return;
        main.removeCallbacks(videoCheck);
        main.removeCallbacks(audioCheck);
        detach();
        serial.execute(() -> {
            if (capturer != null) {
                releaseSafely(() -> { try { capturer.stopCapture(); } catch (InterruptedException e) { Thread.currentThread().interrupt(); } });
                releaseSafely(capturer::dispose);
            }
            if (peer != null) { releaseSafely(peer::close); releaseSafely(peer::dispose); }
            if (localTrack != null) releaseSafely(localTrack::dispose);
            if (audioTrack != null) releaseSafely(audioTrack::dispose);
            if (videoSource != null) releaseSafely(videoSource::dispose);
            if (audioSource != null) releaseSafely(audioSource::dispose);
            if (texture != null) releaseSafely(texture::dispose);
            if (factory != null) releaseSafely(factory::dispose);
            if (egl != null) releaseSafely(egl::release);
            if (audioConfigured) {
                releaseSafely(() -> { if (Build.VERSION.SDK_INT >= 31) audio.clearCommunicationDevice(); else audio.setSpeakerphoneOn(oldSpeaker); });
                releaseSafely(() -> audio.setMode(oldMode));
            }
            if (audioFocus != null) releaseSafely(() -> audio.abandonAudioFocusRequest(audioFocus));
            bufferedIce.clear();
            peer = null; capturer = null; localTrack = null; remoteTrack = null; audioTrack = null;
            videoSource = null; audioSource = null; texture = null; factory = null; egl = null; listener = null;
        });
        serial.shutdown();
    }
    /** A failed native release must not skip the remaining camera/audio resources. */
    private static void releaseSafely(Runnable release) { try { release.run(); } catch (RuntimeException ignored) { /* No SDP, device identifiers or native error contents in logs. */ } }
    private static class SdpAdapter implements SdpObserver {
        public void onCreateSuccess(SessionDescription sdp) { } public void onSetSuccess() { }
        public void onCreateFailure(String error) { } public void onSetFailure(String error) { }
    }
}
