package com.example.androidmessageapp.feature.chat.data;

import com.example.androidmessageapp.feature.chat.model.ChatMessage;
import com.example.androidmessageapp.feature.chat.model.ChatSnapshot;
import com.example.androidmessageapp.feature.chat.model.ChatValues;
import com.example.androidmessageapp.feature.chat.model.MessagePage;
import com.example.androidmessageapp.feature.chat.model.MessageRow;
import com.example.androidmessageapp.feature.chat.model.SendTextRequest;
import com.example.androidmessageapp.feature.chat.model.SendFileRequest;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

/**
 * Single source of truth shared by chat surfaces during one authenticated session.
 * This core deliberately stores no disk data or token and does not use the legacy unscoped DB.
 * All API starts use ioExecutor. Observer delivery uses notificationExecutor (Android main).
 * Public operations and callbacks serialize on the repository monitor; no blocking I/O is allowed
 * in callbacks/Subscription.close(). A new activation invalidates even same-user old handles.
 */
public final class ChatRepository implements AutoCloseable {
    public static ChatMessage cachedMessage(String id,
            com.example.androidmessageapp.feature.chat.data.offline.OfflineChatStore.Message message) {
        ArrayList<ChatMessage.Attachment> attachments = new ArrayList<>();
        for (com.example.androidmessageapp.feature.chat.data.offline.OfflineChatStore.Attachment attachment
                : message.attachments) {
            attachments.add(new ChatMessage.Attachment(attachment.id, ChatMessage.Purpose.CHAT,
                    attachment.fileName, attachment.mimeType, attachment.sizeBytes,
                    attachment.createdAt));
        }
        ChatMessage.Type type = message.kind == com.example.androidmessageapp.feature.chat.data.offline
                .OfflineChatStore.Kind.FILE ? ChatMessage.Type.FILE : ChatMessage.Type.TEXT;
        return new ChatMessage(message.id, message.clientMessageId, id, message.senderId,
                message.sequence, type, message.text, attachments, null,
                message.replySenderId == null ? null : new ChatMessage.ReplyPreview(
                        message.replyToMessageId, message.replySenderId, null, type, false),
                false, message.recalled, Collections.emptyList(), false,
                new ChatMessage.ReceiptCounts(0, 0, 0), message.createdAt, 1L, message.groupCall);
    }
    public static final int PAGE_SIZE = 30;
    private final ChatApi api;
    private final Executor ioExecutor;
    private final Executor notificationExecutor;
    private final Clock clock;
    /** Durable, account-scoped draft/pending/history store; null keeps the RAM-only behaviour. */
    private final com.example.androidmessageapp.feature.chat.data.offline.OfflineChatStore offline;
    /** Origin used as the (server, user, conversation) namespace key for the offline store. */
    private final String serverId;
    private final Map<String, Conversation> conversations = new HashMap<>();
    private SessionScope session;
    private long generation;

    public ChatRepository(ChatApi api, Executor ioExecutor, Executor notificationExecutor, Clock clock) {
        this(api, ioExecutor, notificationExecutor, clock, null, null);
    }

    public ChatRepository(ChatApi api, Executor ioExecutor, Executor notificationExecutor, Clock clock,
            com.example.androidmessageapp.feature.chat.data.offline.OfflineChatStore offline, String serverId) {
        this.api = Objects.requireNonNull(api);
        this.ioExecutor = Objects.requireNonNull(ioExecutor);
        this.notificationExecutor = Objects.requireNonNull(notificationExecutor);
        this.clock = Objects.requireNonNull(clock);
        this.offline = offline;
        this.serverId = serverId;
    }

    /** N3 must call on login/account replacement, and close() immediately on logout/revocation. */
    public synchronized SessionScope activateSession(String userId) {
        String validated = ChatValues.id(userId);
        close();
        session = new SessionScope(validated, ++generation);
        return session;
    }

    public synchronized Conversation conversation(SessionScope expected, String conversationId) {
        requireSession(expected);
        String id = ChatValues.id(conversationId);
        return conversations.computeIfAbsent(id, key -> new Conversation(expected, key));
    }

    /**
     * Explicit re-authorization for a room the server removed and later re-added in the same
     * session. Callers MUST first confirm fresh membership through an authenticated metadata call;
     * this never runs from conversation()/lookup. A still-fenced handle has already discarded its
     * ledger, draft, outbox and observers, and is replaced by a fresh empty handle so no stale data
     * is resurrected. An already-active handle is returned unchanged.
     */
    public synchronized Conversation reauthorizeConversation(SessionScope expected, String conversationId) {
        requireSession(expected);
        String id = ChatValues.id(conversationId);
        Conversation existing = conversations.get(id);
        if (existing != null && existing.active()) {
            return existing;
        }
        Conversation fresh = new Conversation(expected, id);
        conversations.put(id, fresh);
        return fresh;
    }

    @Override
    public synchronized void close() {
        String userId = null;
        if (session != null) {
            userId = session.userId;
            session.invalidate();
        }
        List<Conversation> previous = new ArrayList<>(conversations.values());
        conversations.clear();
        for (Conversation conversation : previous) {
            conversation.invalidate();
        }
        if (userId != null) clearOfflineAccount(userId);
        session = null;
    }

