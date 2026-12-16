package com.example.androidmessageapp.feature.chat.ui;

import android.Manifest;
import android.animation.ValueAnimator;
import android.view.inputmethod.InputMethodManager;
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
import com.example.androidmessageapp.R;
import com.example.androidmessageapp.feature.chat.data.AttachmentCoordinator;
import com.example.androidmessageapp.feature.chat.data.AttachmentModels;
import com.example.androidmessageapp.feature.chat.data.AttachmentTransfer;
import com.example.androidmessageapp.feature.chat.data.Subscription;
import com.example.androidmessageapp.feature.chat.data.ChatActions;
import com.example.androidmessageapp.feature.chat.data.ChatFeatureApi;
import com.example.androidmessageapp.feature.chat.model.ChatMessage;
import com.example.androidmessageapp.feature.chat.model.ChatSnapshot;
import com.example.androidmessageapp.feature.chat.model.MessageRow;
import com.example.androidmessageapp.feature.chat.platform.VoiceRecorder;
import com.example.androidmessageapp.feature.chat.platform.VoiceRecordingRules;
import java.io.File;
import java.io.FileInputStream;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/** Lifecycle-bound view. It owns view listeners and one visibility lease, never repository data. */
public final class ChatSurface implements DefaultLifecycleObserver, com.example.androidmessageapp.core.contracts.ChatSurfaceFactory.ChatSurface {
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
    private final View tools, latest;
    private final TextView empty;
    private boolean applyingDraft;
    private boolean compact;
    private boolean syncNotice;
    private ChatActionSheet actionSheet;
    private String displayedQuery = "";
    private String historyAnchor;
    private int historyOffset;
    private final LinearLayoutManager layoutManager;
    private androidx.recyclerview.widget.ItemTouchHelper messageSwipes;
    private final ChatNavigation navigation;
    private final ChatFeatureApi features;
    private final Button attach, cancelTransfer;
    private final Button pinsButton;
    private final TextView pinStatus;
    private final TextView syncStatus;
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
    private final java.util.function.Function<Runnable, Subscription> connectivity;
    private Subscription connectivitySubscription = Subscription.NONE;
    private String activePickerId;
    private androidx.lifecycle.Observer<ChatViewModel.TransferState> transferObserver;
    private androidx.lifecycle.Observer<ChatViewModel.ActionFailure> actionObserver;
    private String transferNotice;
    private androidx.lifecycle.Observer<ChatSnapshot> observer;
    private LifecycleOwner owner;
    private String replyToMessageId;
    private boolean closed, firstRender = true;
    /** A keystroke must not cost a socket command: typing heartbeats are debounced. */
    private boolean typingSent;
    private long lastTypingPulse;
    private String pendingAudio;
    private final Runnable refreshTypingIndicator = this::updateTypingIndicator;
    private final Runnable typingStop = this::sendTypingStop;

    ChatSurface(Context context, String conversationId, ChatViewModel model,
            ChatSurfaceSession session, ChatNavigation navigation, ChatFeatureApi features) {
        this(context, conversationId, model, session, navigation, features, null);
    }

