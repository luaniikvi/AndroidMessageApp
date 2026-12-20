package com.example.androidmessageapp.feature.chat.data.remote;

import com.example.androidmessageapp.feature.chat.data.*;
import com.example.androidmessageapp.feature.chat.model.*;
import com.example.androidmessageapp.feature.chat.data.remote.RealtimePorts.*;
import com.example.androidmessageapp.core.contracts.RealtimeClient.ConnectionState;
import java.time.*;
import java.util.*;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

/** Session-scoped realtime adapter. Network starts run on io; ports and close must not block.
 * N3 closes this BEFORE replacing/logging out the repository session. No Activity references.
 * Read is requested only through an open surface's visibleMessages callback. */
public final class ChatRealtime implements AutoCloseable {
    private final ChatRepository repository;
    private final SessionScope scope;
    private final ChatApi api;
    private final Http http;
    private final Socket socket;
    private final Executor io;
    private final Clock clock;
    private final Map<String, Room> rooms = new HashMap<>();
    private final Set<Pending<?>> pending = new HashSet<>();
    private final LinkedHashSet<String> seen = new LinkedHashSet<>();
    private final Map<String, Presence> presence = new HashMap<>();
    private final Map<String, Instant> presenceTimes = new HashMap<>();
    private final Set<Consumer<Event>> listeners = new HashSet<>();
    private final Set<Consumer<ConnectionState>> stateListeners = new LinkedHashSet<>();
    private ConnectionState state = ConnectionState.DISCONNECTED;
    private Subscription connection;
    private boolean closed, online;
    private long epoch;
    private ChatFailure failure;