    /** Removes every conversation file owned by the account that just logged out. The store
     * itself stays open (application-owned) so a later login can reuse it. */
    private void clearOfflineAccount(String userId) {
        if (offline == null || serverId == null) return;
        offline.clearAccount(serverId, userId, new com.example.androidmessageapp.feature.chat.data.offline
                .OfflineChatStore.Callback<Void>() {
            @Override public void onSuccess(Void ignored) { }
            @Override public void onFailure(com.example.androidmessageapp.feature.chat.data.offline
                    .OfflineChatStore.Failure failure) { }
        });
    }

    private void requireSession(SessionScope expected) {
        if (session == null || session != expected || !session.valid()) {
            throw new IllegalStateException("Inactive chat session");
        }
    }

    public synchronized boolean isActive(SessionScope expected) {
        return session != null && session == expected && session.valid();
    }

    /** Metadata for HttpAttachmentApi from authoritative rows in this activation only.
     * No outbox/upload cache or caller-provided URL is trusted. The download endpoint still
     * rechecks server membership; this lookup supplies bounded size/MIME, not authorization.
     * Resolve on each download so recall, room revocation and account replacement take effect.
     */
    public synchronized AttachmentModels.Metadata attachmentMetadata(SessionScope expected, String attachmentId) {
        String id = ChatValues.id(attachmentId);
        if (!isActive(expected)) return null;
        for (Conversation conversation : conversations.values()) {
            if (!conversation.active()) continue;
            for (ChatMessage message : conversation.ledger.ordered()) {
                if (message.recalled || message.type != ChatMessage.Type.FILE) continue;
                for (ChatMessage.Attachment attachment : message.attachments) {
                    if (id.equals(attachment.id)) {
                        return new AttachmentModels.Metadata(attachment.id, attachment.purpose,
                                attachment.fileName, attachment.mimeType, attachment.sizeBytes,
                                attachment.createdAt);
                    }
                }
            }
        }
        return null;
    }

    /** Used by the authenticated realtime coordinator after server revocation. */
    public synchronized void revokeConversation(SessionScope expected, String id) {
        if (isActive(expected)) {
            conversation(expected, id).invalidate();
        }
    }

    public final class Conversation {
        public final String id;
        private final SessionScope scope;
        private MessageLedger ledger;
        private final Map<String, Outgoing> outbox = new LinkedHashMap<>();
        private final Map<String, FileOutgoing> fileOutbox = new LinkedHashMap<>();
        private final Set<RequestSlot<?>> requests = new LinkedHashSet<>();
        private final List<Observation> observations = new ArrayList<>();
        private String draft = "";
        // An empty composer can mean the user cleared or sent a message while restore was pending.
        private boolean draftEdited;
        private boolean valid = true;
        private boolean historyLoaded;
        private final Map<String, ChatMessage> cachedMessages = new LinkedHashMap<>();
        private String olderCursor;
        private RequestSlot<MessagePage> historyRequest;
        private ChatFailure historyFailure;
        private boolean failedOlderPage;
        private String query = "";
        private final Set<String> searchIds = new LinkedHashSet<>();
        private boolean searchLoaded;
        private String searchCursor;
        private RequestSlot<MessagePage> searchRequest;
        private ChatFailure searchFailure;
        private final List<ChatMessage> pins = new ArrayList<>();
        private boolean pinsLoaded;
        private String pinsCursor;
        private RequestSlot<MessagePage> pinsRequest;
        private ChatFailure pinsFailure;

        private Conversation(SessionScope scope, String id) {
            this.scope = scope;
            this.id = id;
            ledger = new MessageLedger(id);
            restore();
        }

        /** Loads the durable draft/pending/history for this account scope, once per activation.
         * Callbacks marshal state changes to the main thread; a corrupt/failed store leaves the
         * RAM-only view intact and is surfaced as a recoverable history failure. */
        private void restore() {
            if (offline == null) return;
            final com.example.androidmessageapp.feature.chat.data.offline.OfflineChatStore.Scope key = offlineScope();
            offline.load(key, new com.example.androidmessageapp.feature.chat.data.offline.OfflineChatStore.Callback<
                    com.example.androidmessageapp.feature.chat.data.offline.OfflineChatStore.Snapshot>() {
                @Override public void onSuccess(
                        com.example.androidmessageapp.feature.chat.data.offline.OfflineChatStore.Snapshot value) {
                    notificationExecutor.execute(() -> applyRecovered(value));
                }
                @Override public void onFailure(com.example.androidmessageapp.feature.chat.data.offline
                        .OfflineChatStore.Failure failure) {
                    notificationExecutor.execute(() -> {
                        synchronized (ChatRepository.this) {
                            if (!active()) return;
                            historyFailure = new ChatFailure(
                                    failure == null ? "STORAGE_FAILURE" : "STORAGE_" + failure.code);
                            publish();
                        }
                    });
                }
            });
        }

