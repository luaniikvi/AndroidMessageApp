package com.example.androidmessageapp.feature.chat.ui;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.Looper;
import android.widget.Button;
import android.widget.SeekBar;
import android.widget.TextView;
import com.example.androidmessageapp.R;
import com.example.androidmessageapp.feature.chat.data.Subscription;
import com.example.androidmessageapp.feature.chat.platform.VoiceRecordingRules;
import java.io.File;
import java.io.IOException;
import java.util.HashSet;
import java.util.Set;

/** A single player shared by the draft, visible message rows and pins. */
final class VoicePlayback {
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Set<Runnable> bindings = new HashSet<>();
    private final Runnable tick = this::publish;
    private final AudioManager audio;
    private final AudioAttributes attributes = new AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build();
    private final AudioFocusRequest focus;
    private final Runnable onError;
    private MediaPlayer player;
    private String current;
    private boolean prepared, playing;
    private int position, duration;

    VoicePlayback(Context context, Runnable onError) {
        this.onError = onError;
        audio = context.getSystemService(AudioManager.class);
        focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                .setAudioAttributes(attributes)
                .setOnAudioFocusChangeListener(change -> {
                    if (change < 0 && playing) pause();
                }).build();
    }

    Subscription bind(String id, Button play, VoiceWaveform wave, TextView time, int initialDuration,
            int playLabel) {
        Runnable update = () -> {
            boolean selected = id.equals(current) && prepared;
            boolean active = selected && playing;
            String label = play.getContext().getString(active ? R.string.chat_voice_pause : playLabel);
            if (!label.equals(play.getContentDescription())) {
                play.setCompoundDrawablesRelativeWithIntrinsicBounds(
                        active ? R.drawable.chat_voice_pause : R.drawable.chat_voice_play, 0, 0, 0);
                play.setContentDescription(label);
            }
            wave.setEnabled(selected);
            wave.setMax(selected ? duration : Math.max(1, initialDuration));
            if (!wave.isPressed()) wave.setProgress(selected ? position : 0);
            int ms = selected ? (position > 0 ? position : duration) : initialDuration;
            String elapsed = ms > 0 || selected ? VoiceRecordingRules.formatElapsed(ms) : "";
            if (!elapsed.contentEquals(time.getText())) time.setText(elapsed);
        };
        bindings.add(update);
        wave.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (fromUser && prepared && id.equals(current)) {
                    position = progress;
                    player.seekTo(progress);
                    time.setText(VoiceRecordingRules.formatElapsed(progress));
                }
            }
            @Override public void onStartTrackingTouch(SeekBar bar) { }
            @Override public void onStopTrackingTouch(SeekBar bar) { }
        });
        update.run();
        return () -> {
            bindings.remove(update);
            wave.setOnSeekBarChangeListener(null);
        };
    }

    void toggle(String id, File file) {
        if (id.equals(current)) {
            if (!prepared) return;
            if (playing) pause();
            else start();
            return;
        }
        release();
        current = id;
        MediaPlayer value = new MediaPlayer();
        player = value;
        value.setAudioAttributes(attributes);
        value.setOnPreparedListener(mp -> {
            if (mp != player) return;
            prepared = true;
            duration = Math.max(1, mp.getDuration());
            start();
        });
        value.setOnCompletionListener(mp -> {
            if (mp != player) return;
            playing = false;
            position = 0;
            abandonFocus();
            publish();
        });
        value.setOnErrorListener((mp, what, extra) -> {
            if (mp == player) fail();
            return true;
        });
        try {
            value.setDataSource(file.getAbsolutePath());
            value.prepareAsync();
        } catch (IOException | RuntimeException failure) {
            fail();
        }
    }

    private void start() {
        if (audio != null && audio.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            fail();
            return;
        }
        try {
            player.start();
            playing = true;
            publish();
        } catch (IllegalStateException error) {
            fail();
        }
    }

    private void pause() {
        try {
            player.pause();
            playing = false;
            abandonFocus();
            publish();
        } catch (IllegalStateException error) {
            fail();
        }
    }

    private void publish() {
        main.removeCallbacks(tick);
        if (playing) {
            position = player.getCurrentPosition();
            main.postDelayed(tick, 100);
        }
        for (Runnable update : bindings) update.run();
    }

    private void abandonFocus() {
        if (audio != null) audio.abandonAudioFocusRequest(focus);
    }

    private void fail() {
        release();
        onError.run();
    }

    void release() {
        if (player == null) return;
        player.release();
        player = null;
        prepared = playing = false;
        current = null;
        position = duration = 0;
        abandonFocus();
        publish();
    }
}
