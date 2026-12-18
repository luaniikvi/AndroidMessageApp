package com.example.androidmessageapp.feature.chat.ui;

import android.os.Handler;
import android.os.Looper;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;
import com.example.androidmessageapp.feature.chat.data.ChatRepository;
import com.example.androidmessageapp.feature.chat.data.ChatActions;
import com.example.androidmessageapp.feature.chat.data.ChatFeatureApi;
import com.example.androidmessageapp.feature.chat.data.Subscription;
import com.example.androidmessageapp.feature.chat.model.ChatSnapshot;
import com.example.androidmessageapp.feature.chat.data.AttachmentModels;
import com.example.androidmessageapp.feature.chat.data.AttachmentTransfer;
import com.example.androidmessageapp.feature.chat.model.ChatMessage;
import com.example.androidmessageapp.feature.chat.platform.VoiceRecordingRules;
import java.io.File;
import java.io.FileInputStream;
import java.util.List;

/** One instance per conversation/session, shared by surfaces via their host's ViewModelStore.
 * Holds no View, Activity, navigation callback or LifecycleOwner. */
public final class ChatViewModel extends ViewModel {
    // Scoped by ChatEntry to this room and session generation.
    String scrollAnchor;
    int scrollOffset;
    private final ChatRepository.Conversation conversation;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final MutableLiveData<ChatSnapshot> state = new MutableLiveData<>();
    private Subscription observation = Subscription.NONE;
    private volatile boolean cleared;
    private volatile long transferEpoch;
    private com.example.androidmessageapp.feature.chat.data.AttachmentCoordinator.Operation<?> transfer;
    private com.example.androidmessageapp.feature.chat.data.AppPrivateTempDestination downloadDestination;
    private boolean downloading;
    private File voiceUpload;

    boolean hasVoiceUpload() { return voiceUpload != null; }

    private void clearVoiceUpload() {
        if (voiceUpload != null) voiceUpload.delete();
        voiceUpload = null;
    }
    private com.example.androidmessageapp.feature.chat.data.AttachmentModels.Metadata downloadedMetadata;
    /** Returns session-bound output on demand; never emits a replayable navigation effect. */
    public java.io.File completedDownload() {
        return snapshot().active && downloadedMetadata != null && downloadDestination != null
                ? downloadDestination.committedFile() : null;
    }
    public com.example.androidmessageapp.feature.chat.data.AttachmentModels.Metadata completedDownloadMetadata() {
        return snapshot().active ? downloadedMetadata : null;
    }
    public boolean isDownloading() { return downloading; }
    public static final class TransferState {
        public final int percent;
        public final boolean running;
        public final com.example.androidmessageapp.feature.chat.data.ChatFailure failure;
        TransferState(int percent, boolean running,
                com.example.androidmessageapp.feature.chat.data.ChatFailure failure) {
            this.percent = percent; this.running = running; this.failure = failure;
        }
    }
    private final MutableLiveData<TransferState> transferState = new MutableLiveData<>();
    public LiveData<TransferState> transferState() { return transferState; }

    public void cancelTransfer() {
        transferEpoch++;
        clearVoiceUpload();
        downloadedMetadata = null;
        if (transfer != null) transfer.close();
        transfer = null;
        com.example.androidmessageapp.feature.chat.data.AppPrivateTempDestination destination = downloadDestination;
        downloadDestination = null;
        if (destination != null) java.util.concurrent.ForkJoinPool.commonPool()
                .execute(destination::deletePrivateOutput);
        transferState.setValue(null);
    }

    public void retryTransfer() {
        TransferState current = transferState.getValue();
        if (snapshot().active && current != null && current.failure != null
                && current.failure.canRetryAt(java.time.Instant.now()) && transfer != null) {
            if (transfer.retry()) transferState.setValue(new TransferState(0, true, null));
        }
    }