        private void applyRecovered(
                com.example.androidmessageapp.feature.chat.data.offline.OfflineChatStore.Snapshot value) {
            synchronized (ChatRepository.this) {
                if (!active() || value == null) return;
                // Start with one window even when disk holds several pages. A late disk
                // response must not append stale rows below an authoritative HTTP page.
                int start = historyLoaded ? value.history.size() : Math.max(0, value.history.size() - PAGE_SIZE);
                for (int index = start; index < value.history.size(); index++) {
                    com.example.androidmessageapp.feature.chat.data.offline.OfflineChatStore.Message message = value.history.get(index);
                    if (ledger.byId(message.id) == null) cachedMessages.put(message.id, cachedMessage(id, message));
                }
                if (!draftEdited && draft.isEmpty() && !value.draft.isEmpty()) draft = value.draft;
                List<Outgoing> resumed = new ArrayList<>();
                List<FileOutgoing> resumedFiles = new ArrayList<>();
                for (com.example.androidmessageapp.feature.chat.data.offline.OfflineChatStore.Command command
                        : value.pending) {
                    if (outbox.containsKey(command.clientMessageId)
                            || fileOutbox.containsKey(command.clientMessageId)) continue;
                    if (ledger.ordered().stream().anyMatch(message -> scope.userId.equals(message.senderId)
                            && command.clientMessageId.equals(message.clientMessageId))) continue;
                    if (command.kind == com.example.androidmessageapp.feature.chat.data.offline
                            .OfflineChatStore.Kind.TEXT) {
                        Outgoing outgoing = new Outgoing(new SendTextRequest(
                                command.clientMessageId, command.text, command.replyToMessageId));
                        outbox.put(command.clientMessageId, outgoing);
                        resumed.add(outgoing);
                    } else if (api instanceof ChatFileApi) {
                        FileOutgoing outgoing = new FileOutgoing((ChatFileApi) api,
                                new SendFileRequest(command.clientMessageId, command.attachmentIds,
                                        command.text, command.replyToMessageId));
                        fileOutbox.put(command.clientMessageId, outgoing);
                        resumedFiles.add(outgoing);
                    }
                }
                publish();
                // A pending command that is only rendered would spin on "sending" forever: nothing
                // else drives it and only an explicit user retry leaves that state. The server
                // deduplicates on clientMessageId, so restarting the durable command is idempotent.
                for (Outgoing outgoing : resumed) startSend(outgoing);
                for (FileOutgoing outgoing : resumedFiles) startFileSend(outgoing);
            }
        }

        private com.example.androidmessageapp.feature.chat.data.offline.OfflineChatStore.Scope offlineScope() {
            return new com.example.androidmessageapp.feature.chat.data.offline.OfflineChatStore.Scope(
                    serverId, scope.userId, id);
        }

        /** Stable only for this authenticated activation; changes on logout/account replacement. */
        public long sessionGeneration() { return scope.generation; }

        /** Non-credential session identity for binding host-provided feature adapters. */
        public SessionScope sessionScope() { return scope; }

        private boolean active() {
            return valid && scope == session && scope.valid();
        }

        private void requireActive() {
            requireSession(scope);
            if (!valid) {
                throw new IllegalStateException("Inactive conversation");
            }
        }

        public ChatSnapshot snapshot() {
            synchronized (ChatRepository.this) {
                if (!active()) {
                    return ChatSnapshot.inactive();
                }
                List<MessageRow> rows = new ArrayList<>();
                List<ChatMessage> messages = new ArrayList<>(cachedMessages.values());
                messages.addAll(ledger.ordered());
                messages.sort(Comparator.comparingLong(message -> message.seq));
                for (ChatMessage message : messages) {
                    rows.add(MessageRow.sent(message));
                }
                for (Outgoing outgoing : outbox.values()) {
                    rows.add(MessageRow.outgoing(scope.userId, outgoing.request, outgoing.failure));
                }
                for (FileOutgoing outgoing : fileOutbox.values()) {
                    rows.add(MessageRow.outgoingFile(scope.userId, outgoing.request, outgoing.failure));
                }
                List<ChatMessage> results = new ArrayList<>();
                for (String messageId : searchIds) {
                    ChatMessage message = ledger.byId(messageId);
                    if (message != null && !message.recalled) {
                        results.add(message);
                    }
                }
                // Keep the same oldest-to-newest visual order as conversation history. Search
                // pages arrive newest-first, so adding an older page prepends rows stably.
                results.sort(Comparator.comparingLong((ChatMessage m) -> m.seq));
                // A pin projection is server-authoritative. Remove stale rows that were
                // recalled or unpinned while the pin sheet was open.
                if (!pins.isEmpty()) pins.removeIf(pin -> {
                    ChatMessage current = ledger.byId(pin.id);
                    return current != null && (!current.pinned || current.recalled);
                });
                return new ChatSnapshot(true, rows, draft, historyLoaded, historyRequest != null,
                        olderCursor, historyFailure, query, results, searchLoaded,
                        searchRequest != null, searchCursor, searchFailure,
                        pins, pinsLoaded, pinsRequest != null, pinsCursor, pinsFailure);
            }
        }

