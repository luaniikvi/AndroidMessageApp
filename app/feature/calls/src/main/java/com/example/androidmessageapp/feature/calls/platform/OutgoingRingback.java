package com.example.androidmessageapp.feature.calls.platform;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.Looper;
import com.example.androidmessageapp.feature.calls.R;
import com.example.androidmessageapp.feature.calls.model.Call;
import java.time.Instant;

/** Service-owned, local-only cue. Never sent through WebRTC or tied to a particular Activity. */
final class OutgoingRingback {
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable timeout = this::stop;
    // Some phones mute SIGNALLING with the ringer. The caller's local melody should
    // follow media volume and the selected output, without changing device settings.
    private final AudioAttributes attributes = new AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build();
    private final Context context;
    private final AudioManager audio;
    private AudioFocusRequest focus;
    private MediaPlayer player;
    private String callId;

    OutgoingRingback(Context context) {
        this.context = context;
        audio = context.getSystemService(AudioManager.class);
    }

    void update(Call call, String actorId) {
        long remaining = call == null ? 0 : call.ringbackMillis(actorId, Instant.now());
        if (remaining <= 0) { stop(); return; }
        if (call.id.equals(callId)) return;
        stop();
        try {
            AudioFocusRequest request = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(attributes)
                    .setOnAudioFocusChangeListener(change -> {
                        if (change < 0 && call.id.equals(callId)) stop();
                    }, main).build();
            if (audio.requestAudioFocus(request) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return;
            focus = request;
            player = MediaPlayer.create(context, R.raw.n4_ringback, attributes, AudioManager.AUDIO_SESSION_ID_GENERATE);
            if (player == null) { stop(); return; }
            callId = call.id;
            player.setOnErrorListener((source, what, extra) -> {
                if (source == player) stop();
                return true;
            });
            player.setLooping(true);
            player.start();
            main.postDelayed(timeout, remaining);
        } catch (RuntimeException unavailable) {
            // An unavailable audio route must not prevent dialing or accepting the call.
            stop();
        }
    }

    void stop() {
        main.removeCallbacks(timeout);
        callId = null;
        if (player != null) { player.release(); player = null; }
        if (focus != null) { audio.abandonAudioFocusRequest(focus); focus = null; }
    }
}
