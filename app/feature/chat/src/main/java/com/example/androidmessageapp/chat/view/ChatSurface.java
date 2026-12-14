package com.example.androidmessageapp.chat.view;

import android.Manifest;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import androidx.activity.ComponentActivity;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.lifecycle.DefaultLifecycleObserver;
import androidx.lifecycle.LifecycleOwner;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.example.androidmessageapp.feature.chat.R;
import com.example.androidmessageapp.chat.data.AttachmentCoordinator;
import com.example.androidmessageapp.chat.data.AttachmentModels;
import com.example.androidmessageapp.chat.data.AttachmentTransfer;
import com.example.androidmessageapp.chat.data.Subscription;
import com.example.androidmessageapp.chat.data.ChatActions;
import com.example.androidmessageapp.chat.data.ChatFeatureApi;
import com.example.androidmessageapp.chat.models.ChatMessage;
import com.example.androidmessageapp.chat.models.ChatSnapshot;
import com.example.androidmessageapp.chat.models.MessageRow;
import com.example.androidmessageapp.chat.voice.VoiceRecorder;
import com.example.androidmessageapp.chat.voice.VoiceRecordingRules;
import java.io.File;
import java.io.FileInputStream;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/** Lifecycle-bound view. It owns view listeners and one visibility lease, never repository data. */
public final class ChatSurface implements DefaultLifecycleObserver, com.example.androidmessageapp.foundation.contracts.ChatSurfaceFactory.ChatSurface {
    private final Context context;
    private final String conversationId;
    private final ChatViewModel model;
    private final ChatSurfaceSession session;
    private final ChatMessageAdapter adapter = new ChatMessageAdapter();
    private final View root;
    private final RecyclerView list;
    private final EditText messageInput, searchInput;
    private final TextView status, replyLabel;
    private final Button send, refresh, search, group, picker, audio, video;
    private final LinearLayoutManager layoutManager;
    private final ChatNavigation navigation;
    private final ChatFeatureApi features;
    private final Button attach, cancelTransfer;
    private final Button pinsButton;
    private final TextView pinStatus;
    private final RecyclerView pinsList;
    private final ChatMessageAdapter pinsAdapter;
    private final Button voiceRecord, voiceStop, voiceCancel, voicePlay;
    private final TextView voiceStatus;
    private final SeekBar voiceSeek;
    private final AudioManager audioManager;
    private final ActivityResultLauncher<String> recordPermission;
    private final Handler main = new Handler(Looper.getMainLooper());
    private VoiceRecorder recorder;
    private AttachmentCoordinator.Operation<AttachmentModels.Metadata> voiceTransfer;
    private MediaPlayer player;
    private AttachmentModels.Metadata playing;
    private AudioFocusRequest focusRequest;
    private final Runnable playbackTick = this::publishPlayback;
    private boolean voiceBusy;
    private boolean seekTracking;
    private final Subscription[] pickerRequest = { Subscription.NONE };
    private String activePickerId;
    private androidx.lifecycle.Observer<ChatViewModel.TransferState> transferObserver;
    private androidx.lifecycle.Observer<ChatViewModel.ActionFailure> actionObserver;
    private String transferNotice;
    private androidx.lifecycle.Observer<ChatSnapshot> observer;
    private LifecycleOwner owner;
    private String replyToMessageId;
    private boolean closed, firstRender = true;