        /** Closing observation releases only the surface; other surfaces keep sharing this data. */
        public Subscription observe(Consumer<ChatSnapshot> listener) {
            synchronized (ChatRepository.this) {
                requireActive();
                Observation observation = new Observation(Objects.requireNonNull(listener));
                observations.add(observation);
                observation.offer();
                return observation;
            }
        }

        public void saveDraft(String text) {
            synchronized (ChatRepository.this) {
                requireActive();
                draft = ChatValues.text(text, 4000, false);
                draftEdited = true;
                if (draft == null) {
                    draft = "";
                }
                persistDraft(draft);
                publish();
            }
        }

        /** Writes the draft on the io executor; a failure is logged as a safe code only. */
        private void persistDraft(String value) {
            if (offline == null) return;
            final com.example.androidmessageapp.feature.chat.data.offline.OfflineChatStore.Scope key = offlineScope();
            offline.saveDraft(key, value, new com.example.androidmessageapp.feature.chat.data.offline
                    .OfflineChatStore.Callback<Void>() {
                @Override public void onSuccess(Void ignored) { }
                @Override public void onFailure(com.example.androidmessageapp.feature.chat.data.offline
                        .OfflineChatStore.Failure failure) {
                    // Draft persistence is best-effort; never blocks typing.
                }
            });
        }

        /** Durably records the accepted command BEFORE the network request starts, so a process
         * death cannot lose a send the caller already confirmed. The caller keeps the draft until
         * this reports success; a rejected/IO failure restores it and reports FAILED. */
        private void enqueue(final Outgoing outgoing, final Runnable notStored) {
            if (offline == null) {
                startSend(outgoing);
                return;
            }
            final com.example.androidmessageapp.feature.chat.data.offline.OfflineChatStore.Scope key = offlineScope();
            final com.example.androidmessageapp.feature.chat.data.offline.OfflineChatStore.Command command =
                    com.example.androidmessageapp.feature.chat.data.offline.OfflineChatStore.Command.of(
                            outgoing.request);
            offline.enqueue(key, command, new com.example.androidmessageapp.feature.chat.data.offline
                    .OfflineChatStore.Callback<Void>() {
                @Override public void onSuccess(Void ignored) {
                    notificationExecutor.execute(() -> {
                        synchronized (ChatRepository.this) {
                            if (!active() || outbox.get(outgoing.request.clientMessageId) != outgoing) return;
                            startSend(outgoing);
                        }
                    });
                }
                @Override public void onFailure(com.example.androidmessageapp.feature.chat.data.offline
                        .OfflineChatStore.Failure failure) {
                    notificationExecutor.execute(() -> {
                        synchronized (ChatRepository.this) {
                            if (!active() || outbox.get(outgoing.request.clientMessageId) != outgoing) return;
                            outgoing.failure = new ChatFailure(failure == com.example.androidmessageapp.feature
                                    .chat.data.offline.OfflineChatStore.Failure.REJECTED
                                    ? "STORAGE_REJECTED" : "STORAGE_" + failure.code);
                            notStored.run();
                            publish();
                        }
                    });
                }
            });
        }

        /** New deliberate send gets a new ID; retry() never constructs/edits a payload. */
        public String sendText(String text, String replyToMessageId) {
            synchronized (ChatRepository.this) {
                requireActive();
                SendTextRequest request = new SendTextRequest(UUID.randomUUID().toString(), text,
                        replyToMessageId);
                Outgoing outgoing = new Outgoing(request);
                draftEdited = true;
                outbox.put(request.clientMessageId, outgoing);
                final boolean clearDraft = draft.equals(text);
                // Keep the draft visible until the send is durably accepted; a storage failure
                // must never lose both the text and the pending row.
                enqueue(outgoing, () -> { });
                if (clearDraft) {
                    draft = "";
                }
                return request.clientMessageId;
            }
        }

        /** Retry uncertain forward with the SAME command (stable clientMessageId).
         * No automatic retries; callers honor ChatFailure.canRetryAt for rate limits.
         */
        public void perform(ChatActions.Api actions, ChatActions.Command command,
                Consumer<ChatFailure> failure) {
            synchronized (ChatRepository.this) {
                requireActive();
                if (!id.equals(command.conversationId))
                    throw new IllegalArgumentException("Wrong source conversation");
                RequestSlot<ChatMessage> slot = new RequestSlot<>(this);
                slot.start(callback -> actions.execute(scope, command, callback), message -> {
                    if (command.kind == ChatActions.Kind.FORWARD) {
                        if (!command.targetConversationId.equals(message.conversationId)
                                || !command.clientMessageId.equals(message.clientMessageId)
                                || !scope.userId.equals(message.senderId))
                            throw new IllegalArgumentException("Invalid forward response");
                        conversation(scope, message.conversationId).acceptRemote(message);
                    } else {
                        if (!command.messageId.equals(message.id))
                            throw new IllegalArgumentException("Invalid action response");
                        acceptRemote(message);
                    }
                }, error -> {
                    // Action denial alone does not establish loss of room membership.
                    handleFailure(error, false);
                    failure.accept(error);
                });
            }
        }

