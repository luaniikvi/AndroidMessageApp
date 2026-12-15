package com.example.androidmessageapp.feature.chat.platform;

import android.media.MediaRecorder;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import java.io.File;
import java.io.IOException;
import java.util.UUID;

/** Owns one private AAC_ADTS recording and a bounded tick that enforces duration/size limits. */
public final class VoiceRecorder {
    public interface Listener {
        void onTick(long elapsedMs, long bytes);
        void onLimitReached();
        void onFailure();
    }

    private static final int SAMPLE_RATE = 44_100;
    private static final int BIT_RATE = 64_000;

    private final File directory;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable tick = this::onTick;
    private MediaRecorder recorder;
    private File output;
    private long startedAt;
    private boolean recording;
    private Listener listener;

    public VoiceRecorder(File cacheDirectory) {
        directory = new File(cacheDirectory, "voice");
    }

    public synchronized boolean isRecording() {
        return recording;
    }

    public void start(Listener listener) {
        if (recording) throw new IllegalStateException("Already recording");
        this.listener = listener;
        if (!directory.isDirectory() && !directory.mkdirs()) {
            throw new IllegalStateException("Private storage unavailable");
        }
        File file = new File(directory, VoiceRecordingRules.fileName(UUID.randomUUID().toString()));
        MediaRecorder value = new MediaRecorder();
        try {
            value.setAudioSource(MediaRecorder.AudioSource.MIC);
            value.setOutputFormat(MediaRecorder.OutputFormat.AAC_ADTS);
            value.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            value.setAudioChannels(1);
            value.setAudioSamplingRate(SAMPLE_RATE);
            value.setAudioEncodingBitRate(BIT_RATE);
            value.setOutputFile(file.getAbsolutePath());
            value.prepare();
            value.start();
        } catch (IOException | RuntimeException failure) {
            value.release();
            file.delete();
            throw new IllegalStateException("Recording unavailable", failure);
        }
        synchronized (this) {
            recorder = value;
            output = file;
            startedAt = SystemClock.elapsedRealtime();
            recording = true;
        }
        main.postDelayed(tick, VoiceRecordingRules.TICK_MS);
    }

    /** Stops and returns the private file, or null if nothing usable was recorded. */
    public File stop() {
        MediaRecorder value;
        File file;
        synchronized (this) {
            if (!recording) return null;
            recording = false;
            value = recorder;
            recorder = null;
            file = output;
        }
        main.removeCallbacks(tick);
        boolean complete = false;
        try {
            value.stop();
            complete = true;
        } catch (RuntimeException tooShort) {
            complete = false;
        } finally {
            value.release();
        }
        if (!complete || file == null || file.length() <= 0) {
            if (file != null) file.delete();
            synchronized (this) { output = null; }
            return null;
        }
        return file;
    }

    public void cancel() {
        File file = stop();
        if (file != null) file.delete();
    }

    private void onTick() {
        long elapsed;
        long bytes;
        File file;
        Listener value;
        synchronized (this) {
            if (!recording) return;
            elapsed = SystemClock.elapsedRealtime() - startedAt;
            file = output;
            value = listener;
        }
        bytes = file == null ? 0 : file.length();
        if (VoiceRecordingRules.isRecordingTooLong(elapsed)
                || VoiceRecordingRules.isRecordingTooLarge(bytes)) {
            if (value != null) value.onLimitReached();
            return;
        }
        if (value != null) value.onTick(elapsed, bytes);
        main.postDelayed(tick, VoiceRecordingRules.TICK_MS);
    }
}