package com.example.androidmessageapp.feature.chat.platform;

import android.media.MediaRecorder;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import java.io.File;
import java.io.RandomAccessFile;
import java.io.IOException;
import java.io.FileInputStream;
import java.util.UUID;

/** Main-thread owner of a draft. Each pause closes the mic and finalizes playable ADTS frames. */
public final class VoiceRecorder {
    public interface Listener {
        void onTick(long elapsedMs, int amplitude);
        void onLimitReached();
        void onFailure();
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable tick = this::onTick;
    private final File output;
    private final File part;
    private final Listener listener;
    private MediaRecorder recorder;
    private long startedAt;
    private long recordedMs;

    public VoiceRecorder(File cacheDirectory, Listener listener) {
        this.listener = listener;
        File directory = new File(cacheDirectory, "voice");
        output = new File(directory, VoiceRecordingRules.fileName(UUID.randomUUID().toString()));
        part = new File(directory, output.getName() + ".part");
    }

    public boolean isRecording() { return recorder != null; }
    public long elapsedMs() {
        return recordedMs + (isRecording() ? SystemClock.elapsedRealtime() - startedAt : 0);
    }
    public File draft() { return output; }

    public boolean start() {
        if (isRecording() || VoiceRecordingRules.isRecordingTooLong(recordedMs)) return false;
        File directory = output.getParentFile();
        if (!directory.isDirectory() && !directory.mkdirs()) return false;
        try {
            recorder = new MediaRecorder();
            recorder.setOnErrorListener((source, what, extra) -> {
                if (source == recorder) listener.onFailure();
            });
            recorder.setAudioSource(MediaRecorder.AudioSource.MIC);
            recorder.setOutputFormat(MediaRecorder.OutputFormat.AAC_ADTS);
            recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            recorder.setAudioChannels(1);
            recorder.setAudioSamplingRate(44_100);
            recorder.setAudioEncodingBitRate(64_000);
            recorder.setOutputFile(part.getAbsolutePath());
            recorder.prepare();
            recorder.start();
            startedAt = SystemClock.elapsedRealtime();
            main.postDelayed(tick, VoiceRecordingRules.TICK_MS);
            return true;
        } catch (IOException | RuntimeException failure) {
            release();
            part.delete();
            return false;
        }
    }

    private void release() {
        main.removeCallbacks(tick);
        MediaRecorder value = recorder;
        recorder = null;
        if (value != null) value.release();
    }

    public boolean pause() {
        if (!isRecording()) return output.length() > 0;
        long total = elapsedMs();
        try {
            try {
                recorder.stop();
            } finally {
                release();
            }
            if (part.length() == 0) return false;
            // ADTS is a stream of self-contained frames with no per-file header.
            if (recordedMs == 0) {
                if (!part.renameTo(output)) return false;
            } else {
                try (RandomAccessFile stream = new RandomAccessFile(output, "rw");
                        FileInputStream input = new FileInputStream(part)) {
                    long previousSize = stream.length();
                    stream.seek(previousSize);
                    try {
                        byte[] buffer = new byte[16 * 1024];
                        int read;
                        while ((read = input.read(buffer)) != -1) stream.write(buffer, 0, read);
                    } catch (IOException failure) {
                        stream.setLength(previousSize);
                        throw failure;
                    }
                }
            }
            recordedMs = Math.min(total, VoiceRecordingRules.MAX_DURATION_MS);
            return true;
        } catch (IOException | RuntimeException failure) {
            return false;
        } finally {
            part.delete();
        }
    }

    public void cancel() {
        release();
        part.delete();
        output.delete();
    }

    private void onTick() {
        if (!isRecording()) return;
        long elapsed = elapsedMs();
        if (VoiceRecordingRules.isRecordingTooLong(elapsed)
                || VoiceRecordingRules.isRecordingTooLarge(output.length() + part.length())) {
            listener.onLimitReached();
            return;
        }
        int peak;
        try {
            peak = recorder.getMaxAmplitude();
        } catch (RuntimeException failure) {
            listener.onFailure();
            return;
        }
        listener.onTick(elapsed, peak);
        if (isRecording()) main.postDelayed(tick, VoiceRecordingRules.TICK_MS);
    }
}