        /** Drops a permanently failed pending row after an explicit user discard.
         * Only terminal codes qualify: an uncertain send must be reconciled first, never
         * silently removed, so the user cannot be tricked into sending it twice. */
        public boolean discard(String clientMessageId) {
            synchronized (ChatRepository.this) {
                requireActive();
                String key = ChatValues.id(clientMessageId);
                Outgoing outgoing = outbox.get(key);
                FileOutgoing file = fileOutbox.get(key);
                ChatFailure failure = outgoing != null ? outgoing.failure
                        : file != null ? file.failure : null;
                if (failure == null || outgoing != null && outgoing.requestSlot != null
                        || file != null && file.requestSlot != null || !terminal(failure)) {
                    return false;
                }
                outbox.remove(key);
                fileOutbox.remove(key);
                if (offline != null) {
                    offline.acknowledge(offlineScope(), key,
                            new com.example.androidmessageapp.feature.chat.data.offline.OfflineChatStore.Callback<
                                    Void>() {
                                @Override public void onSuccess(Void ignored) { }
                                @Override public void onFailure(com.example.androidmessageapp.feature.chat.data
                                        .offline.OfflineChatStore.Failure error) { }
                            });
                }
                publish();
                return true;
            }
        }

        /** Validated rejects and storage rejects are final; network/timeout/auth are not. */
        private boolean terminal(ChatFailure failure) {
            return failure != null && !failure.endsSession() && !failure.canRetryAt(clock.instant())
                    && !"RATE_LIMITED".equals(failure.code);
        }

        public boolean retry(String clientMessageId) {
            synchronized (ChatRepository.this) {
                requireActive();
                String key = ChatValues.id(clientMessageId);
                Outgoing outgoing = outbox.get(key);
                if (outgoing != null) {
                    if (!retryable(outgoing.failure, outgoing.requestSlot)) return false;
                    startSend(outgoing);
                    return true;
                }
                FileOutgoing file = fileOutbox.get(key);
                if (file == null || !retryable(file.failure, file.requestSlot)) return false;
                startFileSend(file);
                return true;
            }
        }

        /** A row recovered from disk has no live request and no recorded failure; the user may
         * resend it because the clientMessageId makes the retry idempotent. A row that failed
         * with a retryable code and no request in flight may also be retried. */
        private boolean retryable(ChatFailure failure, RequestSlot<?> slot) {
            if (slot != null) return false;
            return failure == null || failure.canRetryAt(clock.instant());
        }

        /** Sends an already-uploaded FILE attachment set with an immutable retry body. */
        public String sendFile(ChatFileApi fileApi, java.util.List<String> attachmentIds,
                String text, String replyToMessageId) {
            synchronized (ChatRepository.this) {
                requireActive();
                SendFileRequest request = new SendFileRequest(UUID.randomUUID().toString(),
                        attachmentIds, text, replyToMessageId);
                FileOutgoing outgoing = new FileOutgoing(fileApi, request);
                fileOutbox.put(request.clientMessageId, outgoing);
                enqueueFile(outgoing);
                return request.clientMessageId;
            }
        }

        /** Durable FILE enqueue mirrors the TEXT path: the uploaded attachment ids are already
         * permanent server ids, so a process death can safely resend the same immutable body. */
        private void enqueueFile(final FileOutgoing outgoing) {
            if (offline == null) {
                startFileSend(outgoing);
                return;
            }
            final com.example.androidmessageapp.feature.chat.data.offline.OfflineChatStore.Scope key = offlineScope();
            final com.example.androidmessageapp.feature.chat.data.offline.OfflineChatStore.Command command =
                    com.example.androidmessageapp.feature.chat.data.offline.OfflineChatStore.Command.of(
                            outgoing.request);
            offline.enqueue(key, command, new com.example.androidmessageapp.feature.chat.data.offline
                    .OfflineChatStore.Callback<Void>() {
                @Override public void onSuccess(Void ignored) {
                    notificationExecutor.execute(() -> {
                        synchronized (ChatRepository.this) {
                            if (!active()
                                    || fileOutbox.get(outgoing.request.clientMessageId) != outgoing) return;
                            startFileSend(outgoing);
                        }
                    });
                }
                @Override public void onFailure(com.example.androidmessageapp.feature.chat.data.offline
                        .OfflineChatStore.Failure failure) {
                    notificationExecutor.execute(() -> {
                        synchronized (ChatRepository.this) {
                            if (!active()
                                    || fileOutbox.get(outgoing.request.clientMessageId) != outgoing) return;
                            outgoing.failure = new ChatFailure("STORAGE_" + failure.code);
                            publish();
                        }
                    });
                }
            });
        }

        private void startFileSend(FileOutgoing outgoing) {
            outgoing.failure = null;
            RequestSlot<ChatMessage> slot = new RequestSlot<>(this);
            outgoing.requestSlot = slot;
            publish();
            slot.start(callback -> outgoing.api.sendFile(scope, id, outgoing.request, callback), message -> {
                if (!scope.userId.equals(message.senderId)
                        || !outgoing.request.clientMessageId.equals(message.clientMessageId)
                        || !id.equals(message.conversationId)
                        || message.type != ChatMessage.Type.FILE) {
                    throw new IllegalArgumentException("Mismatched file acknowledgement");
                }
                merge(Collections.singletonList(message));
                publish();
            }, failure -> {
                outgoing.requestSlot = null;
                if (fileOutbox.containsKey(outgoing.request.clientMessageId)) {
                    outgoing.failure = failure;
                }
                handleFailure(failure);
                publish();
            });
        }