    /** Only an application-private cache directory is supplied by the View. */
    public void downloadAttachment(java.io.File privateDirectory, String attachmentId,
            com.example.androidmessageapp.feature.chat.data.AttachmentApi api) {
        cancelTransfer();
        if (!snapshot().active) return;
        downloading = true;
        final long epoch = transferEpoch;
        transferState.setValue(new TransferState(0, true, null));
        java.util.concurrent.ForkJoinPool.commonPool().execute(() -> {
            try {
                com.example.androidmessageapp.feature.chat.data.AppPrivateTempDestination destination =
                        new com.example.androidmessageapp.feature.chat.data.AppPrivateTempDestination(privateDirectory);
                main.post(() -> {
                    if (!transferActive(epoch)) return;
                    downloadDestination = destination;
                    com.example.androidmessageapp.feature.chat.data.AttachmentCoordinator coordinator =
                            new com.example.androidmessageapp.feature.chat.data.AttachmentCoordinator(api,
                                    conversationScope(), java.util.concurrent.ForkJoinPool.commonPool(),
                                    () -> transferActive(epoch));
                    transfer = coordinator.download(attachmentId, destination,
                            progress -> main.post(() -> {
                                if (transferActive(epoch)) transferState.setValue(new TransferState(
                                        progress.total <= 0 ? 0 : (int) Math.min(100,
                                                progress.bytes * 100 / progress.total), true, null));
                            }), new com.example.androidmessageapp.feature.chat.data.AttachmentCoordinator.Result<
                                    com.example.androidmessageapp.feature.chat.data.AttachmentModels.DownloadResult>() {
                                @Override public void onSuccess(
                                        com.example.androidmessageapp.feature.chat.data.AttachmentModels.DownloadResult result) {
                                    main.post(() -> {
                                        if (transferActive(epoch)) {
                                            transfer = null;
                                            downloadedMetadata = result.metadata;
                                            transferState.setValue(new TransferState(100, false, null));
                                        }
                                    });
                                }
                                @Override public void onFailure(
                                        com.example.androidmessageapp.feature.chat.data.ChatFailure failure) {
                                    transferFailed(epoch, failure);
                                }
                            });
                    transfer.start();
                });
            } catch (RuntimeException exception) {
                transferFailed(epoch, new com.example.androidmessageapp.feature.chat.data.ChatFailure("INVALID_CONTENT"));
            }
        });
    }

