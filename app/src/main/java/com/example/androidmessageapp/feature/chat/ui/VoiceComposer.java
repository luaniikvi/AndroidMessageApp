package com.example.androidmessageapp.feature.chat.ui;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.pm.PackageManager;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.Button;
import android.widget.TextView;
import androidx.activity.ComponentActivity;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import com.example.androidmessageapp.R;
import com.example.androidmessageapp.feature.chat.data.Subscription;
import com.example.androidmessageapp.feature.chat.platform.VoiceEnvelope;
import com.example.androidmessageapp.feature.chat.platform.VoiceRecorder;
import com.example.androidmessageapp.feature.chat.platform.VoiceRecordingRules;
import java.io.File;
import java.util.function.IntConsumer;

/** A tap leaves the recorder open. A held pointer owns the recording until release or lock. */
final class VoiceComposer implements VoiceRecorder.Listener {
    interface Host {
        boolean canRecord();
        void onRecordingChanged();
        void send(File file, String name);
    }

    private final Context context;
    private final Host host;
    private final VoicePlayback playback;
    private final IntConsumer notice;
    private final View controls;
    private final Button mic, toggle, preview;
    private final TextView time, status;
    private final VoiceWaveform wave;
    private final ActivityResultLauncher<String> permission;
    private VoiceRecorder recorder;
    private VoiceEnvelope envelope;
    private Subscription previewBinding = Subscription.NONE;
    private float downX, downY;
    private boolean holding;
    private boolean closed;

    @SuppressLint("ClickableViewAccessibility")
    VoiceComposer(View root, VoicePlayback playback, IntConsumer notice, Host host) {
        context = root.getContext();
        this.host = host;
        this.playback = playback;
        this.notice = notice;
        controls = root.findViewById(R.id.chat_recording);
        mic = root.findViewById(R.id.chat_voice_record);
        toggle = root.findViewById(R.id.chat_voice_toggle);
        preview = root.findViewById(R.id.chat_voice_preview);
        wave = root.findViewById(R.id.chat_voice_wave);
        time = root.findViewById(R.id.chat_voice_time);
        status = root.findViewById(R.id.chat_voice_status);
        Context owner = context;
        while (owner instanceof ContextWrapper && !(owner instanceof ComponentActivity)) {
            owner = ((ContextWrapper) owner).getBaseContext();
        }
        permission = owner instanceof ComponentActivity
                ? ((ComponentActivity) owner).getActivityResultRegistry().register(
                        "chat-record-" + java.util.UUID.randomUUID(),
                        new ActivityResultContracts.RequestPermission(), granted -> {
                            if (closed || !host.canRecord()) return;
                            if (granted) begin(false);
                            else notice.accept(R.string.chat_voice_permission_denied);
                        }) : null;
        mic.setOnClickListener(v -> {
            if (closed) return;
            if (holding) lock();
            else if (allowed()) begin(false);
            else if (permission != null) permission.launch(Manifest.permission.RECORD_AUDIO);
            else notice.accept(R.string.chat_voice_permission_denied);
        });
        mic.setOnTouchListener(this::touch);
        toggle.setOnClickListener(v -> {
            if (!active() || holding) return;
            if (recorder.isRecording()) pause();
            else resume();
        });
        preview.setOnClickListener(v -> {
            if (active() && !recorder.isRecording()) playback.toggle("draft", recorder.draft());
        });
        root.findViewById(R.id.chat_voice_cancel).setOnClickListener(v -> cancel());
        root.findViewById(R.id.chat_voice_stop).setOnClickListener(v -> send());
    }

    private boolean allowed() {
        return context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
    }

    boolean active() { return recorder != null; }

