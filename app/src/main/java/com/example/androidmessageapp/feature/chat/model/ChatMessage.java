package com.example.androidmessageapp.feature.chat.model;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/** Immutable v1 Message projection; not a Room entity or a JSON envelope. */
public final class ChatMessage {
    public static final long MAX_SEQ = 9_007_199_254_740_991L;
    public enum Type { TEXT, FILE, POLL }
    public enum Purpose { CHAT, AVATAR, GROUP_AVATAR }

    public final String id;
    public final String clientMessageId;
    public final String conversationId;
    public final String senderId;
    public final long seq;
    public final Type type;
    public final String text;
    public final List<Attachment> attachments;
    public final String pollId;
    public final ReplyPreview replyTo;
    public final boolean forwarded;
    public final boolean recalled;
    public final List<ReactionCount> reactions;
    public final boolean pinned;
    public final ReceiptCounts receiptCounts;
    public final Instant createdAt;
    public final long revision;
    public final GroupEvent groupCall;

    public static final class GroupEvent {
        public enum Kind { START, JOIN, LEAVE, VIDEO, END }
        public final String roomId;
        public final boolean video;
        public final Kind kind;
        public final long seconds;
        public GroupEvent(String roomId, boolean video, Kind kind, long seconds) {
            this.roomId = ChatValues.id(roomId);
            this.video = video;
            this.kind = Objects.requireNonNull(kind);
            this.seconds = Math.max(0, seconds);
        }
    }

    public ChatMessage(String id, String clientMessageId, String conversationId, String senderId,
            long seq, Type type, String text, List<Attachment> attachments, String pollId,
            ReplyPreview replyTo, boolean forwarded, boolean recalled, List<ReactionCount> reactions,
            boolean pinned, ReceiptCounts receiptCounts, Instant createdAt, long revision) {
        this(id, clientMessageId, conversationId, senderId, seq, type, text, attachments, pollId,
                replyTo, forwarded, recalled, reactions, pinned, receiptCounts, createdAt, revision, null);
    }

    public ChatMessage(String id, String clientMessageId, String conversationId, String senderId,
            long seq, Type type, String text, List<Attachment> attachments, String pollId,
            ReplyPreview replyTo, boolean forwarded, boolean recalled, List<ReactionCount> reactions,
            boolean pinned, ReceiptCounts receiptCounts, Instant createdAt, long revision, GroupEvent groupCall) {
        this.groupCall = type == Type.TEXT && !recalled && !forwarded ? groupCall : null;
        this.id = ChatValues.id(id);
        this.clientMessageId = ChatValues.id(clientMessageId);
        this.conversationId = ChatValues.id(conversationId);
        this.senderId = ChatValues.id(senderId);
        if (seq < 1 || seq > MAX_SEQ || revision < 1) {
            throw new IllegalArgumentException("Invalid message version/order");
        }
        this.seq = seq;
        this.revision = revision;
        this.type = Objects.requireNonNull(type);
        this.text = ChatValues.text(text, 4000, !recalled && type == Type.TEXT);
        this.attachments = immutable(attachments);
        this.pollId = pollId == null ? null : ChatValues.id(pollId);
        this.replyTo = replyTo;
        this.forwarded = forwarded;
        this.recalled = recalled;
        this.reactions = immutable(reactions);
        this.pinned = pinned;
        this.receiptCounts = Objects.requireNonNull(receiptCounts);
        this.createdAt = Objects.requireNonNull(createdAt);
        if (recalled) {
            if (text != null || !attachments.isEmpty() || pollId != null || replyTo != null
                    || pinned || !reactions.isEmpty()) {
                throw new IllegalArgumentException("Recalled payload must be cleared");
            }
        } else if ((type == Type.TEXT && (!attachments.isEmpty() || pollId != null))
                || (type == Type.FILE && (attachments.isEmpty() || attachments.size() > 5
                        || pollId != null))
                || (type == Type.POLL && (pollId == null || text != null || !attachments.isEmpty()))) {
            throw new IllegalArgumentException("Invalid message payload");
        }
    }

    public String clientKey() {
        return senderId + ":" + clientMessageId;
    }

    /** Counts advance independently of content revision, using the original recipient cohort. */
    public ChatMessage advanceReceipts(ReceiptCounts incoming) {
        if (incoming.recipientCount != receiptCounts.recipientCount) {
            throw new IllegalArgumentException("Receipt cohort changed");
        }
        ReceiptCounts counts = new ReceiptCounts(receiptCounts.recipientCount,
                Math.max(receiptCounts.deliveredCount, incoming.deliveredCount),
                Math.max(receiptCounts.readCount, incoming.readCount));
        return new ChatMessage(id, clientMessageId, conversationId, senderId, seq, type, text,
                attachments, pollId, replyTo, forwarded, recalled, reactions, pinned, counts,
                createdAt, revision, groupCall);
    }

    private static <T> List<T> immutable(List<T> values) {
        ArrayList<T> copy = new ArrayList<>(Objects.requireNonNull(values));
        for (T value : copy) {
            Objects.requireNonNull(value);
        }
        return Collections.unmodifiableList(copy);
    }

    public static final class Attachment {
        public final String id;
        public final Purpose purpose;
        public final String fileName;
        public final String mimeType;
        public final long sizeBytes;
        public final Instant createdAt;

        public Attachment(String id, Purpose purpose, String fileName, String mimeType,
                long sizeBytes, Instant createdAt) {
            this.id = ChatValues.id(id);
            this.purpose = Objects.requireNonNull(purpose);
            this.fileName = Objects.requireNonNull(fileName);
            this.mimeType = Objects.requireNonNull(mimeType);
            if (sizeBytes < 0) {
                throw new IllegalArgumentException("Invalid attachment size");
            }
            this.sizeBytes = sizeBytes;
            this.createdAt = Objects.requireNonNull(createdAt);
        }
    }

    public static final class ReplyPreview {
        public final String messageId;
        public final String senderId;
        public final String textPreview;
        public final Type type;
        public final boolean recalled;

        public ReplyPreview(String messageId, String senderId, String textPreview, Type type,
                boolean recalled) {
            this.messageId = ChatValues.id(messageId);
            this.senderId = ChatValues.id(senderId);
            this.textPreview = recalled ? null : textPreview;
            this.type = Objects.requireNonNull(type);
            this.recalled = recalled;
        }
    }

    public static final class ReactionCount {
        public final String emoji;
        public final int count;
        public final boolean mine;

        public ReactionCount(String emoji, int count, boolean mine) {
            if (!("like".equals(emoji) || "heart".equals(emoji) || "laugh".equals(emoji)
                    || "surprise".equals(emoji) || "sad".equals(emoji) || "angry".equals(emoji))
                    || count < 1) {
                throw new IllegalArgumentException("Invalid reaction");
            }
            this.emoji = emoji;
            this.count = count;
            this.mine = mine;
        }
    }

    public static final class ReceiptCounts {
        public final int recipientCount;
        public final int deliveredCount;
        public final int readCount;

        public ReceiptCounts(int recipientCount, int deliveredCount, int readCount) {
            if (readCount < 0 || deliveredCount < readCount || recipientCount < deliveredCount) {
                throw new IllegalArgumentException("Invalid receipt counts");
            }
            this.recipientCount = recipientCount;
            this.deliveredCount = deliveredCount;
            this.readCount = readCount;
        }
    }
}
