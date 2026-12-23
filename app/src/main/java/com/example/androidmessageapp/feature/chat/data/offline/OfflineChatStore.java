package com.example.androidmessageapp.feature.chat.data.offline;

import com.example.androidmessageapp.feature.chat.model.ChatMessage;
import com.example.androidmessageapp.feature.chat.model.ChatValues;
import com.example.androidmessageapp.feature.chat.model.SendFileRequest;
import com.example.androidmessageapp.feature.chat.model.SendTextRequest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Durable, account-scoped port for cached chat history, drafts and immutable pending commands.
 *
 * <p>Every entry is namespaced by (server, user, conversation). Implementations must persist an
 * accepted send BEFORE the caller starts the network request; success means the bytes are durable.
 * Callers clear the input draft only after {@link #enqueue} reports success. A rejected executor or
 * a disk failure reports a failure and leaves the caller-owned draft untouched.
 *
 * <p>Pending commands are immutable: the same clientMessageId is never rewritten with a different
 * body, so retrying after a lost acknowledgement is idempotent. File commands store uploaded
 * attachment ids only - never a temporary content URI or a private grant. No credential is stored.
 */
public interface OfflineChatStore extends AutoCloseable {
    int MAX_TEXT = 4000;
    int MAX_PENDING = 100;
    int MAX_HISTORY = 200;

    /** Recovers the draft, pending commands and bounded history for one conversation. */
    void load(Scope scope, Callback<Snapshot> callback);

    /** Stores the draft (empty string clears) without any network or credential state. */
    void saveDraft(Scope scope, String draft, Callback<Void> callback);

    /** Durably records an accepted immutable command before the caller starts sending it. */
    void enqueue(Scope scope, Command command, Callback<Void> callback);

    /** Drops a pending command once a server echo with that clientMessageId is reconciled. */
    void acknowledge(Scope scope, String clientMessageId, Callback<Void> callback);

    /** Merges authoritative rows into the bounded cache, newest-first policy by sequence. */
    void cache(Scope scope, List<Message> messages, Callback<Void> callback);

    /** Removes a cached row after a recall so a stale payload is never re-displayed. */
    void remove(Scope scope, String messageId, Callback<Void> callback);

    /** Fences the whole conversation cache after server revocation or a failed re-auth. */
    void dropConversation(Scope scope, Callback<Void> callback);

    /** Deletes every conversation owned by a user on one server after logout/account swap. */
    void clearAccount(String serverId, String userId, Callback<Void> callback);

    /** Stops accepting work. Later calls fail with {@link Failure#CLOSED}; the executor is owned by
     * the caller and is never shut down here. */
    @Override
    void close();

    interface Callback<T> {
        void onSuccess(T value);

        void onFailure(Failure failure);
    }

    /** Safe failure code only; never carries payload text, ids or tokens. */
    final class Failure {
        public static final Failure IO_FAILURE = new Failure("IO_FAILURE");
        public static final Failure CORRUPT_STORE = new Failure("CORRUPT_STORE");
        public static final Failure CLOSED = new Failure("CLOSED");
        public static final Failure REJECTED = new Failure("REJECTED");
        public static final Failure CONFLICT = new Failure("CONFLICT");
        public static final Failure LIMIT = new Failure("LIMIT");
        public static final Failure INVALID_INPUT = new Failure("INVALID_INPUT");

        public final String code;

        private Failure(String code) {
            this.code = code;
        }
    }

    /** Validated (server, user, conversation) namespace. Ids are UUIDs; the server may be an origin. */
    final class Scope {
        public final String serverId;
        public final String userId;
        public final String conversationId;

        public Scope(String serverId, String userId, String conversationId) {
            this.serverId = server(serverId);
            this.userId = ChatValues.id(userId);
            this.conversationId = ChatValues.id(conversationId);
        }

        static String server(String value) {
            if (value == null || value.isEmpty() || value.length() > 200 || !value.equals(value.trim())) {
                throw new IllegalArgumentException("Invalid server");
            }
            for (int index = 0; index < value.length(); index++) {
                char character = value.charAt(index);
                if (Character.isISOControl(character)) {
                    throw new IllegalArgumentException("Invalid server");
                }
            }
            return value;
        }

        @Override
        public boolean equals(Object other) {
            if (this == other) return true;
            if (!(other instanceof Scope)) return false;
            Scope that = (Scope) other;
            return serverId.equals(that.serverId) && userId.equals(that.userId)
                    && conversationId.equals(that.conversationId);
        }

        @Override
        public int hashCode() {
            return Objects.hash(serverId, userId, conversationId);
        }
    }

    enum Kind { TEXT, FILE }

    /** Exact immutable send body. The body is never edited; a retry reuses the same instance shape. */
    final class Command {
        public final String clientMessageId;
        public final Kind kind;
        public final String text;
        public final String replyToMessageId;
        public final List<String> attachmentIds;
        public final Instant createdAt;

        private Command(String clientMessageId, Kind kind, String text, String replyToMessageId,
                List<String> attachmentIds, Instant createdAt) {
            this.clientMessageId = ChatValues.id(clientMessageId);
            this.kind = Objects.requireNonNull(kind);
            this.createdAt = Objects.requireNonNull(createdAt);
            if (kind == Kind.TEXT) {
                this.text = ChatValues.text(text, MAX_TEXT, true);
                if (!attachmentIds.isEmpty()) throw new IllegalArgumentException("Text has attachments");
            } else {
                this.text = ChatValues.text(text, MAX_TEXT, false);
                if (attachmentIds.isEmpty() || attachmentIds.size() > 5) {
                    throw new IllegalArgumentException("Invalid attachments");
                }
            }
            ArrayList<String> validated = new ArrayList<>();
            for (String attachmentId : attachmentIds) {
                String id = ChatValues.id(attachmentId);
                if (validated.contains(id)) throw new IllegalArgumentException("Duplicate attachment");
                validated.add(id);
            }
            this.attachmentIds = Collections.unmodifiableList(validated);
            this.replyToMessageId = replyToMessageId == null ? null : ChatValues.id(replyToMessageId);
        }

        public static Command of(SendTextRequest request) {
            Objects.requireNonNull(request);
            return new Command(request.clientMessageId, Kind.TEXT, request.text,
                    request.replyToMessageId, Collections.emptyList(), Instant.now());
        }

        public static Command of(SendFileRequest request) {
            Objects.requireNonNull(request);
            return new Command(request.clientMessageId, Kind.FILE, request.text,
                    request.replyToMessageId, request.attachmentIds, Instant.now());
        }

        public static Command restore(String clientMessageId, Kind kind, String text,
                String replyToMessageId, List<String> attachmentIds, Instant createdAt) {
            Objects.requireNonNull(attachmentIds);
            return new Command(clientMessageId, kind, text, replyToMessageId, attachmentIds, createdAt);
        }

        /** Retry identity is the same command body; createdAt is not part of the payload. */
        public boolean samePayload(Command other) {
            return other != null && kind == other.kind && Objects.equals(text, other.text)
                    && Objects.equals(replyToMessageId, other.replyToMessageId)
                    && attachmentIds.equals(other.attachmentIds);
        }
    }

    /** Bounded private cache row. Recalled rows keep identity only; payload is cleared. */
    final class Message {
        public final String id;
        public final String clientMessageId;
        public final String senderId;
        public final Kind kind;
        public final String text;
        public final String replyToMessageId;
        public final String replySenderId;
        public final List<Attachment> attachments;
        public final boolean recalled;
        public final long sequence;
        public final Instant createdAt;

        public final ChatMessage.GroupEvent groupCall;

        Message(String id, String clientMessageId, String senderId, Kind kind, String text,
                String replyToMessageId, List<Attachment> attachments, boolean recalled,
                long sequence, Instant createdAt, String replySenderId, ChatMessage.GroupEvent groupCall) {
            this.groupCall = recalled ? null : groupCall;
            this.replySenderId = replyToMessageId == null || replySenderId == null ? null : ChatValues.id(replySenderId);
            this.id = ChatValues.id(id);
            this.clientMessageId = ChatValues.id(clientMessageId);
            this.senderId = ChatValues.id(senderId);
            this.kind = Objects.requireNonNull(kind);
            this.sequence = sequence;
            this.createdAt = Objects.requireNonNull(createdAt);
            if (sequence < 1) throw new IllegalArgumentException("Invalid sequence");
            this.recalled = recalled;
            if (recalled) {
                if (text != null || replyToMessageId != null || !attachments.isEmpty()) {
                    throw new IllegalArgumentException("Recalled payload must be cleared");
                }
                this.text = null;
                this.replyToMessageId = null;
                this.attachments = Collections.emptyList();
            } else {
                this.text = ChatValues.text(text, MAX_TEXT, kind == Kind.TEXT);
                this.replyToMessageId = replyToMessageId == null ? null : ChatValues.id(replyToMessageId);
                ArrayList<Attachment> validated = new ArrayList<>();
                for (Attachment attachment : attachments) {
                    if (validated.contains(attachment)) {
                        throw new IllegalArgumentException("Duplicate attachment");
                    }
                    validated.add(attachment);
                }
                if (kind == Kind.TEXT && !validated.isEmpty()) throw new IllegalArgumentException("Text has attachments");
                if (kind == Kind.FILE && validated.isEmpty()) throw new IllegalArgumentException("Missing attachments");
                this.attachments = Collections.unmodifiableList(validated);
            }
        }

        /** Returns null for unsupported types (e.g. polls) so the cache never mis-renders them. */
        public static Message of(ChatMessage message) {
            Objects.requireNonNull(message);
            Kind kind;
            if (message.type == ChatMessage.Type.TEXT) kind = Kind.TEXT;
            else if (message.type == ChatMessage.Type.FILE) kind = Kind.FILE;
            else return null;
            ArrayList<Attachment> attachments = new ArrayList<>();
            for (ChatMessage.Attachment attachment : message.attachments) {
                attachments.add(new Attachment(attachment.id, attachment.fileName, attachment.mimeType,
                        attachment.sizeBytes, attachment.createdAt));
            }
            String replyTo = message.replyTo == null ? null : message.replyTo.messageId;
            return new Message(message.id, message.clientMessageId, message.senderId, kind,
                    message.recalled ? null : message.text,
                    message.recalled ? null : replyTo,
                    message.recalled ? Collections.emptyList() : attachments,
                    message.recalled, message.seq, message.createdAt,
                    message.replyTo == null ? null : message.replyTo.senderId, message.groupCall);
        }

        public static Message restore(String id, String clientMessageId, String senderId, Kind kind,
                String text, String replyToMessageId, List<Attachment> attachments, boolean recalled,
                long sequence, Instant createdAt) {
            Objects.requireNonNull(attachments);
            return new Message(id, clientMessageId, senderId, kind, text, replyToMessageId,
                    attachments, recalled, sequence, createdAt, null, null);
        }
    }

    /** Cached attachment metadata; no bytes, URL or grant is ever persisted. */
    final class Attachment {
        public final String id;
        public final String fileName;
        public final String mimeType;
        public final long sizeBytes;
        public final Instant createdAt;

        public Attachment(String id, String fileName, String mimeType, long sizeBytes,
                Instant createdAt) {
            this.id = ChatValues.id(id);
            this.fileName = checked(fileName);
            this.mimeType = checked(mimeType);
            if (sizeBytes < 0) throw new IllegalArgumentException("Invalid attachment size");
            this.sizeBytes = sizeBytes;
            this.createdAt = Objects.requireNonNull(createdAt);
        }

        private static String checked(String value) {
            if (value == null || value.isEmpty() || value.length() > 300) {
                throw new IllegalArgumentException("Invalid attachment metadata");
            }
            for (int index = 0; index < value.length(); index++) {
                if (Character.isISOControl(value.charAt(index))) {
                    throw new IllegalArgumentException("Invalid attachment metadata");
                }
            }
            return value;
        }

        @Override
        public boolean equals(Object other) {
            if (this == other) return true;
            if (!(other instanceof Attachment)) return false;
            Attachment that = (Attachment) other;
            return id.equals(that.id) && fileName.equals(that.fileName)
                    && mimeType.equals(that.mimeType) && sizeBytes == that.sizeBytes
                    && createdAt.equals(that.createdAt);
        }

        @Override
        public int hashCode() {
            return Objects.hash(id, fileName, mimeType, sizeBytes, createdAt);
        }
    }

    /** Immutable recovery result; caller must still revalidate membership before display. */
    final class Snapshot {
        public final String draft;
        public final List<Command> pending;
        public final List<Message> history;

        public Snapshot(String draft, List<Command> pending, List<Message> history) {
            this.draft = draft == null ? "" : draft;
            this.pending = Collections.unmodifiableList(new ArrayList<>(pending));
            this.history = Collections.unmodifiableList(new ArrayList<>(history));
        }

        public static Snapshot empty() {
            return new Snapshot("", Collections.emptyList(), Collections.emptyList());
        }
    }
}
