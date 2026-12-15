package com.example.androidmessageapp.feature.chat.data.remote;

import com.example.androidmessageapp.feature.chat.data.*;
import com.example.androidmessageapp.feature.chat.model.*;
import java.time.Instant;

/** N5 boundary until N3/social provide the shared Java ports. Never contains credentials. */
public final class RealtimePorts {
    private RealtimePorts() { }

    /** N3 binds auth to scope. /v1, auth:{accessToken}; TLS stays enabled. All methods nonblocking.
     * Implementation correlates requestId, decodes ACK error codes, times out ACKs, refreshes
     * only TOKEN_EXPIRED via refreshOnce, reconnects with backoff, and releases socket on close.
     * No automatic retry of call.signal or typing. No fallback to fake. */
    public interface Socket {
        Subscription connect(SessionScope scope, Listener listener);
        Subscription command(String name, String requestId, String conversationId, Boolean typing,
                CallSignal signal, ChatApi.Callback<Boolean> callback);
    }
    public interface Listener {
        void connected();
        void disconnected(ChatFailure failure);
        void event(Event event);
    }
    public interface Http {
        // GET /conversations/{id}; success only after authorization and metadata refresh.
        Subscription conversation(SessionScope scope, String id, ChatApi.Callback<Boolean> callback);
        // GET /messages/{id}, with viewer-specific reactions and authoritative receipt counts.
        Subscription message(SessionScope scope, String id, ChatApi.Callback<ChatMessage> callback);
        // PUT /conversations/{id}/receipts. Server raises delivered to read and takes max.
        Subscription receipts(SessionScope scope, String id, long delivered, long read,
                ChatApi.Callback<Receipt> callback);
    }
    public interface Payload { }
    public static final class Event {
        private final com.example.androidmessageapp.core.contracts.V1Event envelope;
        public final String eventId, conversationId;
        public final Instant occurredAt;
        public final Payload data;
        // Decoder must reject unsupported envelope version/type and mismatched payloads.
        public Event(String eventId, String conversationId, Instant occurredAt, Payload data) {
            this(eventId, conversationId, occurredAt, data, null);
        }
        /** Retain the immutable validated wire snapshot for shared-contract consumers. */
        public Event(com.example.androidmessageapp.core.contracts.V1Event envelope, Payload data) {
            this(envelope.eventId, envelope.conversationId, Instant.parse(envelope.occurredAt), data, envelope);
        }
        private Event(String eventId, String conversationId, Instant occurredAt, Payload data,
                com.example.androidmessageapp.core.contracts.V1Event envelope) {
            this.eventId = ChatValues.id(eventId);
            this.conversationId = conversationId == null ? null : ChatValues.id(conversationId);
            this.occurredAt = java.util.Objects.requireNonNull(occurredAt);
            this.data = java.util.Objects.requireNonNull(data);
            this.envelope = envelope;
        }
        /** Null only for locally constructed events (for example, offline test ports). */
        public com.example.androidmessageapp.core.contracts.V1Event envelope() { return envelope; }
    }
    public static final class Message implements Payload {
        public final ChatMessage message;
        public Message(ChatMessage message) { this.message = java.util.Objects.requireNonNull(message); }
    }
    /** Both message.reactionChanged and message.pinChanged invalidate the viewer projection. */
    public static final class MessageChanged implements Payload {
        public final String id;
        public final long revision;
        public MessageChanged(String id, long revision) {
            this.id = ChatValues.id(id);
            if (revision < 1) throw new IllegalArgumentException("Invalid revision");
            this.revision = revision;
        }
    }
    public static final class Receipt implements Payload {
        public final String conversationId, userId;
        public final long delivered, read;
        public Receipt(String conversationId, String userId, long delivered, long read) {
            this.conversationId = ChatValues.id(conversationId);
            this.userId = ChatValues.id(userId);
            if (read < 0 || delivered < read || delivered > ChatMessage.MAX_SEQ)
                throw new IllegalArgumentException("Invalid receipt");
            this.delivered = delivered;
            this.read = read;
        }
    }
    public static final class Typing implements Payload {
        public final String userId;
        public final boolean value;
        public final Instant expiresAt;
        public Typing(String userId, boolean value, Instant expiresAt) {
            this.userId = ChatValues.id(userId); this.value = value;
            this.expiresAt = java.util.Objects.requireNonNull(expiresAt);
        }
    }
    public static final class Presence implements Payload {
        public enum State { ONLINE, OFFLINE, UNKNOWN }
        public final String userId;
        public final State state;
        public final Instant lastSeenAt;
        public Presence(String userId, State state, Instant lastSeenAt) {
            this.userId = ChatValues.id(userId);
            this.state = java.util.Objects.requireNonNull(state);
            this.lastSeenAt = state == State.UNKNOWN ? null : lastSeenAt;
        }
    }
    public static final class Membership implements Payload {
        public enum Action { ADDED, REMOVED, ROLE_CHANGED }
        public final String userId;
        public final Action action;
        public Membership(String userId, Action action) {
            this.userId = ChatValues.id(userId); this.action = java.util.Objects.requireNonNull(action);
        }
    }
    public static final class SessionRevoked implements Payload { }
    /** conversation.updated / poll.updated invalidation for Social consumers. */
    public static final class Invalidated implements Payload {
        public enum Kind { CONVERSATION, POLL }
        public final Kind kind;
        public final String id;
        public final long version;
        public Invalidated(Kind kind, String id, long version) {
            this.kind = java.util.Objects.requireNonNull(kind); this.id = ChatValues.id(id);
            if (version < 0 || kind == Kind.POLL && version == 0)
                throw new IllegalArgumentException("Invalid invalidation version");
            this.version = version;
        }
    }
    /** call.invited / call.updated; Social fetches Call and enforces version/session/media lifecycle. */
    public static final class CallChanged implements Payload {
        public final String callId;
        public final long version;
        public final boolean invited;
        public CallChanged(String callId, long version, boolean invited) {
            this.callId = ChatValues.id(callId);
            if (version < 1) throw new IllegalArgumentException("Invalid call version");
            this.version = version; this.invited = invited;
        }
    }
    public static final class IncomingSignal implements Payload {
        public final String fromUserId;
        public final CallSignal signal;
        public IncomingSignal(String fromUserId, CallSignal signal) {
            this.fromUserId = ChatValues.id(fromUserId);
            this.signal = java.util.Objects.requireNonNull(signal);
        }
    }
}