        private void startSend(Outgoing outgoing) {
            outgoing.failure = null;
            RequestSlot<ChatMessage> slot = new RequestSlot<>(this);
            outgoing.requestSlot = slot;
            publish();
            slot.start(callback -> api.sendText(scope, id, outgoing.request, callback), message -> {
                // A 200/201 can only acknowledge this exact immutable send and principal.
                if (!scope.userId.equals(message.senderId)
                        || !outgoing.request.clientMessageId.equals(message.clientMessageId)) {
                    throw new IllegalArgumentException("Mismatched send acknowledgement");
                }
                merge(Collections.singletonList(message));
                publish();
            }, failure -> {
                outgoing.requestSlot = null;
                if (outbox.containsKey(outgoing.request.clientMessageId)) {
                    outgoing.failure = failure;
                }
                handleFailure(failure);
                publish();
            });
        }

        public boolean refreshLatest() {
            return loadHistory(false);
        }

        /** A successful first catch-up page also satisfies a failed latest-page request. */
        public void recoveredLatest(MessagePage page) {
            synchronized (ChatRepository.this) {
                if (!active() || historyRequest != null || failedOlderPage || historyFailure == null) return;
                if (!historyFailure.canRetryAt(clock.instant()) && !"OFFLINE".equals(historyFailure.code)
                        && !"TRANSPORT_FAILURE".equals(historyFailure.code)) return;
                if (!historyLoaded) {
                    cachedMessages.clear();
                    olderCursor = page.nextCursor;
                }
                historyLoaded = true;
                historyFailure = null;
                publish();
            }
        }

        public boolean loadOlder() {
            return loadHistory(true);
        }

        private boolean loadHistory(boolean older) {
            synchronized (ChatRepository.this) {
                requireActive();
                if (historyRequest != null || older && historyLoaded && olderCursor == null) {
                    return false;
                }
                String cursor = older && historyLoaded ? olderCursor : null;
                boolean advance = !historyLoaded || older;
                RequestSlot<MessagePage> slot = new RequestSlot<>(this);
                historyRequest = slot;
                historyFailure = null;
                publish();
                slot.start(callback -> api.history(scope, id, cursor, PAGE_SIZE, callback), page -> {
                    validatePage(page, cursor, false);
                    merge(page.items);
                    if (!historyLoaded) cachedMessages.clear();
                    if (advance) {
                        olderCursor = page.nextCursor;
                    }
                    historyLoaded = true;
                    historyRequest = null;
                    publish();
                }, failure -> {
                    historyRequest = null;
                    failedOlderPage = cursor != null;
                    historyFailure = failure;
                    handleFailure(failure);
                    publish();
                });
                return true;
            }
        }

        /** A query replacement cancels its request; callbacks also check the request identity. */
        public void search(String text) {
            synchronized (ChatRepository.this) {
                requireActive();
                String validated = ChatValues.text(text, 100, false);
                if (validated == null || validated.codePoints().allMatch(c ->
                        Character.isWhitespace(c) || Character.isSpaceChar(c))) {
                    validated = "";
                }
                if (searchRequest != null) {
                    searchRequest.cancel();
                    searchRequest = null;
                }
                query = validated;
                searchIds.clear();
                searchCursor = null;
                searchLoaded = false;
                searchFailure = null;
                if (query.isEmpty()) {
                    publish();
                } else {
                    loadSearch();
                }
            }
        }

        public boolean loadMoreSearch() {
            synchronized (ChatRepository.this) {
                requireActive();
                return loadSearch();
            }
        }

        private boolean loadSearch() {
            if (query.isEmpty() || searchRequest != null || searchLoaded && searchCursor == null) {
                return false;
            }
            String cursor = searchLoaded ? searchCursor : null;
            String requestedQuery = query;
            RequestSlot<MessagePage> slot = new RequestSlot<>(this);
            searchRequest = slot;
            searchFailure = null;
            publish();
            slot.start(callback -> api.search(scope, id, requestedQuery, cursor, PAGE_SIZE, callback),
                    page -> {
                        validatePage(page, cursor, true);
                        merge(page.items);
                        for (ChatMessage message : page.items) {
                            searchIds.add(message.id);
                        }
                        searchCursor = page.nextCursor;
                        searchLoaded = true;
                        searchRequest = null;
                        publish();
                    }, failure -> {
                        searchRequest = null;
                        searchFailure = failure;
                        handleFailure(failure);
                        publish();
                    });
            return true;
        }

