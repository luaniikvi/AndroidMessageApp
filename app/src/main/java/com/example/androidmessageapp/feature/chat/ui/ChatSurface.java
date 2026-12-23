package com.example.androidmessageapp.feature.chat.ui;

import android.animation.ValueAnimator;
import android.view.inputmethod.InputMethodManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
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
import android.widget.TextView;
import android.widget.Toast;
import androidx.activity.ComponentActivity;
import androidx.annotation.NonNull;
import androidx.lifecycle.DefaultLifecycleObserver;
import androidx.lifecycle.LifecycleOwner;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.example.androidmessageapp.R;
import com.example.androidmessageapp.feature.chat.data.AttachmentModels;
import com.example.androidmessageapp.feature.chat.data.Subscription;
import com.example.androidmessageapp.feature.chat.data.ChatActions;
import com.example.androidmessageapp.feature.chat.data.ChatFeatureApi;
import com.example.androidmessageapp.feature.chat.model.ChatMessage;
import com.example.androidmessageapp.feature.chat.model.ChatSnapshot;
import com.example.androidmessageapp.feature.chat.model.MessageRow;
import com.example.androidmessageapp.feature.chat.platform.VoiceRecordingRules;
import java.io.File;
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
    private long offlineSince = -1;
    private final Runnable checkOffline = this::renderStatusNow;
    private ChatActionSheet actionSheet;
    private String displayedQuery = "";
    private String historyAnchor;
    private int historyOffset;
    private final LinearLayoutManager layoutManager;
    private final MessageSwipeHandler messageSwipes;
    private final ChatNavigation navigation;
    private final ChatFeatureApi features;
    private final Button attach, cancelTransfer;
    private final ChatGallery gallery;
    private final Button pinsButton;
    private final TextView pinStatus;
    private final TextView syncStatus;
    private final RecyclerView pinsList;
    private final ChatMessageAdapter pinsAdapter;
    private final Button voiceRecord;
    private final TextView voiceStatus;
    private final VoiceComposer voice;
    private final VoicePlayback playback;
    private final ChatMediaViews media;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable hideVoiceNotice = this::hideVoiceStatus;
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
    private final ReplyNavigator replies;
    private Subscription composerImage = Subscription.NONE;
    private boolean blocked, closed, firstRender = true;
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
        media = new ChatMediaViews(context, model.conversationScope().userId, conversationId);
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
        gallery = context instanceof ComponentActivity && features != null && navigation != null
                ? new ChatGallery((ComponentActivity) context, root, this::uploadAttachment, this::pickAttachment)
                : null;
        cancelTransfer = root.findViewById(R.id.chat_cancel_transfer);
        cancelTransfer.setOnClickListener(ignored -> { pendingAudio = null; model.cancelTransfer(); });
        pinsButton = root.findViewById(R.id.chat_pins);
        pinStatus = root.findViewById(R.id.chat_pin_status);
        pinsList = root.findViewById(R.id.chat_pins_list);
        pinsAdapter = new ChatMessageAdapter();
        voiceRecord = root.findViewById(R.id.chat_voice_record);
        voiceStatus = root.findViewById(R.id.chat_voice_status);
        playback = new VoicePlayback(context, () -> showVoiceNotice(R.string.chat_voice_playback_failed));
        adapter.setPlayback(playback);
        adapter.setPollOpen(message -> {
            if (!closed && navigation != null && message.pollId != null) navigation.openPoll(message.pollId);
        });
        pinsAdapter.setPlayback(playback);
        pinsAdapter.setPollOpen(message -> {
            if (!closed && navigation != null && message.pollId != null) navigation.openPoll(message.pollId);
        });
        voice = new VoiceComposer(root, playback, this::showVoiceNotice, new VoiceComposer.Host() {
            @Override public boolean canRecord() {
                return !closed && features != null && model.snapshot().active && !hasPendingUpload()
                        && !ChatMessageFormat.hasContent(messageInput.getText());
            }

            @Override public void onRecordingChanged() {
                main.removeCallbacks(hideVoiceNotice);
                if (voice.active()) {
                    hideGallery();
                    pendingAudio = null;
                    hideKeyboard(messageInput);
                }
                updateComposer(false);
            }

            @Override public void send(File file, String name) {
                if (closed || features == null || !model.snapshot().active) {
                    file.delete();
                    return;
                }
                model.uploadVoice(file, name, features, conversationId, replyToMessageId);
                clearReply();
            }
        });
        updateComposer(false);
        layoutManager = adapter.attachTimeline(list, model.conversationScope().userId);
        replies = new ReplyNavigator(list, layoutManager, adapter, model, root.findViewById(R.id.chat_locating));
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
        pinsAdapter.setActions(new MessageActions() {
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
            @Override public void onScrollStateChanged(@NonNull RecyclerView recyclerView, int state) {
                if (state == RecyclerView.SCROLL_STATE_DRAGGING && replies.active()) replies.cancel();
            }
            @Override public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                if (!replies.active() && dy < 0 && layoutManager.findFirstVisibleItemPosition() <= 5) {
                    ChatSnapshot state = model.snapshot();
                    if (!state.searchQuery.isEmpty()) model.moreSearch();
                    else model.older();
                }
                updateLatest();
                publishVisibleRows();
            }
        });
        messageSwipes = new MessageSwipeHandler(list, adapter, model.conversationScope().userId,
                this::beginReply, features != null && navigation != null ? this::pickForwardTarget : null);
        adapter.setActions(new MessageActions() {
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

    private abstract class MessageActions implements ChatMessageAdapter.Actions {
        @Override public void jumpTo(String id) {
            if (closed || !model.snapshot().active) return;
            hideKeyboard(messageInput);
            if (tools.getVisibility() == View.VISIBLE) setToolsVisible(false);
            else if (pinsList.isShown()) hidePins();
            replies.jump(id);
        }

        @Override public Subscription thumbnail(android.widget.ImageView image, ChatMessage.Attachment file) {
            return media.bind(image, file, false);
        }

        @Override public Subscription original(String id, java.util.function.Consumer<ChatMessage> result) {
            if (closed || features == null || !model.snapshot().active) return Subscription.NONE;
            return features.original(model.conversationScope(), id,
                    new com.example.androidmessageapp.feature.chat.data.ChatApi.Callback<ChatMessage>() {
                @Override public void onSuccess(ChatMessage value) {
                    main.post(() -> {
                        if (!closed && model.snapshot().active && conversationId.equals(value.conversationId))
                            result.accept(value);
                    });
                }
                @Override public void onFailure(com.example.androidmessageapp.feature.chat.data.ChatFailure error) {
                    // The embedded reply still works offline and remains tappable.
                }
            });
        }
    }

    public View view() { return root; }

    private String groupTitle, checkedInvite;
    private com.example.androidmessageapp.core.network.Api.Task roomCheck;
    private final Runnable refreshRoom = this::refreshRoom;
    private void refreshRoom() { checkRoom(model.snapshot().messages, true); }

    private void stopRoomCheck() {
        main.removeCallbacks(refreshRoom);
        if (roomCheck != null) roomCheck.cancel();
        roomCheck = null;
        checkedInvite = null;
        adapter.activeGroup(null, null);
    }

    private void checkRoom(List<MessageRow> rows, boolean force) {
        if (closed || groupTitle == null || owner == null || !model.snapshot().active ||
                !owner.getLifecycle().getCurrentState().isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED) ||
                !(context.getApplicationContext() instanceof com.example.androidmessageapp.feature.device.DeviceHost)) return;
        ChatMessage.GroupEvent event = null;
        for (int i = rows.size()-1; i >= 0; i--) {
            ChatMessage m = rows.get(i).message;
            if (m != null && m.groupCall != null && (m.groupCall.kind == ChatMessage.GroupEvent.Kind.START
                    || m.groupCall.kind == ChatMessage.GroupEvent.Kind.END)) { event = m.groupCall; break; }
        }
        if (event == null || event.kind == ChatMessage.GroupEvent.Kind.END) {
            if (event != null) com.example.androidmessageapp.feature.calls.platform.GroupInvite.dismiss(context, event.roomId);
            if (checkedInvite != null) stopRoomCheck();
            return;
        }
        String expected = event.roomId;
        if (!force && expected.equals(checkedInvite)) return;
        if (!expected.equals(checkedInvite)) stopRoomCheck();
        checkedInvite = expected;
        com.example.androidmessageapp.feature.device.DeviceHost host =
                (com.example.androidmessageapp.feature.device.DeviceHost) context.getApplicationContext();
        roomCheck = host.deviceApi().request("GET", "group-calls/" + conversationId, null, true,
                (data,error) -> main.post(() -> {
                    if (closed || !expected.equals(checkedInvite) || !model.snapshot().active) return;
                    roomCheck = null;
                    org.json.JSONObject active = data instanceof org.json.JSONObject
                            ? ((org.json.JSONObject)data).optJSONObject("active") : null;
                    boolean live = active != null && expected.equals(active.optString("roomId"));
                    if (live) {
                        boolean videoCall = active.optBoolean("video");
                        adapter.activeGroup(expected, () -> openGroup(videoCall, expected));
                    } else adapter.activeGroup(null, null);
                    if (live || (error != null && (error.status == 0 || error.status >= 500)))
                        main.postDelayed(refreshRoom, 12000);
                }));
    }

    private void openGroup(boolean videoCall, String room) {
        if (closed || blocked || !model.snapshot().active) return;
        context.startActivity(com.example.androidmessageapp.feature.calls.ui.GroupCallActivity.intent(
                context, conversationId, groupTitle, videoCall, room));
    }

    /** Present metadata only after the host has resolved the active conversation. */
    private void startCall(boolean direct, boolean videoCall) {
        if (closed || blocked || !model.snapshot().active) return;
        if (!direct) {
            openGroup(videoCall, null);
        } else if (navigation != null) {
            navigation.startCall(conversationId, videoCall ? ChatNavigation.CallMode.VIDEO : ChatNavigation.CallMode.AUDIO);
        }
    }

    public void showDetails(String title, boolean direct, Runnable details, Runnable createPoll) {
        if (closed || !model.snapshot().active) return;
        TextView heading = root.findViewById(R.id.chat_title);
        heading.setText(title);
        groupTitle = direct ? null : title;
        checkRoom(model.snapshot().messages, false);
        heading.setOnClickListener(v -> {
            if (!closed && model.snapshot().active) details.run();
        });
        group.setText(direct ? R.string.chat_profile : R.string.chat_group);
        group.setOnClickListener(v -> heading.performClick());
        audio.setVisibility(View.VISIBLE);
        video.setVisibility(View.VISIBLE);
        audio.setOnClickListener(v -> startCall(direct, false));
        video.setOnClickListener(v -> startCall(direct, true));
        Button poll = root.findViewById(R.id.chat_create_poll);
        poll.setVisibility(direct ? View.GONE : View.VISIBLE);
        poll.setOnClickListener(v -> {
            if (!closed && model.snapshot().active && !direct) createPoll.run();
        });
        adapter.directName(direct ? title : null);
        pinsAdapter.directName(direct ? title : null);
        if (direct) {
            adapter.setParticipants(true, Collections.emptyMap());
            pinsAdapter.setParticipants(true, Collections.emptyMap());
        }
    }

    public void allowCallBack(boolean enabled) {
        adapter.callBack(enabled ? videoCall -> startCall(true, videoCall) : null);
    }

    public void setDirectBlocked(boolean blocked) {
        if (closed || !model.snapshot().active) return;
        this.blocked = blocked;
        allowCallBack(!blocked);
        if (blocked) {
            hideKeyboard(messageInput);
            if (voice.active()) voice.cancel();
            if (gallery != null) gallery.hide();
        }
        messageInput.setHint(blocked ? R.string.chat_blocked : R.string.chat_message_input_hint);
        messageInput.setEnabled(!blocked);
        audio.setVisibility(blocked ? View.GONE : View.VISIBLE);
        video.setVisibility(blocked ? View.GONE : View.VISIBLE);
        updateComposer(false);
    }

    public void showGroupMembers(java.util.Map<String, String> names) {
        if (closed || !model.snapshot().active) return;
        adapter.setParticipants(false, names);
        pinsAdapter.setParticipants(false, names);
        if (replyToMessageId != null) {
            for (MessageRow row : model.snapshot().messages) {
                if (row.message != null && row.message.id.equals(replyToMessageId)) {
                    String author = adapter.replyAuthor(context, row.message.senderId);
                    root.<TextView>findViewById(R.id.chat_reply_author).setText(author);
                    root.findViewById(R.id.chat_reply_panel).setContentDescription(
                            context.getString(R.string.chat_jump_reply, author, replyLabel.getText()));
                    break;
                }
            }
        }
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
                if (gallery != null && gallery.visible()) gallery.hide();
                else if (voice.active()) voice.cancel();
                else if (tools.getVisibility() == View.VISIBLE) setToolsVisible(false);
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
            replies.cancel();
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
        audio.setVisibility(View.GONE);
        video.setVisibility(View.GONE);
        picker.setOnClickListener(ignored -> pickConversation());
        attach.setOnClickListener(ignored -> {
            if (closed || !model.snapshot().active || voice.active()) return;
            if (gallery == null) { pickAttachment(); return; }
            if (gallery.visible()) { gallery.hide(); return; }
            if (tools.getVisibility() == View.VISIBLE) setToolsVisible(false);
            hideKeyboard(messageInput);
            messageInput.clearFocus();
            gallery.show();
        });
        messageInput.setOnClickListener(v -> hideGallery());
        messageInput.setOnFocusChangeListener((v, focused) -> { if (focused) hideGallery(); });
        root.findViewById(R.id.chat_reply_cancel).setOnClickListener(ignored -> clearReply());
        root.findViewById(R.id.chat_reply_panel).setOnClickListener(ignored -> {
            if (replyToMessageId != null) {
                hideKeyboard(messageInput);
                replies.jump(replyToMessageId);
            }
        });
    }

    private void hideGallery() {
        if (gallery != null) gallery.hide();
    }

    private void setToolsVisible(boolean visible) {
        if (closed) return;
        tools.setVisibility(visible ? View.VISIBLE : View.GONE);
        root.findViewById(R.id.chat_more).setSelected(visible);
        if (visible) {
            replies.cancel();
            hideGallery();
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
                ? state.messages.isEmpty() && callHistory.isEmpty() && state.historyLoaded && state.historyFailure == null
                : state.searchResults.isEmpty() && state.searchLoaded && state.searchFailure == null;
        empty.setVisibility(noMessages ? View.VISIBLE : View.GONE);
        updateLatest();
        publishVisibleRows();
    }

    private void beginReply(ChatMessage message) {
        if (closed || message.recalled || !model.snapshot().active) return;
        if (tools.getVisibility() == View.VISIBLE) setToolsVisible(false);
        replyToMessageId = ChatActions.reply(message);
        String author = adapter.replyAuthor(context, message.senderId);
        String preview = ChatMessageAdapter.quoteBody(context, message);
        root.<TextView>findViewById(R.id.chat_reply_author).setText(author);
        replyLabel.setText(preview);
        View panel = root.findViewById(R.id.chat_reply_panel);
        panel.setContentDescription(context.getString(R.string.chat_jump_reply, author, preview));
        composerImage.close();
        android.widget.ImageView thumb = root.findViewById(R.id.chat_reply_image);
        thumb.setClipToOutline(true);
        ChatMessage.Attachment photo = ChatMessageAdapter.photo(message);
        boolean showImage = photo != null && features != null;
        thumb.setVisibility(showImage ? View.VISIBLE : View.GONE);
        composerImage = showImage ? media.bind(thumb, photo, false) : Subscription.NONE;
        panel.setVisibility(View.VISIBLE);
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
        composerImage.close();
        composerImage = Subscription.NONE;
        replyLabel.setText(null);
        root.<TextView>findViewById(R.id.chat_reply_author).setText(null);
        root.findViewById(R.id.chat_reply_panel).setContentDescription(null);
        root.findViewById(R.id.chat_reply_panel).setVisibility(View.GONE);
        updateSyncVisibility();
    }

    private void updateLatest() {
        boolean show = displayedQuery.isEmpty() && list.getVisibility() == View.VISIBLE
                && adapter.getItemCount() > 0 && list.canScrollVertically(1);
        latest.setVisibility(show ? View.VISIBLE : View.GONE);
    }

    private boolean hasPendingUpload() {
        return model.hasVoiceUpload() || (!model.isDownloading() && model.transferState().getValue() != null);
    }

    private void updateComposer(boolean animated) {
        boolean active = !closed && messageInput.isEnabled() && model.snapshot().active;
        boolean filled = ChatMessageFormat.hasContent(messageInput.getText());
        boolean recording = voice.active();
        messageInput.setVisibility(recording ? View.GONE : View.VISIBLE);
        attach.setVisibility(!recording && features != null && navigation != null ? View.VISIBLE : View.GONE);
        ChatViewModel.TransferState transfer = model.transferState().getValue();
        attach.setEnabled(active && features != null && navigation != null && !model.hasVoiceUpload()
                && (transfer == null || !transfer.running));
        root.findViewById(R.id.chat_compose_action).setVisibility(recording ? View.GONE : View.VISIBLE);
        boolean showMic = active && features != null && !filled;
        voiceRecord.setEnabled(active && !hasPendingUpload());
        voiceRecord.setAlpha(hasPendingUpload() ? .45f : 1f);
        boolean changed = (voiceRecord.getVisibility() == View.VISIBLE) != showMic;
        voiceRecord.setVisibility(showMic ? View.VISIBLE : View.GONE);
        send.setVisibility(showMic ? View.GONE : View.VISIBLE);
        send.setEnabled(active && filled && !recording);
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

    private void hideVoiceStatus() {
        voiceStatus.setVisibility(View.GONE);
    }

    private void showVoiceNotice(int res) {
        main.removeCallbacks(hideVoiceNotice);
        voiceStatus.setText(res);
        voiceStatus.setVisibility(View.VISIBLE);
        main.postDelayed(hideVoiceNotice, 4000);
    }

    private Subscription loadImagePreview(android.widget.ImageView view, ChatMessage.Attachment attachment) {
        if (closed || features == null || !model.snapshot().active) return Subscription.NONE;
        return media.bind(view, attachment);
    }

    private void playAttachment(ChatMessage.Attachment attachment) {
        if (closed || features == null || !model.snapshot().active || voice.active() || hasPendingUpload()) return;
        AttachmentModels.Metadata downloaded = model.completedDownloadMetadata();
        if (downloaded != null && attachment.id.equals(downloaded.id) && model.completedDownload() != null) {
            playback.toggle(downloaded.id, model.completedDownload());
        } else if (!attachment.id.equals(pendingAudio) || model.transferState().getValue() == null
                || !model.transferState().getValue().running) {
            pendingAudio = attachment.id;
            playback.release();
            model.downloadAttachment(context.getCacheDir(), attachment.id, features);
        }
    }

    private void send() {
        if (blocked || closed || !model.snapshot().active || voice.active()) return;
        if (gallery != null && gallery.sendSelection()) return;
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

    private List<MessageRow> callHistory = Collections.emptyList();
    public void showCallHistory(List<MessageRow> history, Runnable openHistory) {
        if (closed || !model.snapshot().active) return;
        callHistory = history;
        adapter.openHistory = openHistory;
        render(model.snapshot());
    }

    private void render(ChatSnapshot state) {
        if (closed) return;
        if (!state.active) {
            stopRoomCheck();
            replies.cancel();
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
            hideGallery();
            voice.cancel();
            media.close();
            playback.release();
            voiceStatus.setVisibility(View.GONE);
            pendingAudio = null;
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
        messageInput.setEnabled(!blocked); search.setEnabled(true); pinsButton.setEnabled(true);
        group.setEnabled(true); picker.setEnabled(true); audio.setEnabled(true); video.setEnabled(true);
        if (!messageInput.getText().toString().equals(state.draft)) {
            applyingDraft = true;
            messageInput.setText(state.draft);
            messageInput.setSelection(messageInput.length());
            applyingDraft = false;
        }
        if (firstRender && !state.searchQuery.isEmpty() && tools.getVisibility() != View.VISIBLE) {
            tools.setVisibility(View.VISIBLE);
            searchInput.setText(state.searchQuery);
        }
        List<MessageRow> rows = state.searchQuery.isEmpty() ? MessageRow.interleave(state.messages, callHistory) : searchRows(state);
        if (replyToMessageId != null) for (MessageRow row : state.messages) {
            if (row.message != null && row.message.recalled && replyToMessageId.equals(row.message.id)) {
                clearReply();
                break;
            }
        }
        checkRoom(state.messages, false);
        updateMessageList(rows, state);
        replies.changed();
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
        adapter.setTimeline(!searching);
        adapter.submitList(rows, () -> {
            if (closed) return;
            displayedQuery = state.searchQuery;
            replies.changed();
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
        boolean occupied = status.getVisibility() == View.VISIBLE || root.findViewById(R.id.chat_reply_panel).getVisibility() == View.VISIBLE;
        syncStatus.setVisibility(syncNotice && !(compact && occupied) ? View.VISIBLE : View.GONE);
    }

    private void renderStatus(ChatSnapshot state) {
        ChatViewModel.TransferState upload = model.transferState().getValue();
        AttachmentModels.Metadata downloaded = model.completedDownloadMetadata();
        if (state.active && upload != null && !upload.running && upload.failure == null
                && downloaded != null && VoiceRecordingRules.MIME.equals(downloaded.mimeType)
                && model.completedDownload() != null) {
            // Playback lives inside the bubble. Leave the status line available for other actions.
            upload = null;
            if (downloaded.id.equals(pendingAudio) && !voice.active()) {
                pendingAudio = null;
                playback.toggle(downloaded.id, model.completedDownload());
            }
        }
        cancelTransfer.setVisibility(state.active && upload != null ? View.VISIBLE : View.GONE);
        updateComposer(false);
        if (!state.active) return;
        // Keep reconnect and command retry independent. They target different requests.
        com.example.androidmessageapp.feature.chat.data.ChatFailure sync = session.syncFailure();
        // Brief reconnects keep the cached conversation visible. Never delay a failed user action.
        boolean delay = sync != null && "OFFLINE".equals(sync.code) && model.actionFailure().getValue() == null;
        if (!delay) {
            offlineSince = -1;
            main.removeCallbacks(checkOffline);
        } else if (offlineSince < 0) {
            offlineSince = android.os.SystemClock.elapsedRealtime();
            main.postDelayed(checkOffline, 3000L);
        }
        syncNotice = sync != null && (!delay || android.os.SystemClock.elapsedRealtime() - offlineSince >= 3000L);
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
                    ? R.string.chat_downloading : model.hasVoiceUpload()
                            ? R.string.chat_voice_uploading_progress : R.string.chat_uploading, upload.percent)
                    : context.getString(upload.failure == null ? R.string.chat_downloaded
                            : retry ? R.string.chat_transfer_retry : R.string.chat_transfer_failed));
            status.setVisibility(View.VISIBLE);
            status.setOnClickListener(retry ? ignored -> model.retryTransfer() : null);
            if (!upload.running && upload.failure == null && model.completedDownload() != null) {
                final java.io.File file = model.completedDownload();
                final AttachmentModels.Metadata done = model.completedDownloadMetadata();
                if (navigation != null) {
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
        } else if (state.searching || ((state.loadingHistory || !state.historyLoaded)
                && state.messages.isEmpty() && callHistory.isEmpty())) {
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
            View bubble = child == null ? null : child.findViewById(R.id.chat_message_bubble);
            if (bubble != null && child.getVisibility() == View.VISIBLE && row.message != null
                    && child.getTop() + bubble.getBottom() > list.getPaddingTop()
                    && child.getTop() + bubble.getTop() < list.getHeight() - list.getPaddingBottom()) {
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
                    if (!closed && model.snapshot().active && !model.hasVoiceUpload() && !voice.active()) {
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
        ChatActions.Command command = ChatActions.toggleReaction(message, emoji);
        sheet.reaction(emoji, label, command.kind == ChatActions.Kind.UNREACT, () -> runAction(command));
    }

    private void runAction(ChatActions.Command command) {
        if (closed || features == null || !model.snapshot().active) return;
        model.performAction(features, command);
    }

    private void pickForwardTarget(ChatMessage message) {
        if (closed || navigation == null || features == null || !model.snapshot().active
                || message.recalled || message.type == ChatMessage.Type.POLL) return;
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
        if (closed || features == null || !model.snapshot().active || model.hasVoiceUpload() || voice.active()) return;
        model.uploadAttachment(context.getApplicationContext().getContentResolver(), uri, features,
                conversationId, messageInput.getText().toString(), replyToMessageId);
        clearReply();
    }

    private final Runnable dateChanged = this::refreshMessageTimes;

    private void refreshMessageTimes() {
        main.removeCallbacks(dateChanged);
        if (closed) return;
        adapter.refreshTimes();
        java.time.ZonedDateTime now = java.time.ZonedDateTime.now();
        java.time.ZonedDateTime midnight = now.toLocalDate().plusDays(1).atStartOfDay(now.getZone());
        main.postDelayed(dateChanged, java.time.Duration.between(now, midnight).toMillis() + 1);
    }

    @Override public void onResume(@NonNull LifecycleOwner owner) {
        if (!closed && gallery != null) gallery.refresh();
    }

    @Override public void onStart(@NonNull LifecycleOwner owner) {
        if (closed) return;
        session.start();
        checkRoom(model.snapshot().messages, false);
        refreshMessageTimes();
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
        stopRoomCheck();
        main.removeCallbacks(checkOffline);
        offlineSince = -1;
        replies.cancel();
        messageSwipes.reset();
        connectivitySubscription.close();
        connectivitySubscription = Subscription.NONE;
        main.removeCallbacks(typingStop);
        typingSent = false;
        main.removeCallbacks(refreshTypingIndicator);
        main.removeCallbacks(dateChanged);
        pendingAudio = null;
        voice.cancel();
        media.close();
        playback.release();
        session.stop();
    }

    @Override public void onDestroy(@NonNull LifecycleOwner owner) { close(); }

    @Override public void close() {
        if (closed) return;
        stopRoomCheck();
        int first = layoutManager.findFirstVisibleItemPosition();
        View row = layoutManager.findViewByPosition(first);
        if (!displayedQuery.isEmpty()) {
            model.scrollAnchor = historyAnchor;
            model.scrollOffset = historyOffset;
        } else if (row != null && first >= 0 && first < adapter.getItemCount()) {
            model.scrollAnchor = adapter.getCurrentList().get(first).stableKey;
            model.scrollOffset = row.getTop() - list.getPaddingTop();
        }
        main.removeCallbacks(hideVoiceNotice);
        connectivitySubscription.close();
        main.removeCallbacks(checkOffline);
        connectivitySubscription = Subscription.NONE;
        main.removeCallbacks(typingStop);
        typingSent = false;
        main.removeCallbacks(refreshTypingIndicator);
        main.removeCallbacks(dateChanged);
        replies.cancel();
        closed = true;
        if (gallery != null) gallery.close();
        messageInput.setOnClickListener(null);
        messageInput.setOnFocusChangeListener(null);
        dismissActions();
        voice.close();
        media.close();
        playback.release();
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
        messageSwipes.close();
        list.clearOnScrollListeners();
        list.setAdapter(null);
        pinsList.setAdapter(null);
        pinsAdapter.setActions(null);
        adapter.setActions(null);
        searchInput.setOnEditorActionListener(null);
        pinsButton.setOnClickListener(null);
        root.findViewById(R.id.chat_reply_cancel).setOnClickListener(null);
        root.findViewById(R.id.chat_reply_panel).setOnClickListener(null);
        composerImage.close();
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
        if (root.getParent() instanceof ViewGroup) ((ViewGroup) root.getParent()).removeView(root);
    }
}