    public ChatRealtime(ChatRepository repository, SessionScope scope, ChatApi api, Http http,
            Socket socket, Executor io, Clock clock) {
        this.repository = Objects.requireNonNull(repository); this.scope = Objects.requireNonNull(scope);
        this.api = Objects.requireNonNull(api); this.http = Objects.requireNonNull(http);
        this.socket = Objects.requireNonNull(socket); this.io = Objects.requireNonNull(io);
        this.clock = Objects.requireNonNull(clock);
    }
    private boolean active() { return !closed && repository.isActive(scope); }
    public synchronized void start() {
        if (!active() || connection != null) return;
        // Sentinel also handles synchronous connect callbacks/revocation.
        connection = () -> { };
        transition(ConnectionState.CONNECTING);
        if (!active()) return;
        io.execute(() -> {
            synchronized (ChatRealtime.this) {
                if (!active()) return;
                try {
                    Subscription handle = socket.connect(scope, new Listener() {
                        public void connected() { onConnected(); }
                        public void disconnected(ChatFailure error) { onDisconnected(error); }
                        public void event(Event event) {
                            try { onEvent(event); }
                            catch (IllegalArgumentException | NullPointerException invalid) {
                                synchronized (ChatRealtime.this) { failure = new ChatFailure("INVALID_RESPONSE"); }
                            }
                        }
                    });
                    if (!active()) handle.close(); else connection = handle;
                } catch (RuntimeException error) { onDisconnected(new ChatFailure("TRANSPORT_FAILURE")); }
            }
        });
    }
    public synchronized Surface open(String conversationId) {
        return open(conversationId, null);
    }
    /** One completion after the shared subscribe ACK and fresh authorization. Closing this
     * surface cancels its completion; reconnect restores its lease without replaying it. */
    public synchronized Surface open(String conversationId, ChatApi.Callback<Boolean> readiness) {
        if (!active()) throw new IllegalStateException("Inactive session");
        String id = ChatValues.id(conversationId);
        Room room = rooms.computeIfAbsent(id, key -> new Room(repository.conversation(scope, key)));
        if (!room.chat.snapshot().active) {
            rooms.remove(id, room);
            throw new IllegalStateException("Inactive conversation");
        }
        Surface surface = new Surface(room, readiness);
        room.surfaces.add(surface);
        if (online && room.surfaces.size() == 1 && !room.subscribed) subscribe(room);
        if (online && room.authorized) surface.completeReadiness(null);
        return surface;
    }
    public synchronized boolean isOnline() { return active() && online; }
    public synchronized ConnectionState connectionState() {
        return active() ? state : ConnectionState.DISCONNECTED;
    }
    /** Immediate current value, then changes on the callback thread; never starts another socket.
     * Like event listeners, observers must not block or acquire another component's lock. */
    public synchronized Subscription addConnectionListener(Consumer<ConnectionState> listener) {
        if (!active()) throw new IllegalStateException("Inactive session");
        stateListeners.add(Objects.requireNonNull(listener));
        try { listener.accept(state); } catch (RuntimeException ignored) { }
        return () -> { synchronized (ChatRealtime.this) { stateListeners.remove(listener); } };
    }
    private void transition(ConnectionState value) {
        if (state == value) return;
        state = value;
        for (Consumer<ConnectionState> listener : new ArrayList<>(stateListeners)) {
            if (state != value) return; // A callback may close the whole session.
            if (!stateListeners.contains(listener)) continue;
            try { listener.accept(value); } catch (RuntimeException ignored) { }
        }
    }
    public synchronized ChatFailure failure() { return active() ? failure : null; }
    /** Explicit retry after a transient subscribe/catch-up failure; never retries denied rooms. */
    public synchronized void retrySync() {
        if (active() && online) {
            // Room mutations must settle before another acquire/release can be issued.
            for (Room room : rooms.values()) if (room.changingLease) return;
            resetConnection(); online = true;
            // The retry replaces the previous outcome; a fresh failure sets it again.
            failure = null;
            for (Room room : new ArrayList<>(rooms.values())) subscribe(room);
        }
    }
    /** Explicit rejoin after the server removed and re-added this room within one session.
     * The fenced handle stays dead; a fresh handle is created only after the authenticated
     * metadata check succeeds. That check already authorizes the new surface; socket lease and
     * catch-up resume in the background. Callers must not reuse a revoked Surface. */
    public synchronized Subscription rejoin(String conversationId, ChatApi.Callback<Surface> completion) {
        Objects.requireNonNull(completion);
        if (!active()) { completion.onFailure(new ChatFailure("OFFLINE")); return Subscription.NONE; }
        String id = ChatValues.id(conversationId);
        Room room = rooms.get(id);
        if (room != null && room.chat.snapshot().active) {
            Surface surface = open(id);
            completion.onSuccess(surface);
            return surface;
        }
        Pending<Boolean> auth = new Pending<>(null, ok -> {
            if (!ok) throw new IllegalArgumentException("Invalid metadata ACK");
            completeRejoin(id, completion);
        }, completion::onFailure);
        auth.cancelled = () -> { if (active()) completion.onFailure(new ChatFailure("OFFLINE")); };
        auth.start(cb -> http.conversation(scope, id, cb));
        return auth;
    }
    private void completeRejoin(String id, ChatApi.Callback<Surface> completion) {
        synchronized (ChatRealtime.this) {
            if (!active()) { completion.onFailure(new ChatFailure("OFFLINE")); return; }
            ChatRepository.Conversation fresh = repository.reauthorizeConversation(scope, id);
            Room room = rooms.get(id);
            if (room != null && room.chat != fresh) {
                // Fence the stale room so a late surface close cannot release the new lease.
                room.subscribed = false; room.changingLease = false; room.authorized = false;
                for (Surface stale : new ArrayList<>(room.surfaces)) {
                    stale.closed = true; stale.visible.clear(); stale.readiness = null;
                }
                room.surfaces.clear();
                room = null;
            }
            if (room == null) {
                room = new Room(fresh);
                rooms.put(id, room);
            }
            Surface surface = new Surface(room, null);
            room.surfaces.add(surface);
            if (online && room.surfaces.size() == 1 && !room.subscribed) subscribe(room);
            completion.onSuccess(surface);
        }
    }