        /** Loads the conversation's whole pin list, independent of the visible page, so a pin
         * on history that is not currently loaded stays reachable. */
        public boolean refreshPins() {
            synchronized (ChatRepository.this) {
                requireActive();
                if (pinsRequest != null) return false;
                String cursor = pinsLoaded ? pinsCursor : null;
                RequestSlot<MessagePage> slot = new RequestSlot<>(this);
                pinsRequest = slot;
                pinsFailure = null;
                publish();
                slot.start(callback -> api.pins(scope, id, cursor, PAGE_SIZE, callback), page -> {
                    validatePage(page, cursor, true);
                    merge(page.items);
                    // The endpoint is newest-first and callbacks may be replayed after a
                    // reconnect. Keep one authoritative row per id instead of appending the
                    // same page repeatedly.
                    java.util.LinkedHashMap<String, ChatMessage> next = new java.util.LinkedHashMap<>();
                    if (pinsLoaded) for (ChatMessage old : pins) next.put(old.id, old);
                    for (ChatMessage message : page.items) {
                        if (message.pinned) next.put(message.id, message); else next.remove(message.id);
                    }
                    pins.clear(); pins.addAll(next.values());
                    pins.sort((a, b) -> Long.compare(b.seq, a.seq));
                    pinsCursor = page.nextCursor;
                    pinsLoaded = true;
                    pinsRequest = null;
                    publish();
                }, failure -> {
                    pinsRequest = null;
                    pinsFailure = failure;
                    // A pin failure never invalidates the conversation itself.
                    publish();
                });
                return true;
            }
        }

        private void validatePage(MessagePage page, String cursor, boolean search) {
            if (page.items.size() > PAGE_SIZE
                    || cursor != null && cursor.equals(page.nextCursor)) {
                throw new IllegalArgumentException("Invalid page boundary");
            }
            long previous = search ? ChatMessage.MAX_SEQ + 1 : 0;
            for (ChatMessage message : page.items) {
                if (!id.equals(message.conversationId) || search && message.recalled
                        || (search ? message.seq >= previous : message.seq <= previous)) {
                    throw new IllegalArgumentException("Invalid page order/projection");
                }
                previous = message.seq;
            }
        }

        /** Disk snapshots can be arbitrarily old. Only reconnect across a live ledger gap. */
        public long oldestLiveSequence() {
            synchronized (ChatRepository.this) { return active() ? ledger.oldestSequence() : 0; }
        }

        /** A catch-up page is a single ledger transaction, cache write and UI update. */
        public void acceptRemotePage(MessagePage page) {
            synchronized (ChatRepository.this) {
                if (!active() || page.items.isEmpty()) return;
                merge(page.items);
                publish();
            }
        }

        /** Same merge entry point for HTTP and N5 realtime; caller must hold this scope's handle. */
        public boolean acceptRemote(ChatMessage message) {
            synchronized (ChatRepository.this) {
                if (!active()) {
                    return false;
                }
                merge(Collections.singletonList(Objects.requireNonNull(message)));
                if (pinsLoaded) {
                    pins.removeIf(pin -> pin.id.equals(message.id));
                    if (message.pinned) pins.add(message);
                    pins.sort((a, b) -> Long.compare(b.seq, a.seq));
                }
                publish();
                return true;
            }
        }

        private void merge(List<ChatMessage> incoming) {
            ledger.merge(incoming);
            for (ChatMessage message : incoming) {
                cachedMessages.remove(message.id);
                if (scope.userId.equals(message.senderId)) {
                    Outgoing outgoing = outbox.remove(message.clientMessageId);
                    if (outgoing != null && outgoing.requestSlot != null) {
                        outgoing.requestSlot.cancel();
                    }
                    FileOutgoing file = fileOutbox.remove(message.clientMessageId);
                    if (file != null && file.requestSlot != null) {
                        file.requestSlot.cancel();
                    }
                }
            }
            persistRows(incoming);
        }

        /** Writes authoritative rows to the bounded cache and clears acknowledged pending rows.
         * A row the cache cannot model (poll) is skipped without touching the file. */
        private void persistRows(List<ChatMessage> incoming) {
            if (offline == null) return;
            final com.example.androidmessageapp.feature.chat.data.offline.OfflineChatStore.Scope key = offlineScope();
            ArrayList<com.example.androidmessageapp.feature.chat.data.offline.OfflineChatStore.Message> rows =
                    new ArrayList<>();
            for (ChatMessage message : incoming) {
                com.example.androidmessageapp.feature.chat.data.offline.OfflineChatStore.Message row =
                        com.example.androidmessageapp.feature.chat.data.offline.OfflineChatStore.Message.of(ledger.byId(message.id));
                if (row != null) rows.add(row);
            }
            if (rows.isEmpty()) return;
            offline.cache(key, rows, new com.example.androidmessageapp.feature.chat.data.offline
                    .OfflineChatStore.Callback<Void>() {
                @Override public void onSuccess(Void ignored) { }
                @Override public void onFailure(com.example.androidmessageapp.feature.chat.data.offline
                        .OfflineChatStore.Failure failure) { }
            });
        }

        private void handleFailure(ChatFailure failure) {
            handleFailure(failure, true);
        }

