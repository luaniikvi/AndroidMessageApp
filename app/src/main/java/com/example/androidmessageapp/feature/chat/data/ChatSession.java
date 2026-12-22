package com.example.androidmessageapp.feature.chat.data;

import com.example.androidmessageapp.feature.chat.model.ChatMessage;
import com.example.androidmessageapp.feature.chat.model.SendFileRequest;
import com.example.androidmessageapp.feature.chat.data.remote.ChatRealtime;
import com.example.androidmessageapp.feature.chat.data.remote.ChatRealtimeClient;
import com.example.androidmessageapp.feature.chat.data.remote.SessionChatSocket;
import com.example.androidmessageapp.core.network.HttpApi;
import com.example.androidmessageapp.core.network.HttpTransportAdapter;
import com.example.androidmessageapp.core.network.SessionStore;
import com.example.androidmessageapp.feature.chat.data.offline.OfflineChatStore;
import java.time.Clock;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;

/** Application-owned chat graph, shared by all surfaces of one backend session.
 * open() reuses the current graph for the same store; surfaces must not close it.
 * Logout/replacement/revocation disposes it through SessionStore cleanup. Refresh retains it.
 * After a terminal socket/refresh failure the owner explicitly closes and opens a new graph,
 * displaying the failure before retry; no command or outbox is silently replayed.
 * Executors and HttpApi remain application-owned. The notification executor must be main.
 */
public final class ChatSession implements ChatFeatureApi, AutoCloseable {
    private static final ConcurrentHashMap<SessionStore, ChatSession> ACTIVE = new ConcurrentHashMap<>();
    private final SessionStore store;
    private final HttpApi network;
    private final long identity;
    private final AtomicBoolean closed = new AtomicBoolean();
    private final CompletableFuture<Void> disposal = new CompletableFuture<>();
    private final Runnable cleanup = this::close;
    private final HttpChatApi http;
    private final HttpAttachmentApi attachments;
    private final SessionChatSocket socket;
    private final OfflineChatStore offline;
    public final ChatMedia media;
    public final ChatRepository repository;
    public final SessionScope scope;
    public final ChatRealtime realtime;
    public final ChatRealtimeClient client;
    public final AttachmentCoordinator transfers;

    /** Call after restore/login. Repeated calls share the first graph and its executors. */
    public static ChatSession open(SessionStore store, HttpApi api, Executor io,
            Executor main, Clock clock) {
        return open(store, api, io, main, clock, null, null);
    }

    /** Same graph, with an optional durable per-account store. */
    public static ChatSession open(SessionStore store, HttpApi api, Executor io,
            Executor main, Clock clock, OfflineChatStore offline) {
        return open(store, api, io, main, clock, offline, null);
    }

    /** {@code context} supplies platform reachability so a lost radio surfaces immediately. */
    public static ChatSession open(SessionStore store, HttpApi api, Executor io,
            Executor main, Clock clock, OfflineChatStore offline, android.content.Context context) {
        Objects.requireNonNull(store); Objects.requireNonNull(api);
        Objects.requireNonNull(io); Objects.requireNonNull(main); Objects.requireNonNull(clock);
        api.sessionOrigin(store); // Reject mismatched HTTP/socket identities even on reuse.
        ChatSession value;
        synchronized (store) {
            if (!store.snapshot().authenticated) throw new IllegalStateException("Authentication required");
            value = ACTIVE.get(store);
            if (value != null) {
                if (value.closed.get() || value.identity != store.identityEpoch() || value.network != api)
                    throw new IllegalStateException("Chat session disposal required");
                return value;
            }
            value = new ChatSession(store, api, io, main, clock, offline, context);
            ACTIVE.put(store, value);
            store.addCleanup(value.cleanup);
        }
        try {
            value.realtime.start();
            if (!value.isActive()) throw new IllegalStateException("Session ended");
            return value;
        } catch (RuntimeException failure) {
            value.close();
            throw failure;
        }
    }