    public synchronized Presence activity(String userId) {
        return active() && online ? presence.get(userId) : null; // null means UNKNOWN
    }
    /** Non-replaying events for Social call/poll/conversation consumers; runs on callback thread.
     * Consumers marshal to their lifecycle-aware executor and must not block/reenter other locks. */
    public synchronized Subscription addEventListener(Consumer<Event> listener) {
        if (!active()) throw new IllegalStateException("Inactive session");
        listeners.add(Objects.requireNonNull(listener));
        return () -> { synchronized (ChatRealtime.this) { listeners.remove(listener); } };
    }
    private synchronized void onConnected() {
        if (!active()) return;
        resetConnection(); online = true; failure = null;
        transition(ConnectionState.CONNECTED);
        if (!active() || !online) return;
        rooms.values().removeIf(room -> room.surfaces.isEmpty());
        for (Room room : new ArrayList<>(rooms.values())) subscribe(room);
    }
    private synchronized void onDisconnected(ChatFailure error) {
        if (!active()) return;
        resetConnection(); failure = error;
        transition(ConnectionState.DISCONNECTED);
        if (!active()) return;
        rooms.values().removeIf(room -> room.surfaces.isEmpty());
        if (error != null && error.endsSession()) { repository.close(); close(); }
    }
    private void resetConnection() {
        online = false; epoch++;
        for (Pending<?> request : new ArrayList<>(pending)) request.close();
        presence.clear(); presenceTimes.clear();
        for (Room room : rooms.values()) {
            room.subscribed = false; room.changingLease = false; room.authorized = false;
            room.synced = false;
            room.typing.clear(); room.typingTimes.clear();
        }
    }
    private void subscribe(Room room) {
        if (!active() || !online || room.changingLease || room.subscribed) return;
        room.changingLease = true;
        room.synced = false;
        leaseCommand(room, "conversation.subscribe", () -> {
            room.changingLease = false;
            room.subscribed = true;
            // A successful lease replaces the previous failure for this room.
            room.failed = null;
            if (room.surfaces.isEmpty()) { release(room); return; }
            long boundary = oldestKnown(room);
            request(room, cb -> http.conversation(scope, room.chat.id, cb), (Boolean ok) -> {
                if (!ok) throw new IllegalArgumentException("Invalid metadata ACK");
                room.authorized = true;
                room.synced = true;
                completeReadiness(room, null);
                if (!active() || !online || !room.authorized || room.surfaces.isEmpty()
                        || rooms.get(room.chat.id) != room) return;
                catchUp(room, null, boundary, ChatMessage.MAX_SEQ + 1, new HashSet<>());
            });
        }, error -> {
            room.changingLease = false;
            // A timeout does not prove that the server failed to acquire the room.
            if (rooms.get(room.chat.id) == room && room.surfaces.isEmpty()) {
                room.subscribed = true; release(room);
            }
        });
    }
    private void release(Room room) {
        if (room.changingLease || !active() || !online) return;
        if (!room.subscribed) { rooms.remove(room.chat.id, room); return; }
        room.authorized = false;
        room.changingLease = true;
        leaseCommand(room, "conversation.unsubscribe", () -> {
            room.changingLease = false; room.subscribed = false;
            if (room.surfaces.isEmpty()) rooms.remove(room.chat.id, room);
            else subscribe(room);
        }, error -> {
            // Keep the uncertain lease for explicit retrySync; never overlap a newer subscribe.
            room.changingLease = false; room.subscribed = false;
            if (!room.surfaces.isEmpty()) subscribe(room);
        });
    }
    private void leaseCommand(Room room, String name, Runnable success, Consumer<ChatFailure> error) {
        Pending<Boolean> call = new Pending<>(room, ok -> {
            if (!ok) throw new IllegalArgumentException("Invalid ACK");
            success.run();
        }, error);
        call.leaseCommand = true;
        call.start(cb -> socket.command(name, UUID.randomUUID().toString(), room.chat.id, null, null, cb));
    }
    private long oldestKnown(Room room) {
        // Highest cached seq can be an out-of-order socket event with a gap below it.
        // Rescan to the oldest known row so a reconnect also repairs those internal gaps.
        long seq = Long.MAX_VALUE;
        for (MessageRow row : room.chat.snapshot().messages)
            if (row.message != null) seq = Math.min(seq, row.message.seq);
        return seq == Long.MAX_VALUE ? 0 : seq;
    }
    private void catchUp(Room room, String cursor, long boundary, long previousOldest, Set<String> cursors) {
        request(room, cb -> api.history(scope, room.chat.id, cursor, 30, cb), (MessagePage page) -> {
            long last = 0;
            if (page.items.size() > 30 || page.items.isEmpty() && page.nextCursor != null)
                throw new IllegalArgumentException("Invalid page");
            for (ChatMessage message : page.items) {
                if (!room.chat.id.equals(message.conversationId) || message.seq <= last
                        || message.seq >= previousOldest) throw new IllegalArgumentException("Invalid page");
                last = message.seq;
            }
            if (page.nextCursor != null && !cursors.add(page.nextCursor))
                throw new IllegalArgumentException("Repeated cursor");
            for (ChatMessage message : page.items) room.chat.acceptRemote(message);
            if (cursor == null) room.chat.recoveredLatest(page);
            if (last > 0) delivered(room, last);
            // No after-seq API exists: walk opaque older cursors back to the pre-reconnect frontier.
            long oldest = page.items.isEmpty() ? 0 : page.items.get(0).seq;
            if (boundary > 0 && oldest > boundary && page.nextCursor != null)
                catchUp(room, page.nextCursor, boundary, oldest, cursors);
            else refreshVisible(room);
        });
    }
    private synchronized void onEvent(Event event) {
        if (!active() || !online || event == null) return;
        if (event.data instanceof SessionRevoked) { repository.close(); close(); return; }
        if (!seen.add(event.eventId)) return;
        if (seen.size() > 2048) seen.remove(seen.iterator().next());
        for (Consumer<Event> listener : new ArrayList<>(listeners)) {
            if (!active()) return;
            if (!listeners.contains(listener)) continue;
            try { listener.accept(event); } catch (RuntimeException ignored) { }
        }
        if (!active() || !online) return;
        if (event.data instanceof Presence) {
            Presence value = (Presence) event.data;
            Instant old = presenceTimes.get(value.userId);
            if (old == null || event.occurredAt.isAfter(old)) {
                presence.put(value.userId, value); presenceTimes.put(value.userId, event.occurredAt);
            }
            return;
        }
        Room room = rooms.get(event.conversationId);
        if (event.data instanceof Membership) {
            Membership member = (Membership) event.data;
            if (scope.userId.equals(member.userId) && member.action == Membership.Action.REMOVED) {
                if (room == null) repository.revokeConversation(scope, event.conversationId);
                else revoke(room, new ChatFailure("ACCESS_DENIED"));
                return;
            }
            if (room == null) return;
            request(room, cb -> http.conversation(scope, room.chat.id, cb), (Boolean ok) -> {
                if (!ok) throw new IllegalArgumentException("Invalid metadata ACK");
            });
        } else if (room == null || !room.subscribed || room.surfaces.isEmpty()) return;
        else if (event.data instanceof Message) {
            ChatMessage message = ((Message) event.data).message;
            if (room.chat.id.equals(message.conversationId)) {
                room.chat.acceptRemote(message); delivered(room, message.seq);
            }
        } else if (event.data instanceof MessageChanged) {
            fetch(room, ((MessageChanged) event.data).id);
        } else if (event.data instanceof Receipt) {
            Receipt receipt = (Receipt) event.data;
            acceptReceipt(room, receipt); refreshForReceipt(room, receipt);
        } else if (event.data instanceof Typing) {
            Typing value = (Typing) event.data;
            Instant old = room.typingTimes.get(value.userId);
            if (old == null || event.occurredAt.isAfter(old)) {
                room.typingTimes.put(value.userId, event.occurredAt);
                Instant cap = clock.instant().plusSeconds(5);
                room.typing.put(value.userId, value.value
                        ? (value.expiresAt.isBefore(cap) ? value.expiresAt : cap) : Instant.MIN);
            }
        }
    }
    private void fetch(Room room, String id) {
        background(room, cb -> http.message(scope, id, cb), (ChatMessage message) -> {
            if (!id.equals(message.id) || !room.chat.id.equals(message.conversationId))
                throw new IllegalArgumentException("Mismatched message");
            room.chat.acceptRemote(message);
        });
    }
    /** Re-reads the whole visible projection once after a reconnect/catch-up. */
    private void refreshVisible(Room room) {
        Set<String> ids = new HashSet<>();
        for (Surface surface : room.surfaces) ids.addAll(surface.visible);
        for (String id : ids) fetch(room, id);
    }
    /**
     * Receipt reconciliation for a receipt event. Only rows the event can actually move are
     * re-read: a busy conversation emits one receipt per reader, and re-fetching every visible row
     * for each of them multiplied the request count until the credential's budget ran out (the UI
     * then reported "Thao tác quá nhanh" on unrelated screens).
     */
    private void refreshForReceipt(Room room, Receipt changed) {
        long frontier = Math.max(changed.delivered, changed.read);
        Set<String> visible = new HashSet<>();
        for (Surface surface : room.surfaces) visible.addAll(surface.visible);
        if (visible.isEmpty()) return;
        Set<String> affected = new HashSet<>();
        for (MessageRow row : room.chat.snapshot().messages) {
            if (row.message != null && visible.contains(row.message.id) && row.message.seq <= frontier)
                affected.add(row.message.id);
        }
        for (String id : affected) fetch(room, id);
    }
    private void acceptReceipt(Room room, Receipt value) {
        if (!room.chat.id.equals(value.conversationId)) throw new IllegalArgumentException("Receipt room");
        Receipt old = room.receipts.get(value.userId);
        room.receipts.put(value.userId, old == null ? value : new Receipt(value.conversationId,
                value.userId, Math.max(old.delivered, value.delivered), Math.max(old.read, value.read)));
    }
    private void delivered(Room room, long seq) {
        Receipt own = room.receipts.get(scope.userId);
        if (own != null && own.delivered >= seq) return;
        background(room, cb -> http.receipts(scope, room.chat.id, seq, 0, cb), (Receipt value) -> {
            if (!scope.userId.equals(value.userId)) throw new IllegalArgumentException("Receipt actor");
            acceptReceipt(room, value);
        });
    }
    private void completeReadiness(Room room, ChatFailure error) {
        for (Surface surface : new ArrayList<>(room.surfaces)) surface.completeReadiness(error);
    }
    private void revoke(Room room, ChatFailure error) {
        rooms.remove(room.chat.id);
        for (Pending<?> request : new ArrayList<>(pending)) if (request.room == room) request.close();
        room.subscribed = false; room.authorized = false; room.synced = false; room.failed = null;
        room.typing.clear(); room.receipts.clear();
        repository.revokeConversation(scope, room.chat.id);
        for (Surface surface : new ArrayList<>(room.surfaces)) {
            surface.completeReadiness(error);
            surface.closed = true; surface.visible.clear(); surface.readiness = null;
        }
        room.surfaces.clear();
    }
    private <T> void request(Room room, Start<T> start, Consumer<T> success) {
        new Pending<T>(room, success, null).start(start);
    }
    /** Background reconciliation (receipt/fetch/catch-up). A failure here is not evidence that the
     * room stopped syncing: the socket still delivers and the next change retries. Painting
     * "Mất kết nối · đang chờ đồng bộ" for it was the reported banner while messages kept flowing. */
    private <T> void background(Room room, Start<T> start, Consumer<T> success) {
        Pending<T> call = new Pending<>(room, success, null);
        call.background = true;
        call.start(start);
    }
    private void command(Room room, String name, Boolean typing, CallSignal signal, Consumer<Boolean> success) {
        String id = UUID.randomUUID().toString();
        // Presence heartbeats must never paint the room offline: typing is best effort.
        background(room, cb -> socket.command(name, id, room == null ? null : room.chat.id, typing, signal, cb),
                (Boolean ok) -> { if (!ok) throw new IllegalArgumentException("Invalid ACK"); success.accept(ok); });
    }
    /** No replay after reconnect. Social must GET Call before issuing a fresh negotiation. */
    public synchronized Subscription sendCallSignal(CallSignal signal, ChatApi.Callback<Boolean> callback) {
        Objects.requireNonNull(signal); Objects.requireNonNull(callback);
        if (!active() || !online) { callback.onFailure(new ChatFailure("OFFLINE")); return () -> { }; }
        Pending<Boolean> request = new Pending<>(null, ok -> {
            if (!ok) throw new IllegalArgumentException("Invalid ACK"); callback.onSuccess(true);
        }, callback::onFailure);
        request.start(cb -> socket.command("call.signal", UUID.randomUUID().toString(), null, null, signal, cb));
        return request;
    }
    @Override public synchronized void close() {
        if (closed) return;
        closed = true; resetConnection();
        if (connection != null) { connection.close(); connection = null; }
        for (Room room : rooms.values()) {
            for (Surface surface : room.surfaces) {
                surface.closed = true; surface.visible.clear(); surface.readiness = null;
            }
            room.surfaces.clear(); room.receipts.clear();
        }
        rooms.clear(); seen.clear(); listeners.clear();
        transition(ConnectionState.DISCONNECTED);
        stateListeners.clear();
    }
    public final class Surface implements Subscription {
        private final Room room;
        private final Set<String> visible = new HashSet<>();
        private ChatApi.Callback<Boolean> readiness;
        private boolean closed;
        private Surface(Room room, ChatApi.Callback<Boolean> readiness) {
            this.room = room; this.readiness = readiness;
        }
        private void completeReadiness(ChatFailure error) {
            if (closed || readiness == null || !active() || error == null && (!online || !room.authorized)) return;
            ChatApi.Callback<Boolean> callback = readiness; readiness = null;
            try {
                if (error == null) callback.onSuccess(true); else callback.onFailure(error);
            } catch (RuntimeException ignored) { } // One consumer cannot prevent other leases completing.
        }
        private boolean valid() { return !closed && active() && room.chat.snapshot().active; }
        /** True when the socket is offline or this room's subscribe/catch-up failed. Drives the
         * visible "offline / retry" affordance; a denied room stays failed and is not retried.
         * Answers from this room only: a global failure left behind by another room or by an
         * earlier attempt used to keep reporting "offline" while messages were flowing. */
        public ChatFailure syncFailure() {
            synchronized (ChatRealtime.this) {
                if (!valid()) return new ChatFailure("OFFLINE");
                if (!online) return new ChatFailure("OFFLINE");
                if (room.failed != null) return room.failed;
                // A surface opened into an established room is already synchronized and must not
                // inherit a retry result that has not happened yet.
                return room.synced ? null : failure;
            }
        }
        /** Explicit user retry; never retries a denied room and never overlaps a live subscribe. */
        public void retrySync() { ChatRealtime.this.retrySync(); }
        /** Host calls with actual visible server IDs; empty on hidden/paused, close on destroy. */
        public void visibleMessages(Collection<String> ids) {
            synchronized (ChatRealtime.this) {
                if (!valid()) return;
                visible.clear();
                long read = 0;
                for (MessageRow row : room.chat.snapshot().messages) {
                    if (row.message != null && ids.contains(row.message.id)) {
                        visible.add(row.message.id); read = Math.max(read, row.message.seq);
                    }
                }
                if (online && room.subscribed && read > 0) {
                    Receipt own = room.receipts.get(scope.userId);
                    if (own != null && own.read >= read) return;
                    long upTo = read;
                    background(room, cb -> http.receipts(scope, room.chat.id, upTo, upTo, cb),
                            (Receipt value) -> {
                                if (!scope.userId.equals(value.userId)) throw new IllegalArgumentException("Receipt actor");
                                acceptReceipt(room, value);
                            });
                }
            }
        }
        public void typing(boolean value) {
            synchronized (ChatRealtime.this) {
                if (valid() && online && room.subscribed) command(room, "typing.set", value, null, ignored -> { });
            }
        }
        /** ACK-bearing command for shared-contract callers. No replay on reconnect. */
        public Subscription typing(boolean value, ChatApi.Callback<Boolean> callback) {
            Objects.requireNonNull(callback);
            synchronized (ChatRealtime.this) {
                if (!valid() || !online || !room.authorized) {
                    callback.onFailure(new ChatFailure(valid() ? "OFFLINE" : "ACCESS_DENIED"));
                    return () -> { };
                }
                Pending<Boolean> request = new Pending<>(room, ok -> {
                    if (!ok) throw new IllegalArgumentException("Invalid ACK");
                    callback.onSuccess(true);
                }, callback::onFailure);
                request.background = true;
                request.start(cb -> socket.command("typing.set", UUID.randomUUID().toString(),
                        room.chat.id, value, null, cb));
                return request;
            }
        }
        public Set<String> typingUsers() {
            synchronized (ChatRealtime.this) {
                Set<String> result = new HashSet<>();
                if (valid() && online) room.typing.forEach((id, expiry) -> {
                    if (!scope.userId.equals(id) && expiry.isAfter(clock.instant())) result.add(id);
                });
                return Collections.unmodifiableSet(result);
            }
        }
        public Receipt receipt(String userId) {
            synchronized (ChatRealtime.this) { return valid() ? room.receipts.get(userId) : null; }
        }
        @Override public void close() {
            synchronized (ChatRealtime.this) {
                if (closed) return;
                closed = true; readiness = null; visible.clear(); room.surfaces.remove(this);
                if (room.surfaces.isEmpty()) {
                    for (Pending<?> p : new ArrayList<>(pending))
                        if (p.room == room && !p.leaseCommand) p.close();
                    room.typing.clear();
                    if (active() && online) release(room);
                    else rooms.remove(room.chat.id, room);
                }
            }
        }
    }
    private static final class Room {
        final ChatRepository.Conversation chat;
        final Set<Surface> surfaces = new HashSet<>();
        final Map<String, Instant> typing = new HashMap<>(), typingTimes = new HashMap<>();
        final Map<String, Receipt> receipts = new HashMap<>();
        boolean subscribed, changingLease, authorized;
        /** A completed subscribe+authorization+catch-up for the current connection epoch. */
        boolean synced;
        /** Latest room-scoped failure; cleared when this room syncs or its subscribe succeeds. */
        ChatFailure failed;
        Room(ChatRepository.Conversation chat) { this.chat = chat; }
    }
    private interface Start<T> { Subscription call(ChatApi.Callback<T> callback); }
    private final class Pending<T> implements ChatApi.Callback<T>, Subscription {
        final Room room;
        final long startedEpoch = epoch;
        final Consumer<T> success;
        final Consumer<ChatFailure> error;
        Subscription handle;
        boolean done, leaseCommand;
        /** Background reconciliation: a failure here never marks the room unsynchronized. */
        boolean background;
        Runnable cancelled;
        Pending(Room room, Consumer<T> success, Consumer<ChatFailure> error) {
            this.room = room; this.success = success; this.error = error; pending.add(this);
        }
        boolean valid() { return !done && active() && startedEpoch == epoch
                && (room == null || rooms.get(room.chat.id) == room && room.chat.snapshot().active); }
        void start(Start<T> start) {
            io.execute(() -> {
                synchronized (ChatRealtime.this) {
                    if (!valid()) { close(); return; }
                    try {
                        Subscription result = Objects.requireNonNull(start.call(this));
                        if (done || !valid()) result.close(); else handle = result;
                    } catch (RuntimeException exception) { onFailure(new ChatFailure("TRANSPORT_FAILURE")); }
                }
            });
        }
        public void onSuccess(T value) {
            synchronized (ChatRealtime.this) {
                if (!valid()) { close(); return; }
                done = true; pending.remove(this); handle = null;
                try { success.accept(Objects.requireNonNull(value)); }
                catch (IllegalArgumentException | NullPointerException exception) { fail(new ChatFailure("INVALID_RESPONSE")); }
            }
        }
        public void onFailure(ChatFailure value) {
            synchronized (ChatRealtime.this) {
                if (!valid()) { close(); return; }
                done = true; pending.remove(this); handle = null;
                fail(value == null ? new ChatFailure("INVALID_RESPONSE") : value);
            }
        }
        private void fail(ChatFailure value) {
            failure = value;
            if (value.endsSession()) { repository.close(); ChatRealtime.this.close(); }
            else if (room != null && ("ACCESS_DENIED".equals(value.code) || "NOT_FOUND".equals(value.code)
                    || "USER_BLOCKED".equals(value.code))) revoke(room, value);
            else if (room != null && !background) {
                // Room-scoped: a failed catch-up must not report every other room as offline.
                // A background receipt/fetch/typing failure is retried by the next change instead.
                room.failed = value; room.synced = false;
                completeReadiness(room, value);
            }
            if (error != null && active()) error.accept(value);
        }
        public void close() {
            synchronized (ChatRealtime.this) {
                boolean incomplete = !done;
                done = true; pending.remove(this);
                if (handle != null) { handle.close(); handle = null; }
                if (incomplete && cancelled != null) {
                    Runnable notify = cancelled; cancelled = null; notify.run();
                }
            }
        }
    }
}