        private void handleFailure(ChatFailure failure, boolean conversationScoped) {
            if (failure.endsSession()) {
                ChatRepository.this.close();
            } else if (conversationScoped
                    && ("ACCESS_DENIED".equals(failure.code) || "NOT_FOUND".equals(failure.code))) {
                // Conservative: stop exposing cached conversation after authorization fails.
                invalidate();
            }
        }

        private void invalidate() {
            valid = false;
            for (RequestSlot<?> request : new ArrayList<>(requests)) {
                request.cancel();
            }
            ledger = new MessageLedger(id);
            cachedMessages.clear();
            outbox.clear();
            fileOutbox.clear();
            searchIds.clear();
            pins.clear();
            pinsLoaded = false;
            pinsCursor = null;
            pinsRequest = null;
            pinsFailure = null;
            draft = "";
            query = "";
            historyRequest = null;
            searchRequest = null;
            dropOffline();
            publish();
            observations.clear();
        }

        /** Fences the durable cache after revocation so a removed member never re-reads content. */
        private void dropOffline() {
            if (offline == null) return;
            final com.example.androidmessageapp.feature.chat.data.offline.OfflineChatStore.Scope key = offlineScope();
            offline.dropConversation(key, new com.example.androidmessageapp.feature.chat.data.offline
                    .OfflineChatStore.Callback<Void>() {
                @Override public void onSuccess(Void ignored) { }
                @Override public void onFailure(com.example.androidmessageapp.feature.chat.data.offline
                        .OfflineChatStore.Failure failure) { }
            });
        }

        private void publish() {
            for (Observation observation : new ArrayList<>(observations)) {
                observation.offer();
            }
        }

        private final class Observation implements Subscription {
            private Consumer<ChatSnapshot> listener;
            private boolean scheduled;

            private Observation(Consumer<ChatSnapshot> listener) {
                this.listener = listener;
            }

            private void offer() {
                if (!scheduled && listener != null) {
                    scheduled = true;
                    notificationExecutor.execute(() -> {
                        synchronized (ChatRepository.this) {
                            scheduled = false;
                            if (listener != null) {
                                // Resolve at delivery, including logout/reentrant updates by a peer.
                                listener.accept(snapshot());
                            }
                        }
                    });
                }
            }

            @Override
            public void close() {
                synchronized (ChatRepository.this) {
                    listener = null;
                    observations.remove(this);
                }
            }
        }
    }

    private static final class Outgoing {
        final SendTextRequest request;
        ChatFailure failure;
        RequestSlot<?> requestSlot;

        Outgoing(SendTextRequest request) {
            this.request = request;
        }
    }

    private static final class FileOutgoing {
        final ChatFileApi api;
        final SendFileRequest request;
        ChatFailure failure;
        RequestSlot<?> requestSlot;

        FileOutgoing(ChatFileApi api, SendFileRequest request) {
            this.api = Objects.requireNonNull(api);
            this.request = request;
        }
    }

    private interface Start<T> {
        Subscription invoke(ChatApi.Callback<T> callback);
    }

    /** Handles cancellation before start, synchronous completion, duplicate/late callbacks. */
    private final class RequestSlot<T> implements ChatApi.Callback<T> {
        private final Conversation owner;
        private boolean finished;
        private Subscription cancellation;
        private Consumer<T> success;
        private Consumer<ChatFailure> failure;

        RequestSlot(Conversation owner) {
            this.owner = owner;
            owner.requests.add(this);
        }

        void start(Start<T> start, Consumer<T> success, Consumer<ChatFailure> failure) {
            this.success = success;
            this.failure = failure;
            ioExecutor.execute(() -> {
                synchronized (ChatRepository.this) {
                    if (finished || !owner.active()) {
                        return;
                    }
                }
                try {
                    Subscription handle = Objects.requireNonNull(start.invoke(this));
                    synchronized (ChatRepository.this) {
                        if (finished || !owner.active()) {
                            handle.close();
                        } else {
                            cancellation = handle;
                        }
                    }
                } catch (RuntimeException exception) {
                    onFailure(new ChatFailure("TRANSPORT_FAILURE"));
                }
            });
        }

        @Override
        public void onSuccess(T value) {
            synchronized (ChatRepository.this) {
                if (!take()) {
                    return;
                }
                try {
                    success.accept(Objects.requireNonNull(value));
                } catch (IllegalArgumentException | NullPointerException exception) {
                    failure.accept(new ChatFailure("INVALID_RESPONSE"));
                }
                releaseCallbacks();
            }
        }

        @Override
        public void onFailure(ChatFailure error) {
            synchronized (ChatRepository.this) {
                if (take()) {
                    failure.accept(error == null ? new ChatFailure("INVALID_RESPONSE") : error);
                    releaseCallbacks();
                }
            }
        }

        private boolean take() {
            if (finished || !owner.active()) {
                return false;
            }
            finished = true;
            owner.requests.remove(this);
            cancellation = null;
            return true;
        }

        void cancel() {
            finished = true;
            owner.requests.remove(this);
            if (cancellation != null) {
                cancellation.close();
                cancellation = null;
            }
            releaseCallbacks();
        }

        private void releaseCallbacks() {
            success = null;
            failure = null;
        }
    }
}