    private boolean touch(View view, MotionEvent event) {
        // Leave the entire gesture to Button when a click must open the permission dialog.
        if (!holding && !allowed()) return false;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = event.getRawX();
                downY = event.getRawY();
                begin(true);
                break;
            case MotionEvent.ACTION_MOVE:
                if (!holding) break;
                float threshold = 64 * view.getResources().getDisplayMetrics().density;
                if (downX - event.getRawX() >= threshold) cancel();
                else if (downY - event.getRawY() >= threshold) lock();
                break;
            case MotionEvent.ACTION_UP:
                if (!holding) break;
                if (event.getEventTime() - event.getDownTime() < ViewConfiguration.getLongPressTimeout()) {
                    view.performClick();
                } else send();
                break;
            case MotionEvent.ACTION_CANCEL:
            case MotionEvent.ACTION_POINTER_DOWN:
                if (holding) cancel();
                break;
        }
        return true;
    }

    private void begin(boolean hold) {
        if (closed || active() || !host.canRecord()) return;
        playback.release();
        envelope = new VoiceEnvelope();
        recorder = new VoiceRecorder(context.getCacheDir(), this);
        holding = hold;
        if (hold && mic.getParent() != null) mic.getParent().requestDisallowInterceptTouchEvent(true);
        controls.setVisibility(View.VISIBLE);
        status.setVisibility(View.GONE);
        host.onRecordingChanged();
        resume();
        if (holding) mic.postDelayed(showHint, ViewConfiguration.getLongPressTimeout());
    }

    private final Runnable showHint = this::showHoldHint;

    private void showHoldHint() {
        if (!holding) return;
        status.setText(R.string.chat_voice_hold);
        status.setVisibility(View.VISIBLE);
        controls.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
    }

    private void lock() {
        holding = false;
        mic.removeCallbacks(showHint);
        status.setVisibility(View.GONE);
    }

    private void resume() {
        previewBinding.close();
        playback.release();
        if (!recorder.start()) {
            if (recorder.draft().length() > 0) showPreview();
            else cancel();
            notice.accept(R.string.chat_voice_failed);
            return;
        }
        toggle.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.chat_voice_pause, 0, 0, 0);
        toggle.setContentDescription(context.getString(R.string.chat_voice_pause_recording));
        toggle.setVisibility(View.VISIBLE);
        preview.setVisibility(View.GONE);
        wave.setEnabled(false);
        wave.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        wave.setProgress(0);
        wave.setBars(envelope.bars(true));
        time.setText(VoiceRecordingRules.formatElapsed(recorder.elapsedMs()));
    }

    private boolean finishSegment() {
        lock();
        if (recorder.pause()) return true;
        if (recorder.draft().length() > 0) showPreview();
        else cancel();
        notice.accept(R.string.chat_voice_short);
        return false;
    }

    private void pause() {
        if (finishSegment()) showPreview();
    }

    private void showPreview() {
        toggle.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.social_ic_mic, 0, 0, 0);
        toggle.setContentDescription(context.getString(R.string.chat_voice_resume));
        toggle.setVisibility(VoiceRecordingRules.isRecordingTooLong(recorder.elapsedMs()) ? View.GONE : View.VISIBLE);
        preview.setVisibility(View.VISIBLE);
        wave.setBars(envelope.bars(false));
        wave.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        previewBinding = playback.bind("draft", preview, wave, time, (int) recorder.elapsedMs(),
                R.string.chat_voice_preview);
    }

    @Override public void onTick(long elapsedMs, int amplitude) {
        envelope.add(amplitude);
        wave.setBars(envelope.bars(true));
        String elapsed = VoiceRecordingRules.formatElapsed(elapsedMs);
        if (!elapsed.contentEquals(time.getText())) time.setText(elapsed);
    }

    @Override public void onLimitReached() {
        pause();
        if (active() && VoiceRecordingRules.isRecordingTooLong(recorder.elapsedMs())) {
            notice.accept(R.string.chat_voice_limit);
        }
    }

    @Override public void onFailure() {
        cancel();
        notice.accept(R.string.chat_voice_failed);
    }

    private void send() {
        if (!active() || !finishSegment()) return;
        File file = recorder.draft();
        if (!VoiceRecordingRules.isValidRecordingSize(file.length())) {
            cancel();
            notice.accept(R.string.chat_voice_too_large);
            return;
        }
        String name = envelope.uploadName(file.getName(), recorder.elapsedMs());
        reset();
        host.send(file, name);
    }

    private void reset() {
        lock();
        previewBinding.close();
        previewBinding = Subscription.NONE;
        playback.release();
        recorder = null;
        controls.setVisibility(View.GONE);
        host.onRecordingChanged();
    }

    void cancel() {
        if (!active()) return;
        recorder.cancel();
        reset();
    }

    @SuppressLint("ClickableViewAccessibility")
    void close() {
        closed = true;
        cancel();
        if (permission != null) permission.unregister();
        mic.setOnClickListener(null);
        mic.setOnTouchListener(null);
    }
}