    /** Resolver belongs to the application, never an Activity; all provider work is off-main. */
    public void uploadAttachment(android.content.ContentResolver resolver, android.net.Uri uri,
            ChatFeatureApi api, String conversationId, String caption, String reply) {
        cancelTransfer();
        downloading = false;
        if (!snapshot().active) return;
        final long epoch = transferEpoch;
        transferState.setValue(new TransferState(0, true, null));
        java.util.concurrent.ForkJoinPool.commonPool().execute(() -> {
            try {
                if (uri == null || !"content".equals(uri.getScheme())) throw new IllegalArgumentException();
                String mime = resolver.getType(uri);
                String name = null;
                long size = -1;
                try (android.database.Cursor cursor = resolver.query(uri,
                        new String[] { android.provider.OpenableColumns.DISPLAY_NAME,
                                android.provider.OpenableColumns.SIZE }, null, null, null)) {
                    if (cursor != null && cursor.moveToFirst()) {
                        int n = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME);
                        int z = cursor.getColumnIndex(android.provider.OpenableColumns.SIZE);
                        if (n >= 0) name = cursor.getString(n);
                        if (z >= 0 && !cursor.isNull(z)) size = cursor.getLong(z);
                    }
                }
                com.example.androidmessageapp.feature.chat.data.AttachmentModels.UploadRequest request =
                        new com.example.androidmessageapp.feature.chat.data.AttachmentModels.UploadRequest(
                                com.example.androidmessageapp.feature.chat.model.ChatMessage.Purpose.CHAT,
                                conversationId, name, mime, size);
                com.example.androidmessageapp.feature.chat.data.ContentUriSource source =
                        new com.example.androidmessageapp.feature.chat.data.ContentUriSource(resolver, uri, mime, size);
                main.post(() -> startUpload(epoch, api, request, source, caption, reply));
            } catch (RuntimeException failure) {
                transferFailed(epoch, new com.example.androidmessageapp.feature.chat.data.ChatFailure("INVALID_CONTENT"));
            }
        });
    }

    /** Keep the private draft for retries and configuration changes until success or cancellation. */
    void uploadVoice(File file, String name, ChatFeatureApi api, String conversationId, String reply) {
        cancelTransfer();
        if (!snapshot().active) {
            file.delete();
            return;
        }
        downloading = false;
        voiceUpload = file;
        transferState.setValue(new TransferState(0, true, null));
        AttachmentModels.UploadRequest request = new AttachmentModels.UploadRequest(
                ChatMessage.Purpose.CHAT, conversationId, name, VoiceRecordingRules.MIME, file.length());
        startUpload(transferEpoch, api, request, () -> new FileInputStream(file), null, reply);
    }

    private void startUpload(long epoch, ChatFeatureApi api, AttachmentModels.UploadRequest request,
            AttachmentTransfer.Source source, String caption, String reply) {
        if (!transferActive(epoch)) return;
        com.example.androidmessageapp.feature.chat.data.AttachmentCoordinator coordinator =
                new com.example.androidmessageapp.feature.chat.data.AttachmentCoordinator(api,
                        conversationScope(), java.util.concurrent.ForkJoinPool.commonPool(),
                        () -> transferActive(epoch));
        transfer = coordinator.upload(request, source, progress -> main.post(() -> {
            if (transferActive(epoch)) transferState.setValue(new TransferState(
                    progress.total <= 0 ? 0 : (int) Math.min(100,
                            progress.bytes * 100 / progress.total), true, null));
        }), new com.example.androidmessageapp.feature.chat.data.AttachmentCoordinator.Result<
                com.example.androidmessageapp.feature.chat.data.AttachmentModels.Metadata>() {
            @Override public void onSuccess(
                    com.example.androidmessageapp.feature.chat.data.AttachmentModels.Metadata metadata) {
                main.post(() -> {
                    if (!transferActive(epoch)) return;
                    transfer = null;
                    transferEpoch++;
                    clearVoiceUpload();
                    transferState.setValue(null);
                    sendFile(api, java.util.Collections.singletonList(metadata.id), caption, reply);
                    if (snapshot().draft.equals(caption)) draft("");
                });
            }
            @Override public void onFailure(
                    com.example.androidmessageapp.feature.chat.data.ChatFailure failure) {
                transferFailed(epoch, failure);
            }
        });
        transfer.start();
    }

    private boolean transferActive(long epoch) {
        return !cleared && transferEpoch == epoch && snapshot().active;
    }

    private void transferFailed(long epoch, com.example.androidmessageapp.feature.chat.data.ChatFailure failure) {
        main.post(() -> {
            if (transferActive(epoch)) transferState.setValue(new TransferState(0, false, failure));
        });
    }

    public ChatViewModel(ChatRepository.Conversation conversation) {
        this.conversation = java.util.Objects.requireNonNull(conversation);
        state.setValue(conversation.snapshot());
        if (conversation.snapshot().active) {
            observation = conversation.observe(ignored -> {
                // Resolve again at delivery: a queued callback must not expose pre-logout state.
                main.post(() -> {
                    if (!cleared) {
                        if (!conversation.snapshot().active) {
                            cancelTransfer();
                            actionEpoch++;
                            actionFailure.setValue(null);
                        }
                        state.setValue(conversation.snapshot());
                    }
                });
            });
        }
    }

    public LiveData<ChatSnapshot> state() { return state; }
    public ChatSnapshot snapshot() { return conversation.snapshot(); }
    public com.example.androidmessageapp.feature.chat.data.SessionScope conversationScope() {
        return conversation.sessionScope();
    }
    public void draft(String text) {
        if (snapshot().active) conversation.saveDraft(text);
    }
    public void send(String text, String replyTo) {
        sendFromComposer(text, replyTo);
    }

    /** Match an intentional send to the row's stable key across pending and acknowledged states. */
    String sendFromComposer(String text, String replyTo) {
        if (!snapshot().active) return null;
        String sender = conversationScope().userId;
        String clientId = conversation.sendText(text, replyTo);
        return sender + ":" + clientId;
    }
    public void refresh() {
        if (snapshot().active) conversation.refreshLatest();
    }
    public void older() {
        if (snapshot().active) conversation.loadOlder();
    }
    public void search(String query) {
        if (snapshot().active) conversation.search(query);
    }
    public void moreSearch() {
        if (snapshot().active) conversation.loadMoreSearch();
    }

    /** Loads the full pin list; independent of the currently visible history page. */
    public void pins() {
        if (snapshot().active) conversation.refreshPins();
    }
    public void retry(String clientMessageId) {
        if (snapshot().active) conversation.retry(clientMessageId);
    }

    /** Explicit user discard of a permanently failed row; never available while uncertain. */
    public void discard(String clientMessageId) {
        if (snapshot().active) conversation.discard(clientMessageId);
    }
    public static final class ActionFailure {
        public final com.example.androidmessageapp.feature.chat.data.ChatFailure failure;
        private final ChatActions.Api api;
        private final ChatActions.Command command;
        ActionFailure(ChatActions.Api api, ChatActions.Command command,
                com.example.androidmessageapp.feature.chat.data.ChatFailure failure) {
            this.api = api; this.command = command; this.failure = failure;
        }
    }
    private long actionEpoch;
    private final MutableLiveData<ActionFailure> actionFailure = new MutableLiveData<>();
    public LiveData<ActionFailure> actionFailure() { return actionFailure; }

    public void performAction(ChatActions.Api api, ChatActions.Command command) {
        if (cleared || !snapshot().active) return;
        long epoch = ++actionEpoch;
        actionFailure.setValue(null);
        conversation.perform(api, command, failure -> main.post(() -> {
            if (!cleared && snapshot().active && epoch == actionEpoch) {
                actionFailure.setValue(new ActionFailure(api, command, failure));
            }
        }));
    }

    public void retryAction() {
        ActionFailure current = actionFailure.getValue();
        if (current != null && current.failure.canRetryAt(java.time.Instant.now())) {
            // Reuse the immutable command, including the uncertain forward's idempotency key.
            performAction(current.api, current.command);
        }
    }
    public void sendFile(ChatFeatureApi api, List<String> attachmentIds, String caption,
            String replyToMessageId) {
        if (snapshot().active) conversation.sendFile(api, attachmentIds, caption, replyToMessageId);
    }

    @Override protected void onCleared() {
        cancelTransfer();
        cleared = true;
        observation.close();
        main.removeCallbacksAndMessages(null);
    }
}