    /** {@code connectivity} observes transport changes so the offline banner is never stale. */
    ChatSurface(Context context, String conversationId, ChatViewModel model,
            ChatSurfaceSession session, ChatNavigation navigation, ChatFeatureApi features,
            java.util.function.Function<Runnable, Subscription> connectivity) {
        this.connectivity = connectivity;
        this.context = context;
        this.conversationId = conversationId;
        this.model = model;
        this.session = session;
        this.navigation = navigation;
        this.features = features;
        root = LayoutInflater.from(context).inflate(R.layout.chat_surface, null, false);
        list = root.findViewById(R.id.chat_messages);
        latest = root.findViewById(R.id.chat_latest);
        empty = root.findViewById(R.id.chat_empty);
        tools = root.findViewById(R.id.chat_tools);
        messageInput = root.findViewById(R.id.chat_message_input);
        searchInput = root.findViewById(R.id.chat_search_input);
        status = root.findViewById(R.id.chat_status);
        syncStatus = root.findViewById(R.id.chat_sync_status);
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
        list.setItemAnimator(null);
        list.setAdapter(adapter);
        adapter.setSelfUserId(model.conversationScope().userId);
        pinsButton.setOnClickListener(ignored -> {
            if (closed) return;
            if (!model.snapshot().active) return;
            if (pinsList.getVisibility() == View.VISIBLE) {
                hidePins();
            } else {
                hideKeyboard(searchInput);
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
            @Override public void select(ChatMessage message) { }
            @Override public boolean supportsMedia() { return features != null; }
            @Override public Subscription loadImage(android.widget.ImageView view, ChatMessage.Attachment attachment) {
                return loadImagePreview(view, attachment);
            }
            @Override public void playAudio(ChatMessage.Attachment attachment) { playAttachment(attachment); }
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
                updateLatest();
                publishVisibleRows();
            }
        });
        adapter.addMessageSpacing(list);
        messageSwipes = new androidx.recyclerview.widget.ItemTouchHelper(new androidx.recyclerview.widget.ItemTouchHelper.SimpleCallback(
                0, androidx.recyclerview.widget.ItemTouchHelper.LEFT | androidx.recyclerview.widget.ItemTouchHelper.RIGHT) {
            @Override public int getSwipeDirs(@NonNull RecyclerView recycler, @NonNull RecyclerView.ViewHolder holder) {
                ChatMessage message = adapter.messageAt(holder.getBindingAdapterPosition());
                if (closed || message == null || message.recalled) return 0;
                if (features == null || navigation == null || message.type == ChatMessage.Type.POLL) {
                    return androidx.recyclerview.widget.ItemTouchHelper.LEFT;
                }
                return super.getSwipeDirs(recycler, holder);
            }
            @Override public boolean onMove(@NonNull RecyclerView recycler, @NonNull RecyclerView.ViewHolder from,
                    @NonNull RecyclerView.ViewHolder to) { return false; }
            @Override public void onSwiped(@NonNull RecyclerView.ViewHolder holder, int direction) {
                int position = holder.getBindingAdapterPosition();
                ChatMessage message = adapter.messageAt(position);
                if (message == null) return;
                adapter.notifyItemChanged(position);
                if (direction == androidx.recyclerview.widget.ItemTouchHelper.LEFT) beginReply(message);
                else if (message.type != ChatMessage.Type.POLL) pickForwardTarget(message);
            }
            @Override public float getSwipeThreshold(@NonNull RecyclerView.ViewHolder holder) { return 0.20f; }
        });
        messageSwipes.attachToRecyclerView(list);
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
            @Override public void select(ChatMessage message) { }
            @Override public boolean supportsMedia() { return features != null; }
            @Override public Subscription loadImage(android.widget.ImageView view, ChatMessage.Attachment attachment) {
                return loadImagePreview(view, attachment);
            }
            @Override public void playAudio(ChatMessage.Attachment attachment) { playAttachment(attachment); }
            @Override public void copy(ChatMessage message) { copyMessage(message); }
            @Override public void messageMenu(View anchor, ChatMessage message) {
                showMessageMenu(anchor, message);
            }
        });
    }

    public View view() { return root; }

    /** Present metadata only after the host has resolved the active conversation. */
    public void showDetails(String title, boolean direct, Runnable details, Runnable createPoll) {
        if (closed || !model.snapshot().active) return;
        TextView heading = root.findViewById(R.id.chat_title);
        heading.setText(title);
        heading.setOnClickListener(v -> {
            if (!closed && model.snapshot().active) details.run();
        });
        group.setText(direct ? R.string.chat_profile : R.string.chat_group);
        group.setOnClickListener(v -> heading.performClick());
        audio.setVisibility(direct ? View.VISIBLE : View.GONE);
        video.setVisibility(direct ? View.VISIBLE : View.GONE);
        Button poll = root.findViewById(R.id.chat_create_poll);
        poll.setVisibility(direct ? View.GONE : View.VISIBLE);
        poll.setOnClickListener(v -> {
            if (!closed && model.snapshot().active && !direct) createPoll.run();
        });
        adapter.setParticipants(direct, Collections.emptyMap());
        pinsAdapter.setParticipants(direct, Collections.emptyMap());
    }

    public void showGroupMembers(java.util.Map<String, String> names) {
        if (closed || !model.snapshot().active) return;
        adapter.setParticipants(false, names);
        pinsAdapter.setParticipants(false, names);
    }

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
        View back = root.findViewById(R.id.chat_back);
        if (context instanceof ComponentActivity) {
            back.setOnClickListener(v -> {
                if (closed) return;
                if (tools.getVisibility() == View.VISIBLE) setToolsVisible(false);
                else ((ComponentActivity) context).getOnBackPressedDispatcher().onBackPressed();
            });
        } else {
            back.setVisibility(View.GONE);
        }
        root.findViewById(R.id.chat_more).setOnClickListener(v -> {
            if (!closed && model.snapshot().active) setToolsVisible(tools.getVisibility() != View.VISIBLE);
        });
        root.findViewById(R.id.chat_close_tools).setOnClickListener(v -> setToolsVisible(false));
        pinStatus.setOnClickListener(v -> {
            if (!closed && model.snapshot().active && model.snapshot().pinsFailure != null) model.pins();
        });
        latest.setOnClickListener(v -> {
            if (!closed && adapter.getItemCount() > 0) list.scrollToPosition(adapter.getItemCount() - 1);
        });
        // Keep the composer reachable on short, resized landscape windows with the IME open.
        root.addOnLayoutChangeListener((v, l, t, r, b, oldL, oldT, oldR, oldB) -> {
            if (closed || b == t) return;
            boolean shortWindow = b - t < 248 * v.getResources().getDisplayMetrics().density;
            if (compact != shortWindow) {
                compact = shortWindow;
                replyLabel.setMaxLines(compact ? 1 : 2);
                messageInput.setMaxLines(compact ? 1 : v.getResources().getInteger(R.integer.chat_composer_lines));
                updateSyncVisibility();
            }
            boolean searching = tools.getVisibility() == View.VISIBLE && searchInput.hasFocus();
            root.findViewById(R.id.chat_header).setVisibility(shortWindow ? View.GONE : View.VISIBLE);
            root.findViewById(R.id.chat_commands).setVisibility(shortWindow ? View.GONE : View.VISIBLE);
            root.findViewById(R.id.chat_composer).setVisibility(shortWindow && searching ? View.GONE : View.VISIBLE);
        });
        send.setOnClickListener(ignored -> send());
        messageInput.setOnEditorActionListener((view, action, event) -> {
            if (action == EditorInfo.IME_ACTION_SEND) { send(); return true; }
            return false;
        });
        messageInput.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                if (closed || applyingDraft) return;
                model.draft(s.toString());
                boolean hasText = ChatMessageFormat.hasContent(s);
                main.removeCallbacks(typingStop);
                if (hasText) {
                    long now = android.os.SystemClock.elapsedRealtime();
                    if (!typingSent || now - lastTypingPulse >= 2_500L) {
                        typingSent = true;
                        lastTypingPulse = now;
                        session.typing(true);
                    }
                    main.postDelayed(typingStop, 3_500L);
                } else if (typingSent) {
                    typingStop.run();
                }
                updateComposer(true);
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
        search.setOnClickListener(ignored -> {
            if (closed || !model.snapshot().active) return;
            hidePins();
            hideKeyboard(searchInput);
            model.search(searchInput.getText().toString().trim());
        });
        searchInput.setOnEditorActionListener((v, action, event) -> {
            if (action != EditorInfo.IME_ACTION_SEARCH) return false;
            search.performClick();
            return true;
        });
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
        replyLabel.setOnClickListener(ignored -> clearReply());
    }

    private void setToolsVisible(boolean visible) {
        if (closed) return;
        tools.setVisibility(visible ? View.VISIBLE : View.GONE);
        root.findViewById(R.id.chat_more).setSelected(visible);
        if (visible) {
            hideKeyboard(messageInput);
            if (ValueAnimator.areAnimatorsEnabled()) {
                tools.setAlpha(0f);
                tools.animate().alpha(1f).setDuration(150L).start();
            }
        } else {
            tools.animate().cancel();
            tools.setAlpha(1f);
            hidePins();
            hideKeyboard(searchInput);
            searchInput.clearFocus();
            searchInput.setText("");
            root.findViewById(R.id.chat_composer).setVisibility(View.VISIBLE);
            if (model.snapshot().active && !model.snapshot().searchQuery.isEmpty()) model.search("");
        }
    }

    private void hideKeyboard(EditText input) {
        if (!input.isAttachedToWindow() || !input.hasFocus()) return;
        InputMethodManager ime = context.getSystemService(InputMethodManager.class);
        if (ime != null) ime.hideSoftInputFromWindow(input.getWindowToken(), 0);
    }

    private void hidePins() {
        pinsList.setVisibility(View.GONE);
        pinStatus.setVisibility(View.GONE);
        pinsButton.setText(R.string.chat_pins);
        list.setVisibility(View.VISIBLE);
        ChatSnapshot state = model.snapshot();
        boolean noMessages = state.searchQuery.isEmpty()
                ? state.messages.isEmpty() && state.historyLoaded && state.historyFailure == null
                : state.searchResults.isEmpty() && state.searchLoaded && state.searchFailure == null;
        empty.setVisibility(noMessages ? View.VISIBLE : View.GONE);
        updateLatest();
        publishVisibleRows();
    }

    private void beginReply(ChatMessage message) {
        if (closed || message.recalled || !model.snapshot().active) return;
        if (tools.getVisibility() == View.VISIBLE) setToolsVisible(false);
        replyToMessageId = ChatActions.reply(message);
        String preview = ChatMessageFormat.preview(message.text);
        if (preview.isEmpty()) preview = context.getString(message.type == ChatMessage.Type.POLL
                ? R.string.chat_message_reply_poll : message.type == ChatMessage.Type.FILE
                ? R.string.chat_message_reply_file : R.string.chat_message_reply_message);
        String label = context.getString(R.string.chat_reply_preview, preview);
        replyLabel.setText(label);
        replyLabel.setContentDescription(context.getString(R.string.chat_reply_accessibility, label));
        replyLabel.setVisibility(View.VISIBLE);
        updateSyncVisibility();
        messageInput.requestFocus();
        messageInput.post(() -> {
            if (closed || !messageInput.hasFocus() || replyToMessageId == null) return;
            InputMethodManager ime = context.getSystemService(InputMethodManager.class);
            if (ime != null) ime.showSoftInput(messageInput, InputMethodManager.SHOW_IMPLICIT);
        });
    }

    private void clearReply() {
        replyToMessageId = null;
        replyLabel.setText("");
        replyLabel.setContentDescription(null);
        replyLabel.setVisibility(View.GONE);
        updateSyncVisibility();
    }

    private void updateLatest() {
        boolean show = displayedQuery.isEmpty() && list.getVisibility() == View.VISIBLE
                && adapter.getItemCount() > 0 && list.canScrollVertically(1);
        latest.setVisibility(show ? View.VISIBLE : View.GONE);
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
        if (value != null) {
            value.cancel();
            voiceStatus.setVisibility(View.GONE);
        }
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
                        setRecordingControls(false);
                        if (reply != null && reply.equals(replyToMessageId)) clearReply();
                        model.sendFile(features, java.util.Collections.singletonList(metadata.id),
                                null, reply);
                        voiceStatus.setVisibility(View.GONE);
                    });
                }
                @Override public void onFailure(
                        com.example.androidmessageapp.feature.chat.data.ChatFailure failure) {
                    main.post(() -> {
                        voiceBusy = false;
                        voiceTransfer = null;
                        file.delete();
                        if (closed || !model.snapshot().active) return;
                        setRecordingControls(false);
                        showVoiceNotice(R.string.chat_voice_failed);
                    });
                }
            });
            voiceTransfer.start();
        } catch (RuntimeException failure) {
            voiceBusy = false;
            voiceTransfer = null;
            setRecordingControls(false);
            file.delete();
            showVoiceNotice(R.string.chat_voice_failed);
        }
    }

    private void setRecordingControls(boolean recording) {
        boolean available = features != null && model.snapshot().active;
        updateComposer(false);
        voiceStop.setVisibility(recording ? View.VISIBLE : View.GONE);
        voiceCancel.setVisibility(recording ? View.VISIBLE : View.GONE);
        voiceRecord.setEnabled(available && !voiceBusy);
    }

    private void updateComposer(boolean animated) {
        boolean active = !closed && messageInput.isEnabled() && model.snapshot().active;
        boolean filled = ChatMessageFormat.hasContent(messageInput.getText());
        boolean showMic = active && features != null && recorder == null && !filled;
        boolean changed = (voiceRecord.getVisibility() == View.VISIBLE) != showMic;
        voiceRecord.setVisibility(showMic ? View.VISIBLE : View.GONE);
        send.setVisibility(showMic ? View.GONE : View.VISIBLE);
        send.setEnabled(active && filled && recorder == null);
        if (changed) {
            View action = showMic ? voiceRecord : send;
            action.animate().cancel();
            action.setAlpha(1f);
            if (animated && ValueAnimator.areAnimatorsEnabled()) {
                action.setAlpha(0.25f);
                action.animate().alpha(1f).setDuration(120L).start();
            }
        }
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

    private Subscription loadImagePreview(android.widget.ImageView view, ChatMessage.Attachment attachment) {
        if (closed || features == null || !model.snapshot().active) return Subscription.NONE;
        java.util.concurrent.atomic.AtomicBoolean active = new java.util.concurrent.atomic.AtomicBoolean(true);
        java.util.concurrent.Executor worker = java.util.concurrent.ForkJoinPool.commonPool();
        com.example.androidmessageapp.feature.chat.data.AppPrivateTempDestination destination =
                new com.example.androidmessageapp.feature.chat.data.AppPrivateTempDestination(context.getCacheDir());
        AttachmentCoordinator coordinator = new AttachmentCoordinator(features, model.conversationScope(), worker,
                () -> active.get() && model.snapshot().active);
        AttachmentCoordinator.Operation<AttachmentModels.DownloadResult> download = coordinator.download(
                attachment.id, destination, progress -> { }, new AttachmentCoordinator.Result<AttachmentModels.DownloadResult>() {
                    @Override public void onSuccess(AttachmentModels.DownloadResult result) {
                        worker.execute(() -> {
                            android.graphics.Bitmap bitmap = null;
                            try {
                                File file = destination.committedFile();
                                if (active.get() && file != null && result.metadata.mimeType.equals(attachment.mimeType)) {
                                    android.graphics.BitmapFactory.Options options = new android.graphics.BitmapFactory.Options();
                                    options.inJustDecodeBounds = true;
                                    android.graphics.BitmapFactory.decodeFile(file.getPath(), options);
                                    options.inSampleSize = 1;
                                    while (Math.max(options.outWidth, options.outHeight) / options.inSampleSize > 768) {
                                        options.inSampleSize *= 2;
                                    }
                                    options.inJustDecodeBounds = false;
                                    bitmap = android.graphics.BitmapFactory.decodeFile(file.getPath(), options);
                                }
                            } finally {
                                destination.deletePrivateOutput();
                            }
                            android.graphics.Bitmap decoded = bitmap;
                            main.post(() -> {
                                if (active.get() && !closed && model.snapshot().active && decoded != null) view.setImageBitmap(decoded);
                            });
                        });
                    }
                    @Override public void onFailure(com.example.androidmessageapp.feature.chat.data.ChatFailure failure) {
                        destination.deletePrivateOutput();
                    }
                });
        download.start();
        return () -> {
            active.set(false);
            view.setImageDrawable(null);
            download.close();
            worker.execute(destination::deletePrivateOutput);
        };
    }

    private void playAttachment(ChatMessage.Attachment attachment) {
        if (closed || features == null || !model.snapshot().active) return;
        AttachmentModels.Metadata downloaded = model.completedDownloadMetadata();
        if (downloaded != null && attachment.id.equals(downloaded.id)) {
            togglePlayback();
        } else if (!attachment.id.equals(pendingAudio) || !model.isDownloading()
                || model.transferState().getValue() == null || !model.transferState().getValue().running) {
            pendingAudio = attachment.id;
            releasePlayer();
            model.downloadAttachment(context.getCacheDir(), attachment.id, features);
        }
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
        if (closed || !model.snapshot().active || recorder != null) return;
        String text = messageInput.getText().toString();
        if (!ChatMessageFormat.hasContent(text)) return;
        if (tools.getVisibility() == View.VISIBLE) setToolsVisible(false);
        String key = model.sendFromComposer(text, replyToMessageId);
        if (key == null) return;
        if (!list.canScrollVertically(1)) adapter.animateSend(key);
        main.removeCallbacks(typingStop);
        typingStop.run();
        clearReply();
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
        if (!state.pinsLoaded && !state.loadingPins && state.pinsFailure == null && state.pins.isEmpty()) {
            hidePins();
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
        pinsButton.setText(R.string.chat_close_pins);
        list.setVisibility(View.INVISIBLE);
        empty.setVisibility(View.GONE);
        latest.setVisibility(View.GONE);
        publishVisibleRows();
    }

    private void render(ChatSnapshot state) {
        if (closed) return;
        if (!state.active) {
            status.setOnClickListener(null);
            dismissActions();
            status.setText(R.string.chat_session_ended);
            syncNotice = false;
            syncStatus.setVisibility(View.GONE);
            syncStatus.setOnClickListener(null);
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
            applyingDraft = true;
            messageInput.setText("");
            applyingDraft = false;
            searchInput.setText("");
            clearReply();
            empty.setVisibility(View.GONE);
            latest.setVisibility(View.GONE);
            tools.setVisibility(View.GONE);
            status.setOnClickListener(null);
            cancelTransfer.setVisibility(View.GONE);
            pinsButton.setEnabled(false);
            root.<TextView>findViewById(R.id.chat_title).setText(R.string.chat_title);
            updateComposer(false);
            firstRender = true;
            adapter.submitList(Collections.emptyList());
            pinsList.setVisibility(View.GONE); pinStatus.setVisibility(View.GONE);
            pinsAdapter.submitList(Collections.emptyList());
            session.stop();
            return;
        }
        messageInput.setEnabled(true); search.setEnabled(true); pinsButton.setEnabled(true);
        group.setEnabled(true); picker.setEnabled(true); audio.setEnabled(true); video.setEnabled(true);
        attach.setEnabled(features != null && navigation != null);
        if (!messageInput.getText().toString().equals(state.draft)) {
            applyingDraft = true;
            messageInput.setText(state.draft);
            messageInput.setSelection(messageInput.length());
            applyingDraft = false;
        }
        setRecordingControls(recorder != null);
        if (firstRender && !state.searchQuery.isEmpty() && tools.getVisibility() != View.VISIBLE) {
            tools.setVisibility(View.VISIBLE);
            searchInput.setText(state.searchQuery);
        }
        List<MessageRow> rows = state.searchQuery.isEmpty() ? state.messages : searchRows(state);
        updateMessageList(rows, state);
        renderStatus(state);
        if (pinsList.getVisibility() == View.VISIBLE) renderPins(state);
    }

    private void updateMessageList(List<MessageRow> rows, ChatSnapshot state) {
        int first = layoutManager.findFirstVisibleItemPosition();
        View firstView = layoutManager.findViewByPosition(first);
        String anchor = firstView != null && first >= 0 && first < adapter.getItemCount()
                ? adapter.getCurrentList().get(first).stableKey : null;
        int offset = firstView == null ? 0 : firstView.getTop() - list.getPaddingTop();
        boolean queryChanged = !displayedQuery.equals(state.searchQuery);
        boolean searching = !state.searchQuery.isEmpty();
        if (queryChanged && displayedQuery.isEmpty()) {
            historyAnchor = anchor != null ? anchor : model.scrollAnchor;
            historyOffset = anchor != null ? offset : model.scrollOffset;
        }
        boolean wasAtEnd = !list.canScrollVertically(1);
        int previousSize = adapter.getItemCount();
        String previousLast = previousSize == 0 ? null : adapter.getCurrentList().get(previousSize - 1).stableKey;
        boolean appended = !rows.isEmpty() && previousLast != null
                && !rows.get(rows.size() - 1).stableKey.equals(previousLast);
        boolean blank = rows.isEmpty() && (searching
                ? state.searchLoaded && !state.searching && state.searchFailure == null
                : state.historyLoaded && !state.loadingHistory && state.historyFailure == null);
        empty.setText(searching ? R.string.chat_empty_search : R.string.chat_empty);
        empty.setVisibility(blank && pinsList.getVisibility() != View.VISIBLE ? View.VISIBLE : View.GONE);
        if (!queryChanged && adapter.hasSameRows(rows)) return;
        adapter.submitList(rows, () -> {
            if (closed) return;
            displayedQuery = state.searchQuery;
            if (searching && (queryChanged || previousSize == 0) && !rows.isEmpty()) {
                list.scrollToPosition(0);
            } else if (!searching && (queryChanged || firstRender) && !rows.isEmpty()) {
                String key = queryChanged ? historyAnchor : model.scrollAnchor;
                int position = key == null ? -1 : adapter.positionOf(key);
                if (position >= 0) layoutManager.scrollToPositionWithOffset(position,
                        queryChanged ? historyOffset : model.scrollOffset);
                else list.scrollToPosition(rows.size() - 1);
            } else if (!searching && appended && wasAtEnd) {
                list.scrollToPosition(rows.size() - 1);
            } else if (anchor != null && (appended || rows.size() != previousSize)) {
                int position = adapter.positionOf(anchor);
                if (position >= 0) layoutManager.scrollToPositionWithOffset(position, offset);
            }
            if (!rows.isEmpty()) firstRender = false;
            updateLatest();
            publishVisibleRows();
        });
    }

    /** Offline is always retryable; a denied/failed room is retried only when transient. */
    private static boolean retryableSync(com.example.androidmessageapp.feature.chat.data.ChatFailure failure) {
        if (failure == null) return false;
        return "OFFLINE".equals(failure.code) || failure.canRetryAt(java.time.Instant.now());
    }

    private List<MessageRow> searchRows(ChatSnapshot state) {
        List<MessageRow> rows = new ArrayList<>();
        for (ChatMessage message : state.searchResults) rows.add(MessageRow.sent(message));
        return rows;
    }

    private void updateSyncVisibility() {
        // Keep the retry action or quoted message accessible above a landscape IME.
        boolean occupied = status.getVisibility() == View.VISIBLE || replyLabel.getVisibility() == View.VISIBLE;
        syncStatus.setVisibility(syncNotice && !(compact && occupied) ? View.VISIBLE : View.GONE);
    }

    private void renderStatus(ChatSnapshot state) {
        ChatViewModel.TransferState upload = model.transferState().getValue();
        cancelTransfer.setVisibility(state.active && upload != null ? View.VISIBLE : View.GONE);
        setPlaybackVisible(false);
        if (!state.active) return;
        // Keep reconnect and command retry independent. They target different requests.
        com.example.androidmessageapp.feature.chat.data.ChatFailure sync = session.syncFailure();
        syncNotice = sync != null;
        if (sync != null) {
            boolean retry = retryableSync(sync);
            syncStatus.setText(retry ? R.string.chat_sync_failed_retry : R.string.chat_sync_failed);
            syncStatus.setOnClickListener(retry ? ignored -> {
                if (closed) return;
                session.retrySync();
                // The retry changes this room's state; do not keep showing the old banner.
                renderStatus(model.snapshot());
            } : null);
        } else {
            syncStatus.setOnClickListener(null);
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
                    if (done.id.equals(pendingAudio)) {
                        pendingAudio = null;
                        togglePlayback();
                    }
                    status.setText(player != null && playing != null && playing.id.equals(done.id)
                            && player.isPlaying() ? R.string.chat_voice_pause
                                    : R.string.chat_voice_play);
                    status.setOnClickListener(ignored -> { if (!closed) togglePlayback(); });
                } else if (navigation != null) {
                    status.setText(R.string.chat_open_download);
                    status.setOnClickListener(ignored -> {
                        if (!closed && file.equals(model.completedDownload())) navigation.openAttachment(file, done);
                    });
                }
            }
        } else if (model.actionFailure().getValue() != null) {
            ChatViewModel.ActionFailure action = model.actionFailure().getValue();
            boolean retry = action.failure.canRetryAt(java.time.Instant.now());
            status.setText(retry ? R.string.chat_action_retry :
                    "ACCESS_DENIED".equals(action.failure.code) ? R.string.chat_action_denied : R.string.chat_action_failed);
            status.setVisibility(View.VISIBLE);
            status.setOnClickListener(retry ? ignored -> model.retryAction() : null);
        } else if (transferNotice != null) {
            status.setText(transferNotice);
            status.setVisibility(View.VISIBLE);
            status.setOnClickListener(null);
        } else if (state.searchFailure != null
                || state.searchQuery.isEmpty() && state.historyFailure != null) {
            status.setOnClickListener(v -> { if (!closed) refresh.performClick(); });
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
        updateSyncVisibility();
        refresh.setText(state.searchFailure != null
                || state.searchQuery.isEmpty() && state.historyFailure != null
                ? R.string.chat_retry : R.string.chat_load_older);
        boolean searchCanContinue = !state.searchQuery.isEmpty()
                && (!state.searchLoaded || state.searchCursor != null);
        boolean canLoad = state.searchQuery.isEmpty()
                ? state.historyFailure != null || state.olderCursor != null
                : state.searchFailure != null || searchCanContinue;
        refresh.setVisibility(transferNotice == null && canLoad ? View.VISIBLE : View.GONE);
        if (!state.searchQuery.isEmpty() && state.searchFailure == null) {
            refresh.setText(R.string.chat_load_more_search);
        }
        refresh.setEnabled(!state.loadingHistory && !state.searching);
    }

    private void publishVisibleRows() {
        if (closed || session == null) return;
        Collection<String> visibleIds = new ArrayList<>();
        if (list.getVisibility() != View.VISIBLE) {
            session.visibleMessages(visibleIds);
            return;
        }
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
        if (closed || message.recalled || !model.snapshot().active || !anchor.isAttachedToWindow()) return;
        dismissActions();
        ChatActionSheet sheet = new ChatActionSheet(context, message.text);
        actionSheet = sheet;
        if (message.type == ChatMessage.Type.TEXT && message.text != null) {
            sheet.action(context.getString(R.string.chat_copy), false, () -> copyMessage(message));
        }
        if (features != null) {
            for (ChatMessage.Attachment attachment : message.attachments) {
                sheet.action(context.getString(R.string.chat_download, attachment.fileName), false, () -> {
                    if (!closed && model.snapshot().active) {
                        model.downloadAttachment(context.getApplicationContext().getCacheDir(),
                                attachment.id, features);
                    }
                });
            }
            sheet.action(context.getString(message.pinned ? R.string.chat_unpin : R.string.chat_pin), false, () -> {
                ChatActions.Kind kind = message.pinned ? ChatActions.Kind.UNPIN : ChatActions.Kind.PIN;
                runAction(ChatActions.command(kind, message, null, null));
            });
            addReaction(sheet, message, "like", R.string.chat_reaction_like);
            addReaction(sheet, message, "heart", R.string.chat_reaction_heart);
            addReaction(sheet, message, "laugh", R.string.chat_reaction_laugh);
            addReaction(sheet, message, "surprise", R.string.chat_reaction_surprise);
            addReaction(sheet, message, "sad", R.string.chat_reaction_sad);
            addReaction(sheet, message, "angry", R.string.chat_reaction_angry);
            if (message.type != ChatMessage.Type.POLL && navigation != null) {
                sheet.action(context.getString(R.string.chat_forward), false, () -> pickForwardTarget(message));
            }
            if (model.conversationScope().userId.equals(message.senderId)) {
                sheet.action(context.getString(R.string.chat_recall), true,
                        () -> runAction(ChatActions.command(ChatActions.Kind.RECALL, message, null, null)));
            }
        }
        sheet.show(() -> { if (actionSheet == sheet) actionSheet = null; });
    }

    private void dismissActions() {
        if (actionSheet != null) actionSheet.dismiss();
        actionSheet = null;
    }

    private void addReaction(ChatActionSheet sheet, ChatMessage message, String emoji, int label) {
        boolean mine = false;
        for (ChatMessage.ReactionCount reaction : message.reactions) {
            if (emoji.equals(reaction.emoji)) mine = reaction.mine;
        }
        ChatActions.Kind kind = mine ? ChatActions.Kind.UNREACT : ChatActions.Kind.REACT;
        sheet.reaction(emoji, label, mine,
                () -> runAction(ChatActions.command(kind, message, null, emoji)));
    }

    private void runAction(ChatActions.Command command) {
        if (closed || features == null || !model.snapshot().active) return;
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
        updateTypingIndicator();
        // Observe transport changes only while visible; renderStatus drives the offline banner.
        if (connectivity != null && connectivitySubscription == Subscription.NONE) {
            connectivitySubscription = connectivity.apply(this::renderStatusNow);
        }
        ChatSnapshot state = model.snapshot();
        if (state.active && !state.historyLoaded && !state.loadingHistory) model.refresh();
        publishVisibleRows();
    }

    /** Transport callbacks arrive on a worker/connectivity thread; views must touch main. */
    private void renderStatusNow() {
        main.post(() -> {
            if (closed) return;
            renderStatus(model.snapshot());
        });
    }

    private void updateTypingIndicator() {
        if (closed) return;
        TextView indicator = root.findViewById(R.id.chat_typing);
        boolean visible = !session.typingUsers().isEmpty() && tools.getVisibility() != View.VISIBLE;
        indicator.setVisibility(visible ? View.VISIBLE : View.GONE);
        main.postDelayed(refreshTypingIndicator, 500L);
    }

    /** Ends the typing flag; only reports once so a tapped send does not emit a duplicate stop. */
    private void sendTypingStop() {
        if (!typingSent) return;
        typingSent = false;
        if (!closed) session.typing(false);
    }

    @Override public void onStop(@NonNull LifecycleOwner owner) {
        connectivitySubscription.close();
        connectivitySubscription = Subscription.NONE;
        main.removeCallbacks(typingStop);
        typingSent = false;
        main.removeCallbacks(refreshTypingIndicator);
        pendingAudio = null;
        cancelVoice();
        releasePlayer();
        session.stop();
    }

    @Override public void onDestroy(@NonNull LifecycleOwner owner) { close(); }

    @Override public void close() {
        if (closed) return;
        int first = layoutManager.findFirstVisibleItemPosition();
        View row = layoutManager.findViewByPosition(first);
        if (!displayedQuery.isEmpty()) {
            model.scrollAnchor = historyAnchor;
            model.scrollOffset = historyOffset;
        } else if (row != null && first >= 0 && first < adapter.getItemCount()) {
            model.scrollAnchor = adapter.getCurrentList().get(first).stableKey;
            model.scrollOffset = row.getTop() - list.getPaddingTop();
        }
        if (recordPermission != null) recordPermission.unregister();
        connectivitySubscription.close();
        connectivitySubscription = Subscription.NONE;
        main.removeCallbacks(typingStop);
        typingSent = false;
        main.removeCallbacks(refreshTypingIndicator);
        closed = true;
        dismissActions();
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
        if (navigation != null) navigation.onSurfaceClosed();
        messageSwipes.attachToRecyclerView(null);
        list.clearOnScrollListeners();
        list.setAdapter(null);
        pinsList.setAdapter(null);
        pinsAdapter.setActions(null);
        adapter.setActions(null);
        searchInput.setOnEditorActionListener(null);
        pinsButton.setOnClickListener(null);
        replyLabel.setOnClickListener(null);
        latest.setOnClickListener(null);
        send.setOnClickListener(null); refresh.setOnClickListener(null); search.setOnClickListener(null);
        group.setOnClickListener(null); picker.setOnClickListener(null); attach.setOnClickListener(null);
        root.findViewById(R.id.chat_title).setOnClickListener(null);
        root.findViewById(R.id.chat_create_poll).setOnClickListener(null);
        audio.setOnClickListener(null); video.setOnClickListener(null);
        messageInput.setOnEditorActionListener(null);
        syncStatus.setOnClickListener(null);
        status.setOnClickListener(null);
        cancelTransfer.setOnClickListener(null);
        voiceRecord.setOnClickListener(null); voiceStop.setOnClickListener(null);
        voiceCancel.setOnClickListener(null); voicePlay.setOnClickListener(null);
        voiceSeek.setOnSeekBarChangeListener(null);
        if (root.getParent() instanceof ViewGroup) ((ViewGroup) root.getParent()).removeView(root);
    }
}
