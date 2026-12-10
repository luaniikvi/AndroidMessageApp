package com.example.androidmessageapp.chat.view;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.lifecycle.DefaultLifecycleObserver;
import androidx.lifecycle.LifecycleOwner;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.example.androidmessageapp.R;
import com.example.androidmessageapp.chat.data.Subscription;
import com.example.androidmessageapp.chat.data.AttachmentCoordinator;
import com.example.androidmessageapp.chat.data.AttachmentModels;
import com.example.androidmessageapp.chat.data.AttachmentTransfer;
import com.example.androidmessageapp.chat.data.ChatActions;
import com.example.androidmessageapp.chat.data.ChatFeatureApi;
import com.example.androidmessageapp.chat.data.ContentUriSource;
import com.example.androidmessageapp.chat.models.ChatMessage;
import com.example.androidmessageapp.chat.models.ChatSnapshot;
import com.example.androidmessageapp.chat.models.MessageRow;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.Arrays;
import java.util.concurrent.ForkJoinPool;

/** Lifecycle-bound view. It owns view listeners and one visibility lease, never repository data. */
public final class ChatSurface implements DefaultLifecycleObserver, AutoCloseable {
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
    private final Button attach;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Subscription[] pickerRequest = { Subscription.NONE };
    private AttachmentCoordinator.Operation<?> transfer;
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
        attach.setVisibility(features != null && navigation != null ? View.VISIBLE : View.GONE);
        layoutManager = new LinearLayoutManager(context);
        layoutManager.setStackFromEnd(true);
        list.setLayoutManager(layoutManager);
        list.setAdapter(adapter);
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
        observer = this::render;
        lifecycleOwner.getLifecycle().addObserver(this);
        model.state().observe(lifecycleOwner, observer);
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
        java.util.concurrent.atomic.AtomicBoolean consumed = new java.util.concurrent.atomic.AtomicBoolean();
        Subscription request = navigation.pickConversation(requestId, selected -> {
            if (consumed.compareAndSet(false, true)) main.post(() -> {
                pickerRequest[0].close(); pickerRequest[0] = Subscription.NONE;
                if (!closed && selected != null) navigation.conversationPicked(requestId, selected);
            });
        });
        Subscription checked = request == null ? Subscription.NONE : request;
        if (consumed.get()) checked.close(); else pickerRequest[0] = checked;
    }

    private void render(ChatSnapshot state) {
        if (closed) return;
        if (!state.active) {
            status.setText(R.string.chat_session_ended);
            status.setVisibility(View.VISIBLE);
            send.setEnabled(false); messageInput.setEnabled(false); search.setEnabled(false);
            refresh.setEnabled(false); group.setEnabled(false); picker.setEnabled(false);
            audio.setEnabled(false); video.setEnabled(false); attach.setEnabled(false);
            if (transfer != null) { transfer.close(); transfer = null; }
            // Revocation/logout must remove the old account's rows and draft from the View.
            messageInput.setText(""); searchInput.setText(""); replyLabel.setText("");
            replyLabel.setVisibility(View.GONE); replyToMessageId = null;
            firstRender = true;
            adapter.submitList(Collections.emptyList());
            session.stop();
            return;
        }
        messageInput.setEnabled(true); send.setEnabled(true); search.setEnabled(true);
        group.setEnabled(true); picker.setEnabled(true); audio.setEnabled(true); video.setEnabled(true);
        attach.setEnabled(features != null && navigation != null);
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
            if (firstRender && !rows.isEmpty()) list.scrollToPosition(rows.size() - 1);
            else if (preservedAnchor != null) {
                int position = adapter.positionOf(preservedAnchor);
                if (position >= 0) layoutManager.scrollToPositionWithOffset(position, preservedOffset);
            }
            firstRender = false;
            publishVisibleRows();
        });
        renderStatus(state);
    }

    private List<MessageRow> searchRows(ChatSnapshot state) {
        List<MessageRow> rows = new ArrayList<>();
        for (ChatMessage message : state.searchResults) rows.add(MessageRow.sent(message));
        return rows;
    }

    private void renderStatus(ChatSnapshot state) {
        if (transferNotice != null) {
            boolean canRetryTransfer = transfer != null
                    && transfer.snapshot().state == AttachmentCoordinator.State.FAILED;
            status.setText(canRetryTransfer
                    ? context.getString(R.string.chat_transfer_retry) : transferNotice);
            status.setVisibility(View.VISIBLE);
            refresh.setVisibility(View.GONE);
            status.setOnClickListener(canRetryTransfer ? ignored -> {
                if (transfer != null) transfer.retry();
            } : null);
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
            menu.getMenu().add(R.string.chat_recall).setOnMenuItemClickListener(item -> {
                runAction(ChatActions.command(ChatActions.Kind.RECALL, message, null, null));
                return true;
            });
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
        model.perform(features, command, failure -> main.post(() -> {
            if (!closed && failure != null) {
                transferNotice = context.getString(R.string.chat_action_failed);
                renderStatus(model.snapshot());
            }
        }));
    }

    private void pickForwardTarget(ChatMessage message) {
        if (closed || navigation == null || features == null) return;
        pickerRequest[0].close();
        String requestId = UUID.randomUUID().toString();
        java.util.concurrent.atomic.AtomicBoolean consumed = new java.util.concurrent.atomic.AtomicBoolean();
        Subscription request = navigation.pickConversation(requestId, selected -> {
            if (consumed.compareAndSet(false, true)) main.post(() -> {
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
        java.util.concurrent.atomic.AtomicBoolean consumed = new java.util.concurrent.atomic.AtomicBoolean();
        Subscription request = navigation.pickAttachment(requestId, uri -> {
            if (consumed.compareAndSet(false, true)) main.post(() -> {
                pickerRequest[0].close(); pickerRequest[0] = Subscription.NONE;
                if (!closed && uri != null) uploadAttachment(uri);
            });
        });
        Subscription checked = request == null ? Subscription.NONE : request;
        if (consumed.get()) checked.close(); else pickerRequest[0] = checked;
    }

    private void uploadAttachment(Uri uri) {
        if (closed || features == null || !"content".equals(uri.getScheme())) return;
        String mime = context.getContentResolver().getType(uri);
        String name = null;
        long size = -1;
        try (Cursor cursor = context.getContentResolver().query(uri,
                new String[] { OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE }, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                int sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE);
                if (nameIndex >= 0) name = cursor.getString(nameIndex);
                if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) size = cursor.getLong(sizeIndex);
            }
        } catch (RuntimeException ignored) { }
        if (name == null || size < 0 || size > AttachmentTransfer.MAX_BYTES) {
            transferNotice = context.getString(R.string.chat_transfer_failed);
            renderStatus(model.snapshot());
            return;
        }
        final String caption = messageInput.getText().toString();
        final String reply = replyToMessageId;
        try {
            AttachmentModels.UploadRequest request = new AttachmentModels.UploadRequest(
                    ChatMessage.Purpose.CHAT, conversationId, name, mime, size);
            ContentUriSource source = new ContentUriSource(context.getContentResolver(), uri, mime, size);
            AttachmentCoordinator coordinator = new AttachmentCoordinator(features,
                    model.snapshot().active ? conversationScope() : null, ForkJoinPool.commonPool(),
                    () -> !closed && model.snapshot().active);
            transferNotice = context.getString(R.string.chat_uploading, 0);
            AttachmentCoordinator.Operation<AttachmentModels.Metadata> operation = coordinator.upload(
                    request, source, progress -> main.post(() -> updateProgress(progress)),
                    new AttachmentCoordinator.Result<AttachmentModels.Metadata>() {
                        @Override public void onSuccess(AttachmentModels.Metadata metadata) {
                            main.post(() -> {
                                if (closed || !model.snapshot().active) return;
                                transfer = null; transferNotice = null;
                                model.sendFile(features, Arrays.asList(metadata.id), caption, reply);
                                if (messageInput.getText().toString().equals(caption)) messageInput.setText("");
                                replyToMessageId = null; replyLabel.setVisibility(View.GONE);
                                renderStatus(model.snapshot());
                            });
                        }
                        @Override public void onFailure(com.example.androidmessageapp.chat.data.ChatFailure failure) {
                            main.post(() -> {
                                if (!closed) {
                                    transferNotice = context.getString(R.string.chat_transfer_failed);
                                    renderStatus(model.snapshot());
                                }
                            });
                        }
                    });
            transfer = operation;
            operation.start();
        } catch (RuntimeException exception) {
            transferNotice = context.getString(R.string.chat_transfer_failed);
            renderStatus(model.snapshot());
        }
    }

    private com.example.androidmessageapp.chat.data.SessionScope conversationScope() {
        return model.conversationScope();
    }

    private void updateProgress(AttachmentTransfer.Progress progress) {
        if (closed) return;
        int percent = progress.total <= 0 ? 0 : (int) Math.min(100, progress.bytes * 100 / progress.total);
        transferNotice = context.getString(R.string.chat_uploading, percent);
        renderStatus(model.snapshot());
    }

    @Override public void onStart(@NonNull LifecycleOwner owner) {
        if (closed) return;
        session.start();
        ChatSnapshot state = model.snapshot();
        if (state.active && !state.historyLoaded && !state.loadingHistory) model.refresh();
        publishVisibleRows();
    }

    @Override public void onStop(@NonNull LifecycleOwner owner) { session.stop(); }

    @Override public void onDestroy(@NonNull LifecycleOwner owner) { close(); }

    @Override public void close() {
        if (closed) return;
        closed = true;
        pickerRequest[0].close(); pickerRequest[0] = Subscription.NONE;
        if (transfer != null) { transfer.close(); transfer = null; }
        if (owner != null) {
            model.state().removeObserver(observer);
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
        if (root.getParent() instanceof ViewGroup) ((ViewGroup) root.getParent()).removeView(root);
    }
}