    private ChatSession(SessionStore store, HttpApi api, Executor io, Executor main, Clock clock,
            OfflineChatStore offline, android.content.Context context) {
        this.store = store; this.network = api; identity = store.identityEpoch();
        http = new HttpChatApi(new HttpTransportAdapter(api).forCurrentSession(), clock);
        this.offline = offline;
        repository = new ChatRepository(http, io, main, clock, offline,
                api.sessionOrigin(store).toString());
        scope = repository.activateSession(store.userId());
        http.bindSession(scope);
        com.example.androidmessageapp.core.network.AttachmentDownloadClient downloads = api.attachmentDownloads();
        media = new ChatMedia(api.sessionOrigin(store) + "/" + scope.userId + "/" + store.sessionId(),
                (request, callback) -> downloads.download(request, ignored -> { }, callback),
                () -> scope.valid() && !closed.get());
        attachments = new HttpAttachmentApi(api, repository, scope, io);
        socket = new SessionChatSocket(api.sessionOrigin(store), store, api, scope, context);
        realtime = new ChatRealtime(repository, scope, http, http, socket, io, clock);
        // Register all ownership/cleanup before scheduling the first connection.
        try {
            client = new ChatRealtimeClient(realtime,
                    action -> main.execute(() -> { if (!closed.get()) action.run(); }), false);
            transfers = new AttachmentCoordinator(attachments, scope, io, this::isActive);
        } catch (RuntimeException failure) {
            realtime.close(); socket.close(); repository.close(); attachments.close(); http.close();
            if (offline != null) offline.close();
            throw failure;
        }
    }

    public static ChatMedia mediaFor(SessionStore store, String actor) {
        ChatSession session = ACTIVE.get(store);
        return session != null && session.scope.userId.equals(actor) && session.isActive() ? session.media : null;
    }

    public static void foreground(SessionStore store, Executor io) {
        ChatSession session = ACTIVE.get(store);
        if (session != null) io.execute(() -> {
            if (session.isActive()) session.socket.foreground();
        });
    }

    public boolean isActive() { return !closed.get() && repository.isActive(scope); }
    public ChatActions.Api actions() { return http; }
    public ChatFileApi files() { return http; }
    public CompletionStage<Void> disposal() { return disposal; }

    /** The surface uses the same session-bound transports as repository and realtime. */
    @Override public Subscription original(SessionScope session, String id, ChatApi.Callback<ChatMessage> callback) {
        return http.message(session, id, callback);
    }

    @Override public Subscription execute(SessionScope session, ChatActions.Command command,
            ChatApi.Callback<ChatMessage> callback) {
        return http.execute(session, command, callback);
    }

    @Override public Subscription sendFile(SessionScope session, String conversationId,
            SendFileRequest request,
            ChatApi.Callback<ChatMessage> callback) {
        return http.sendFile(session, conversationId, request, callback);
    }

    @Override public Subscription upload(SessionScope session, AttachmentModels.UploadRequest request,
            AttachmentTransfer.Source source, AttachmentApi.ProgressCallback progress,
            ChatApi.Callback<AttachmentModels.Metadata> callback) {
        return attachments.upload(session, request, source, progress, callback);
    }

    @Override public Subscription download(SessionScope session, String attachmentId,
            AttachmentTransfer.Destination destination, AttachmentApi.ProgressCallback progress,
            ChatApi.Callback<AttachmentModels.DownloadResult> callback) {
        return attachments.download(session, attachmentId, destination, progress, callback);
    }

    @Override public void close() {
        if (!closed.compareAndSet(false, true)) return;
        // SessionStore invokes cleanup under its monitor. Fence rows/deliveries immediately,
        // but never wait for feature locks there: connect/refresh may be waiting on the store.
        scope.invalidate();
        socket.close();
        store.removeCleanup(cleanup);
        ACTIVE.remove(store, this);
        if (Thread.holdsLock(store)) CompletableFuture.runAsync(this::dispose);
        else dispose();
    }

    private void dispose() {
        try {
            // Stop leases/events first, then invalidate rows and cancel HTTP/binary work.
            try { client.close(); }
            finally {
                try { socket.close(); }
                finally {
                    try { repository.close(); }
                    finally {
                        try {
                            if (offline != null) offline.close();
                        } finally { try { attachments.close(); } finally { http.close(); } }
                    }
                }
            }
            disposal.complete(null);
        } catch (RuntimeException failure) {
            disposal.completeExceptionally(failure);
            throw failure;
        }
    }
}