    ChatSurface(Context context, String conversationId, ChatViewModel model,
            ChatSurfaceSession session, ChatNavigation navigation, ChatFeatureApi features) {
        this.context = context;
        this.conversationId = conversationId;
        this.model = model;
        this.session = session;
        this.navigation = navigation;
        this.features = features;
        root = LayoutInflater.from(context).inflate(R.layout.chat_surface, null, false);
        list = root.findViewById(R.id.chat_messages);
        messageInput = root.findViewById(R.id.chat_message_input);
        searchInput = root.findViewById(R.id.chat_search_input);
        status = root.findViewById(R.id.chat_status);
        replyLabel = root.findViewById(R.id.chat_reply_label);
        send = root.findViewById(R.id.chat_send);
        refresh = root.findViewById(R.id.chat_refresh);
        search = root.findViewById(R.id.chat_search);
        group = root.findViewById(R.id.chat_group);
        picker = root.findViewById(R.id.chat_picker);
        audio = root.findViewById(R.id.chat_audio_call);
        video = root.findViewById(R.id.chat_video_call);
        attach = root.findViewById(R.id.chat_attach);
        cancelTransfer = root.findViewById(R.id.chat_cancel_transfer);
        cancelTransfer.setOnClickListener(ignored -> model.cancelTransfer());
        pinsButton = root.findViewById(R.id.chat_pins);
        pinStatus = root.findViewById(R.id.chat_pin_status);
        pinsList = root.findViewById(R.id.chat_pins_list);
        pinsAdapter = new ChatMessageAdapter();
        voiceRecord = root.findViewById(R.id.chat_voice_record);
        voiceStop = root.findViewById(R.id.chat_voice_stop);
        voiceCancel = root.findViewById(R.id.chat_voice_cancel);
        voiceStatus = root.findViewById(R.id.chat_voice_status);
        voicePlay = root.findViewById(R.id.chat_voice_play);
        voiceSeek = root.findViewById(R.id.chat_voice_seek);
        audioManager = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
        ActivityResultLauncher<String> permission = null;
        if (context instanceof ComponentActivity) {
            permission = ((ComponentActivity) context).getActivityResultRegistry().register(
                    "chat-record-" + java.util.UUID.randomUUID(),
                    new ActivityResultContracts.RequestPermission(), granted -> {
                        if (closed) return;
                        if (granted) startRecording();
                        else showVoiceNotice(R.string.chat_voice_permission_denied);
                    });
        }
        recordPermission = permission;
        voiceRecord.setOnClickListener(ignored -> onVoiceRecord());
        voiceStop.setOnClickListener(ignored -> stopVoice(true));
        voiceCancel.setOnClickListener(ignored -> stopVoice(false));
        voicePlay.setOnClickListener(ignored -> togglePlayback());
        voiceSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) { }
            @Override public void onStartTrackingTouch(SeekBar bar) { seekTracking = true; }
            @Override public void onStopTrackingTouch(SeekBar bar) {
                seekTracking = false;
                if (player != null) {
                    try { player.seekTo(bar.getProgress()); } catch (IllegalStateException ignored) { }
                }
            }
        });
        setRecordingControls(false);
        setPlaybackVisible(false);
        attach.setVisibility(features != null && navigation != null ? View.VISIBLE : View.GONE);
        layoutManager = new LinearLayoutManager(context);
        layoutManager.setStackFromEnd(true);
        list.setSaveEnabled(false);
        list.setLayoutManager(layoutManager);
        list.setAdapter(adapter);
        adapter.setSelfUserId(model.conversationScope().userId);
        pinsButton.setOnClickListener(ignored -> {
            if (closed) return;
            boolean showing = pinsList.getVisibility() == View.VISIBLE;
            if (showing) {
                pinsList.setVisibility(View.GONE); pinStatus.setVisibility(View.GONE);
            } else {
                model.pins();
                renderPins(model.snapshot());
            }
        });
        pinsList.setLayoutManager(new LinearLayoutManager(context) {
            @Override public boolean canScrollVertically() { return true; }
        });
        pinsAdapter.setSelfUserId(model.conversationScope().userId);
        pinsAdapter.setActions(new ChatMessageAdapter.Actions() {
            @Override public void retry(MessageRow row) { }
            @Override public void openPoll(ChatMessage message) {
                if (!closed && navigation != null && message.pollId != null) navigation.openPoll(message.pollId);
            }
            @Override public void select(ChatMessage message) {
                if (closed || message.recalled) return;
                replyToMessageId = message.id;
                replyLabel.setText(R.string.chat_replying_to);
                replyLabel.setVisibility(View.VISIBLE);
            }
            @Override public void copy(ChatMessage message) { copyMessage(message); }
            @Override public void messageMenu(View anchor, ChatMessage message) {
                showMessageMenu(anchor, message);
            }
        });
        pinsList.setAdapter(pinsAdapter);
        bindActions();
        list.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                if (dy < 0 && layoutManager.findFirstVisibleItemPosition() <= 1) {
                    ChatSnapshot state = model.snapshot();
                    if (!state.searchQuery.isEmpty()) model.moreSearch();
                    else model.older();
                }
                publishVisibleRows();
            }
        });
        adapter.setActions(new ChatMessageAdapter.Actions() {
            @Override public void retry(MessageRow row) {
                String id = row.pendingRequest != null ? row.pendingRequest.clientMessageId
                        : row.pendingFileRequest == null ? null : row.pendingFileRequest.clientMessageId;
                if (id != null) model.retry(id);
            }
            @Override public void discard(MessageRow row) {
                String id = row.pendingRequest != null ? row.pendingRequest.clientMessageId
                        : row.pendingFileRequest == null ? null : row.pendingFileRequest.clientMessageId;
                if (id != null) model.discard(id);
            }
            @Override public void openPoll(ChatMessage message) {
                if (!closed && navigation != null && message.pollId != null) navigation.openPoll(message.pollId);
            }
            @Override public void select(ChatMessage message) {
                if (closed || message.recalled) return;
                replyToMessageId = message.id;
                replyLabel.setText(R.string.chat_replying_to);
                replyLabel.setVisibility(View.VISIBLE);
                messageInput.requestFocus();
            }
            @Override public void copy(ChatMessage message) { copyMessage(message); }
            @Override public void messageMenu(View anchor, ChatMessage message) {
                showMessageMenu(anchor, message);
            }
        });
    }

    public View view() { return root; }

    void bind(LifecycleOwner lifecycleOwner) {
        if (owner != null) throw new IllegalStateException("Chat surface already bound");
        owner = lifecycleOwner;
        // A newly bound host can receive an older queued LiveData snapshot. Rendering it
        // would overwrite the current repository draft through the text watcher.
        observer = ignored -> render(model.snapshot());
        lifecycleOwner.getLifecycle().addObserver(this);
        model.state().observe(lifecycleOwner, observer);
        transferObserver = ignored -> renderStatus(model.snapshot());
        model.transferState().observe(lifecycleOwner, transferObserver);
        actionObserver = ignored -> renderStatus(model.snapshot());
        model.actionFailure().observe(lifecycleOwner, actionObserver);
    }

    private void bindActions() {
        send.setOnClickListener(ignored -> send());
        messageInput.setOnEditorActionListener((view, action, event) -> {
            if (action == EditorInfo.IME_ACTION_SEND) { send(); return true; }
            return false;
        });
        messageInput.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                if (!closed) {
                    model.draft(s.toString());
                    session.typing(s != null && s.toString().trim().length() > 0);
                }
            }
            @Override public void afterTextChanged(android.text.Editable s) { }
        });
        refresh.setOnClickListener(ignored -> {
            ChatSnapshot state = model.snapshot();
            if (state.searchFailure != null && !state.searchQuery.isEmpty()) {
                model.search(state.searchQuery);
            } else if (state.historyFailure != null && state.searchQuery.isEmpty()) {
                model.refresh();
            } else if (!state.searchQuery.isEmpty()) {
                if (state.searchFailure != null) model.search(state.searchQuery);
                else model.moreSearch();
            } else {
                model.older();
            }
        });
        search.setOnClickListener(ignored -> model.search(searchInput.getText().toString()));
        group.setOnClickListener(ignored -> {
            if (!closed && navigation != null) navigation.openGroup(conversationId);
        });
        audio.setOnClickListener(ignored -> {
            if (!closed && navigation != null) navigation.startCall(conversationId, ChatNavigation.CallMode.AUDIO);
        });
        video.setOnClickListener(ignored -> {
            if (!closed && navigation != null) navigation.startCall(conversationId, ChatNavigation.CallMode.VIDEO);
        });
        picker.setOnClickListener(ignored -> pickConversation());
        attach.setOnClickListener(ignored -> pickAttachment());
        replyLabel.setOnClickListener(ignored -> {
            replyToMessageId = null;
            replyLabel.setText(""); replyLabel.setVisibility(View.GONE);
        });
    }

    private void onVoiceRecord() {
        if (closed || features == null || !model.snapshot().active || recorder != null || voiceBusy) return;
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                == PackageManager.PERMISSION_GRANTED) {
            startRecording();
        } else if (recordPermission != null) {
            recordPermission.launch(Manifest.permission.RECORD_AUDIO);
        } else {
            showVoiceNotice(R.string.chat_voice_permission_denied);
        }
    }

    private void startRecording() {
        if (closed || !model.snapshot().active || recorder != null) return;
        try {
            VoiceRecorder value = new VoiceRecorder(context.getCacheDir());
            value.start(new VoiceRecorder.Listener() {
                @Override public void onTick(long elapsedMs, long bytes) {
                    if (closed || recorder != value) return;
                    voiceStatus.setText(context.getString(R.string.chat_voice_recording,
                            VoiceRecordingRules.formatElapsed(elapsedMs)));
                }
                @Override public void onLimitReached() {
                    if (!closed && recorder == value) stopVoice(true);
                }
                @Override public void onFailure() {
                    if (!closed) { cancelVoice(); showVoiceNotice(R.string.chat_voice_failed); }
                }
            });
            recorder = value;
            setRecordingControls(true);
            voiceStatus.setText(context.getString(R.string.chat_voice_recording, "0:00"));
            voiceStatus.setVisibility(View.VISIBLE);
        } catch (RuntimeException failure) {
            recorder = null;
            setRecordingControls(false);
            showVoiceNotice(R.string.chat_voice_failed);
        }
    }

    private void stopVoice(boolean send) {
        VoiceRecorder value = recorder;
        recorder = null;
        setRecordingControls(false);
        if (value == null) return;
        File file = value.stop();
        if (file == null) {
            if (send) showVoiceNotice(R.string.chat_voice_failed);
            else voiceStatus.setVisibility(View.GONE);
            return;
        }
        if (!send) { file.delete(); voiceStatus.setVisibility(View.GONE); return; }
        uploadVoice(file);
    }

    private void cancelVoice() {
        VoiceRecorder value = recorder;
        recorder = null;
        setRecordingControls(false);
        if (value != null) value.cancel();
    }

    private void uploadVoice(File file) {
        if (closed || features == null || !model.snapshot().active) { file.delete(); return; }
        long size = file.length();
        if (!VoiceRecordingRules.isValidRecordingSize(size)) {
            file.delete();
            showVoiceNotice(R.string.chat_voice_too_large);
            return;
        }
        final String reply = replyToMessageId;
        try {
            AttachmentModels.UploadRequest request = new AttachmentModels.UploadRequest(
                    ChatMessage.Purpose.CHAT, conversationId, file.getName(),
                    VoiceRecordingRules.MIME, size);
            AttachmentTransfer.Source source = () -> new FileInputStream(file);
            AttachmentCoordinator coordinator = new AttachmentCoordinator(features,
                    model.conversationScope(), java.util.concurrent.ForkJoinPool.commonPool(),
                    () -> !closed && model.snapshot().active);
            voiceBusy = true;
            voiceStatus.setText(R.string.chat_voice_uploading);
            voiceStatus.setVisibility(View.VISIBLE);
            setRecordingControls(false);
            voiceTransfer = coordinator.upload(request, source, progress -> main.post(() -> {
                if (closed) return;
                voiceStatus.setText(context.getString(R.string.chat_voice_uploading_progress,
                        progress.total <= 0 ? 0
                                : (int) Math.min(100, progress.bytes * 100 / progress.total)));
            }), new AttachmentCoordinator.Result<AttachmentModels.Metadata>() {
                @Override public void onSuccess(AttachmentModels.Metadata metadata) {
                    main.post(() -> {
                        voiceBusy = false;
                        voiceTransfer = null;
                        file.delete();
                        if (closed || !model.snapshot().active) return;
                        model.sendFile(features, java.util.Collections.singletonList(metadata.id),
                                null, reply);
                        voiceStatus.setVisibility(View.GONE);
                    });
                }
                @Override public void onFailure(
                        com.example.androidmessageapp.chat.data.ChatFailure failure) {
                    main.post(() -> {
                        voiceBusy = false;
                        voiceTransfer = null;
                        file.delete();
                        showVoiceNotice(R.string.chat_voice_failed);
                    });
                }
            });
            voiceTransfer.start();
        } catch (RuntimeException failure) {
            voiceBusy = false;
            voiceTransfer = null;
            file.delete();
            showVoiceNotice(R.string.chat_voice_failed);
        }
    }

    private void setRecordingControls(boolean recording) {
        boolean available = features != null && model.snapshot().active;
        voiceRecord.setVisibility(recording || !available ? View.GONE : View.VISIBLE);
        voiceStop.setVisibility(recording ? View.VISIBLE : View.GONE);
        voiceCancel.setVisibility(recording ? View.VISIBLE : View.GONE);
        voiceRecord.setEnabled(available && !voiceBusy);
    }

    private void setPlaybackVisible(boolean visible) {
        voicePlay.setVisibility(visible ? View.VISIBLE : View.GONE);
        voiceSeek.setVisibility(visible ? View.VISIBLE : View.GONE);
    }

    private void showVoiceNotice(int res) {
        voiceStatus.setText(res);
        voiceStatus.setVisibility(View.VISIBLE);
        main.postDelayed(() -> {
            if (!closed && recorder == null && !voiceBusy
                    && (player == null || !player.isPlaying())) {
                voiceStatus.setVisibility(View.GONE);
            }
        }, 4000);
    }

    private void togglePlayback() {
        File file = model.completedDownload();
        AttachmentModels.Metadata metadata = model.completedDownloadMetadata();
        if (file == null || metadata == null) return;
        if (player != null && playing != null && playing.id.equals(metadata.id)) {
            try {
                if (player.isPlaying()) player.pause();
                else if (requestAudioFocus()) player.start();
            } catch (IllegalStateException ignored) { }
            publishPlayback();
            return;
        }
        releasePlayer();
        MediaPlayer value = new MediaPlayer();
        value.setAudioAttributes(new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());
        value.setOnPreparedListener(mp -> {
            if (closed || mp != player) { mp.release(); return; }
            if (!requestAudioFocus()) { releasePlayer(); return; }
            voiceSeek.setMax(Math.max(1, mp.getDuration()));
            mp.start();
            publishPlayback();
        });
        value.setOnCompletionListener(mp -> {
            if (mp == player) {
                voiceSeek.setProgress(voiceSeek.getMax());
                publishPlayback();
            }
        });
        value.setOnErrorListener((mp, what, extra) -> {
            if (mp == player) {
                releasePlayer();
                showVoiceNotice(R.string.chat_voice_playback_failed);
            }
            return true;
        });
        try {
            value.setDataSource(file.getAbsolutePath());
            player = value;
            playing = metadata;
            value.prepareAsync();
        } catch (Exception failure) {
            value.release();
            player = null;
            playing = null;
            showVoiceNotice(R.string.chat_voice_playback_failed);
        }
    }

    private void publishPlayback() {
        if (closed) return;
        main.removeCallbacks(playbackTick);
        if (player == null) {
            voicePlay.setText(R.string.chat_voice_play);
            return;
        }
        try {
            if (!seekTracking) voiceSeek.setProgress(player.getCurrentPosition());
            boolean active = player.isPlaying();
            voicePlay.setText(active ? R.string.chat_voice_pause : R.string.chat_voice_play);
            if (active) main.postDelayed(playbackTick, 500);
        } catch (IllegalStateException ignored) { }
    }

    private void releasePlayer() {
        main.removeCallbacks(playbackTick);
        if (player != null) {
            try { player.stop(); } catch (RuntimeException ignored) { }
            player.release();
            player = null;
        }
        playing = null;
        voiceSeek.setProgress(0);
        voicePlay.setText(R.string.chat_voice_play);
        abandonAudioFocus();
    }

    private boolean requestAudioFocus() {
        if (audioManager == null) return true;
        AudioAttributes attributes = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build();
        focusRequest = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                .setAudioAttributes(attributes)
                .setOnAudioFocusChangeListener(this::onFocusChange)
                .build();
        return audioManager.requestAudioFocus(focusRequest)
                == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
    }

    private void onFocusChange(int change) {
        if (change == AudioManager.AUDIOFOCUS_LOSS
                || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
            if (player != null) {
                try {
                    if (player.isPlaying()) player.pause();
                } catch (IllegalStateException ignored) { }
                publishPlayback();
            }
        }
    }

    private void abandonAudioFocus() {
        if (audioManager != null && focusRequest != null) {
            audioManager.abandonAudioFocusRequest(focusRequest);
        }
        focusRequest = null;
    }
    private void send() {
        if (closed) return;
        String text = messageInput.getText().toString();
        if (text.trim().isEmpty()) return;
        model.send(text, replyToMessageId);
        session.typing(false);
        replyToMessageId = null;
        replyLabel.setText(""); replyLabel.setVisibility(View.GONE);
        messageInput.setText("");
    }

    private void pickConversation() {
        if (closed || navigation == null) return;
        pickerRequest[0].close();
        String requestId = UUID.randomUUID().toString();
        activePickerId = requestId;
        java.util.concurrent.atomic.AtomicBoolean consumed = new java.util.concurrent.atomic.AtomicBoolean();
        Subscription request = navigation.pickConversation(requestId, selected -> {
            if (consumed.compareAndSet(false, true)) main.post(() -> {
                if (closed || !model.snapshot().active || !requestId.equals(activePickerId)) return;
                activePickerId = null;
                pickerRequest[0].close(); pickerRequest[0] = Subscription.NONE;
                if (!closed && selected != null) navigation.conversationPicked(requestId, selected);
            });
        });
        Subscription checked = request == null ? Subscription.NONE : request;
        if (consumed.get()) checked.close(); else pickerRequest[0] = checked;
    }

    /** Renders the pin list that is independent of the visible history page. Shows loading,
     * empty and failure states so a pin outside the loaded window is still reachable. */
    private void renderPins(ChatSnapshot state) {
        if (closed) return;
        if (!state.pinsLoaded && !state.loadingPins && state.pinsFailure == null
                && (state.pins.isEmpty())) {
            pinsList.setVisibility(View.GONE); pinStatus.setVisibility(View.GONE);
            return;
        }
        List<MessageRow> rows = new ArrayList<>();
        for (ChatMessage message : state.pins) rows.add(MessageRow.sent(message));
        pinsAdapter.submitList(rows);
        if (state.loadingPins) {
            pinStatus.setText(R.string.chat_pins_loading); pinStatus.setVisibility(View.VISIBLE);
        } else if (state.pinsFailure != null) {
            pinStatus.setText(R.string.chat_pins_failed); pinStatus.setVisibility(View.VISIBLE);
        } else if (state.pins.isEmpty()) {
            pinStatus.setText(R.string.chat_pins_empty); pinStatus.setVisibility(View.VISIBLE);
        } else {
            pinStatus.setVisibility(View.GONE);
        }
        pinsList.setVisibility(View.VISIBLE);
    }

    private void render(ChatSnapshot state) {
        if (closed) return;
        if (!state.active) {
            status.setText(R.string.chat_session_ended);
            status.setVisibility(View.VISIBLE);
            send.setEnabled(false); messageInput.setEnabled(false); search.setEnabled(false);
            refresh.setEnabled(false); group.setEnabled(false); picker.setEnabled(false);
            audio.setEnabled(false); video.setEnabled(false); attach.setEnabled(false);
            cancelVoice();
            releasePlayer();
            voiceStatus.setVisibility(View.GONE);
            if (voiceTransfer != null) { voiceTransfer.close(); voiceTransfer = null; }
            voiceBusy = false;
            activePickerId = null;
            pickerRequest[0].close(); pickerRequest[0] = Subscription.NONE;
            // Revocation/logout must remove the old account's rows and draft from the View.
            messageInput.setText(""); searchInput.setText(""); replyLabel.setText("");
            replyLabel.setVisibility(View.GONE); replyToMessageId = null;
            firstRender = true;
            adapter.submitList(Collections.emptyList());
            pinsList.setVisibility(View.GONE); pinStatus.setVisibility(View.GONE);
            pinsAdapter.submitList(Collections.emptyList());
            session.stop();
            return;
        }
        messageInput.setEnabled(true); send.setEnabled(true); search.setEnabled(true);
        group.setEnabled(true); picker.setEnabled(true); audio.setEnabled(true); video.setEnabled(true);
        attach.setEnabled(features != null && navigation != null);
        setRecordingControls(recorder != null);
        if (!messageInput.getText().toString().equals(state.draft)) messageInput.setText(state.draft);
        if (!messageInput.hasFocus()) messageInput.setSelection(messageInput.length());
        List<MessageRow> rows = state.searchQuery.isEmpty() ? state.messages : searchRows(state);
        int first = layoutManager.findFirstVisibleItemPosition();
        int offset = 0;
        String anchor = null;
        View firstView = layoutManager.findViewByPosition(first);
        if (firstView != null && first >= 0 && first < adapter.getCurrentList().size()) {
            anchor = adapter.getCurrentList().get(first).stableKey;
            offset = firstView.getTop();
        }
        String preservedAnchor = anchor;
        int preservedOffset = offset;
        adapter.submitList(rows, () -> {
            if (closed) return;
            if (firstRender && !rows.isEmpty()) {
                int position = model.scrollAnchor == null ? -1 : adapter.positionOf(model.scrollAnchor);
                if (position >= 0) layoutManager.scrollToPositionWithOffset(position, model.scrollOffset);
                else list.scrollToPosition(rows.size() - 1);
            }
            else if (preservedAnchor != null) {
                int position = adapter.positionOf(preservedAnchor);
                if (position >= 0) layoutManager.scrollToPositionWithOffset(position, preservedOffset);
            }
            if (!rows.isEmpty()) firstRender = false;
            publishVisibleRows();
        });
        renderStatus(state);
        if (pinsList.getVisibility() == View.VISIBLE) renderPins(state);
    }

    /** Offline is always retryable; a denied/failed room is retried only when transient. */
    private static boolean retryableSync(com.example.androidmessageapp.chat.data.ChatFailure failure) {
        if (failure == null) return false;
        return "OFFLINE".equals(failure.code) || failure.canRetryAt(java.time.Instant.now());
    }

    private List<MessageRow> searchRows(ChatSnapshot state) {
        List<MessageRow> rows = new ArrayList<>();
        for (ChatMessage message : state.searchResults) rows.add(MessageRow.sent(message));
        return rows;
    }

    private void renderStatus(ChatSnapshot state) {
        ChatViewModel.TransferState upload = model.transferState().getValue();
        cancelTransfer.setVisibility(state.active && upload != null ? View.VISIBLE : View.GONE);
        setPlaybackVisible(false);
        if (!state.active) return;
        // Offline/subscribe failure outranks transfer notices: the room may be silently stale.
        com.example.androidmessageapp.chat.data.ChatFailure sync = session.syncFailure();
        if (sync != null && upload == null) {
            boolean retry = retryableSync(sync);
            status.setText(retry ? R.string.chat_sync_failed_retry : R.string.chat_sync_failed);
            status.setVisibility(View.VISIBLE);
            status.setOnClickListener(retry ? ignored -> { if (!closed) session.retrySync(); } : null);
            return;
        }
        if (upload != null) {
            boolean retry = upload.failure != null
                    && upload.failure.canRetryAt(java.time.Instant.now());
            status.setText(upload.running ? context.getString(model.isDownloading()
                    ? R.string.chat_downloading : R.string.chat_uploading, upload.percent)
                    : context.getString(upload.failure == null ? R.string.chat_downloaded
                            : retry ? R.string.chat_transfer_retry : R.string.chat_transfer_failed));
            status.setVisibility(View.VISIBLE);
            status.setOnClickListener(retry ? ignored -> model.retryTransfer() : null);
            if (!upload.running && upload.failure == null && model.completedDownload() != null) {
                final java.io.File file = model.completedDownload();
                final AttachmentModels.Metadata done = model.completedDownloadMetadata();
                if (done != null && VoiceRecordingRules.MIME.equals(done.mimeType)) {
                    setPlaybackVisible(true);
                    status.setText(player != null && playing != null && playing.id.equals(done.id)
                            && player.isPlaying() ? R.string.chat_voice_pause
                                    : R.string.chat_voice_play);
                    status.setOnClickListener(ignored -> { if (!closed) togglePlayback(); });
                } else if (navigation != null) {
                    status.setText(R.string.chat_open_download);
                    status.setOnClickListener(ignored -> {
                        if (!closed) navigation.openAttachment(file, done);
                    });
                }
            }
        } else if (model.actionFailure().getValue() != null) {
            ChatViewModel.ActionFailure action = model.actionFailure().getValue();
            boolean retry = action.failure.canRetryAt(java.time.Instant.now());
            status.setText(retry ? R.string.chat_action_retry : R.string.chat_action_failed);
            status.setVisibility(View.VISIBLE);
            status.setOnClickListener(retry ? ignored -> model.retryAction() : null);
        } else if (transferNotice != null) {
            status.setText(transferNotice);
            status.setVisibility(View.VISIBLE);
            status.setOnClickListener(null);
        } else if (state.searchFailure != null
                || state.searchQuery.isEmpty() && state.historyFailure != null) {
            status.setOnClickListener(null);
            status.setText(R.string.chat_load_failed);
            status.setVisibility(View.VISIBLE);
            refresh.setVisibility(View.VISIBLE);
        } else if (state.loadingHistory || state.searching || !state.historyLoaded) {
            status.setOnClickListener(null);
            status.setText(R.string.chat_loading);
            status.setVisibility(View.VISIBLE);
            refresh.setVisibility(View.GONE);
        } else {
            status.setOnClickListener(null);
            status.setText(""); status.setVisibility(View.GONE); refresh.setVisibility(View.VISIBLE);
        }
        refresh.setText(state.searchFailure != null
                || state.searchQuery.isEmpty() && state.historyFailure != null
                ? R.string.chat_retry : R.string.chat_load_older);
        boolean searchCanContinue = !state.searchQuery.isEmpty()
                && (!state.searchLoaded || state.searchCursor != null);
        refresh.setVisibility(transferNotice != null ? View.GONE
                : state.searchQuery.isEmpty() || state.searchFailure != null
                || state.searching || searchCanContinue ? View.VISIBLE : View.GONE);
        if (!state.searchQuery.isEmpty() && state.searchFailure == null) {
            refresh.setText(R.string.chat_load_more_search);
        }
        refresh.setEnabled(!state.loadingHistory && !state.searching);
    }

    private void publishVisibleRows() {
        if (closed || session == null) return;
        Collection<String> visibleIds = new ArrayList<>();
        int first = layoutManager.findFirstVisibleItemPosition();
        int last = layoutManager.findLastVisibleItemPosition();
        List<MessageRow> rows = adapter.getCurrentList();
        for (int i = Math.max(0, first); i <= last && i < rows.size(); i++) {
            View child = layoutManager.findViewByPosition(i);
            MessageRow row = rows.get(i);
            if (child != null && child.getVisibility() == View.VISIBLE && row.message != null
                    && child.getBottom() > list.getPaddingTop()
                    && child.getTop() < list.getHeight() - list.getPaddingBottom()) {
                visibleIds.add(row.message.id);
            }
        }
        session.visibleMessages(visibleIds);
    }

    private void copyMessage(ChatMessage message) {
        if (closed || message.recalled || message.text == null) return;
        ClipboardManager clipboard = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard == null) return;
        ClipData clip = ClipData.newPlainText("message", message.text);
        if (Build.VERSION.SDK_INT >= 33) {
            android.os.PersistableBundle extras = clip.getDescription().getExtras();
            if (extras == null) extras = new android.os.PersistableBundle();
            extras.putBoolean(android.content.ClipDescription.EXTRA_IS_SENSITIVE, true);
            clip.getDescription().setExtras(extras);
        }
        clipboard.setPrimaryClip(clip);
        Toast.makeText(context, R.string.chat_copied, Toast.LENGTH_SHORT).show();
    }

    private void showMessageMenu(View anchor, ChatMessage message) {
        if (closed || message.recalled) return;
        android.widget.PopupMenu menu = new android.widget.PopupMenu(context, anchor);
        menu.getMenu().add(R.string.chat_reply).setOnMenuItemClickListener(item -> {
            if (!closed) {
                replyToMessageId = ChatActions.reply(message);
                replyLabel.setText(R.string.chat_replying_to);
                replyLabel.setVisibility(View.VISIBLE);
                messageInput.requestFocus();
            }
            return true;
        });
        if (message.type == ChatMessage.Type.TEXT && message.text != null) {
            menu.getMenu().add(R.string.chat_copy).setOnMenuItemClickListener(item -> {
                copyMessage(message); return true;
            });
        }
        if (features != null) {
            for (ChatMessage.Attachment attachment : message.attachments) {
                menu.getMenu().add(context.getString(R.string.chat_download, attachment.fileName))
                        .setOnMenuItemClickListener(item -> {
                            if (!closed) model.downloadAttachment(context.getApplicationContext().getCacheDir(),
                                    attachment.id, features);
                            return true;
                        });
            }
            if (model.conversationScope().userId.equals(message.senderId)) {
                menu.getMenu().add(R.string.chat_recall).setOnMenuItemClickListener(item -> {
                    runAction(ChatActions.command(ChatActions.Kind.RECALL, message, null, null));
                    return true;
                });
            }
            menu.getMenu().add(message.pinned ? R.string.chat_unpin : R.string.chat_pin)
                    .setOnMenuItemClickListener(item -> {
                        ChatActions.Kind kind = message.pinned ? ChatActions.Kind.UNPIN : ChatActions.Kind.PIN;
                        runAction(ChatActions.command(kind, message, null, null));
                        return true;
                    });
            android.view.SubMenu reactions = menu.getMenu().addSubMenu(R.string.chat_react);
            addReaction(reactions, message, "like", R.string.chat_reaction_like);
            addReaction(reactions, message, "heart", R.string.chat_reaction_heart);
            addReaction(reactions, message, "laugh", R.string.chat_reaction_laugh);
            addReaction(reactions, message, "surprise", R.string.chat_reaction_surprise);
            addReaction(reactions, message, "sad", R.string.chat_reaction_sad);
            addReaction(reactions, message, "angry", R.string.chat_reaction_angry);
            if (message.type != ChatMessage.Type.POLL) {
                menu.getMenu().add(R.string.chat_forward).setOnMenuItemClickListener(item -> {
                    pickForwardTarget(message); return true;
                });
            }
        }
        menu.show();
    }

    private void addReaction(android.view.SubMenu menu, ChatMessage message, String emoji, int label) {
        boolean mine = false;
        for (ChatMessage.ReactionCount reaction : message.reactions) {
            if (emoji.equals(reaction.emoji)) mine = reaction.mine;
        }
        final ChatActions.Kind kind = mine ? ChatActions.Kind.UNREACT : ChatActions.Kind.REACT;
        menu.add(label).setOnMenuItemClickListener(item -> {
            runAction(ChatActions.command(kind, message, null, emoji)); return true;
        });
    }

    private void runAction(ChatActions.Command command) {
        if (closed || features == null) return;
        model.performAction(features, command);
    }

    private void pickForwardTarget(ChatMessage message) {
        if (closed || navigation == null || features == null) return;
        pickerRequest[0].close();
        String requestId = UUID.randomUUID().toString();
        activePickerId = requestId;
        java.util.concurrent.atomic.AtomicBoolean consumed = new java.util.concurrent.atomic.AtomicBoolean();
        Subscription request = navigation.pickConversation(requestId, selected -> {
            if (consumed.compareAndSet(false, true)) main.post(() -> {
                if (closed || !model.snapshot().active || !requestId.equals(activePickerId)) return;
                activePickerId = null;
                pickerRequest[0].close(); pickerRequest[0] = Subscription.NONE;
                if (!closed && selected != null) {
                    ChatActions.Command command = ChatActions.command(ChatActions.Kind.FORWARD,
                            message, selected, null);
                    runAction(command);
                }
            });
        });
        Subscription checked = request == null ? Subscription.NONE : request;
        if (consumed.get()) checked.close(); else pickerRequest[0] = checked;
    }

    private void pickAttachment() {
        if (closed || navigation == null || features == null) return;
        pickerRequest[0].close();
        String requestId = UUID.randomUUID().toString();
        activePickerId = requestId;
        java.util.concurrent.atomic.AtomicBoolean consumed = new java.util.concurrent.atomic.AtomicBoolean();
        Subscription request = navigation.pickAttachment(requestId, uri -> {
            if (consumed.compareAndSet(false, true)) main.post(() -> {
                if (closed || !model.snapshot().active || !requestId.equals(activePickerId)) return;
                activePickerId = null;
                pickerRequest[0].close(); pickerRequest[0] = Subscription.NONE;
                if (!closed && uri != null) uploadAttachment(uri);
            });
        });
        Subscription checked = request == null ? Subscription.NONE : request;
        if (consumed.get()) checked.close(); else pickerRequest[0] = checked;
    }

    private void uploadAttachment(Uri uri) {
        if (closed || features == null || !model.snapshot().active) return;
        model.uploadAttachment(context.getApplicationContext().getContentResolver(), uri, features,
                conversationId, messageInput.getText().toString(), replyToMessageId);
    }

    @Override public void onStart(@NonNull LifecycleOwner owner) {
        if (closed) return;
        session.start();
        ChatSnapshot state = model.snapshot();
        if (state.active && !state.historyLoaded && !state.loadingHistory) model.refresh();
        publishVisibleRows();
    }

    @Override public void onStop(@NonNull LifecycleOwner owner) {
        cancelVoice();
        releasePlayer();
        session.stop();
    }

    @Override public void onDestroy(@NonNull LifecycleOwner owner) { close(); }

    @Override public void close() {
        if (closed) return;
        int first = layoutManager.findFirstVisibleItemPosition();
        View row = layoutManager.findViewByPosition(first);
        if (row != null && first >= 0 && first < adapter.getItemCount()) {
            model.scrollAnchor = adapter.getCurrentList().get(first).stableKey;
            model.scrollOffset = row.getTop() - list.getPaddingTop();
        }
        if (recordPermission != null) recordPermission.unregister();
        closed = true;
        if (voiceTransfer != null) { voiceTransfer.close(); voiceTransfer = null; }
        cancelVoice();
        releasePlayer();
        voiceBusy = false;
        pickerRequest[0].close(); pickerRequest[0] = Subscription.NONE;
        activePickerId = null;
        if (owner != null) {
            model.state().removeObserver(observer);
            model.transferState().removeObserver(transferObserver);
            model.actionFailure().removeObserver(actionObserver);
            owner.getLifecycle().removeObserver(this);
            owner = null;
        }
        session.close();
        list.setAdapter(null);
        send.setOnClickListener(null); refresh.setOnClickListener(null); search.setOnClickListener(null);
        group.setOnClickListener(null); picker.setOnClickListener(null); attach.setOnClickListener(null);
        audio.setOnClickListener(null); video.setOnClickListener(null);
        messageInput.setOnEditorActionListener(null);
        status.setOnClickListener(null);
        cancelTransfer.setOnClickListener(null);
        voiceRecord.setOnClickListener(null); voiceStop.setOnClickListener(null);
        voiceCancel.setOnClickListener(null); voicePlay.setOnClickListener(null);
        voiceSeek.setOnSeekBarChangeListener(null);
        if (root.getParent() instanceof ViewGroup) ((ViewGroup) root.getParent()).removeView(root);
    }
}
