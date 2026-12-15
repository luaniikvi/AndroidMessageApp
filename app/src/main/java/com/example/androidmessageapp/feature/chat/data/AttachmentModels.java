package com.example.androidmessageapp.feature.chat.data;

import com.example.androidmessageapp.feature.chat.model.ChatMessage;
import com.example.androidmessageapp.feature.chat.model.ChatValues;
import java.time.Instant;
import java.util.Objects;

/** Transport-neutral attachment metadata; binary bytes never enter these models. */
public final class AttachmentModels {
    private AttachmentModels() { }

    public static final class UploadRequest {
        public final ChatMessage.Purpose purpose;
        public final String conversationId;
        public final String fileName;
        public final String mimeType;
        public final long sizeBytes;

        public UploadRequest(ChatMessage.Purpose purpose, String conversationId,
                String fileName, String mimeType, long sizeBytes) {
            this.purpose = Objects.requireNonNull(purpose);
            if (purpose != ChatMessage.Purpose.AVATAR && conversationId == null) {
                throw new IllegalArgumentException("Conversation required");
            }
            this.conversationId = conversationId == null ? null : ChatValues.id(conversationId);
            this.fileName = safeFileName(fileName);
            this.mimeType = AttachmentSecurity.requireMime(mimeType, purpose);
            if (sizeBytes < 0 || sizeBytes > AttachmentTransfer.MAX_BYTES) {
                throw new IllegalArgumentException("Invalid attachment size");
            }
            this.sizeBytes = sizeBytes;
        }
    }

    public static final class Metadata {
        public final String id;
        public final ChatMessage.Purpose purpose;
        public final String fileName;
        public final String mimeType;
        public final long sizeBytes;
        public final Instant createdAt;

        public Metadata(String id, ChatMessage.Purpose purpose, String fileName, String mimeType,
                long sizeBytes, Instant createdAt) {
            this.id = ChatValues.id(id);
            this.purpose = Objects.requireNonNull(purpose);
            this.fileName = safeFileName(fileName);
            this.mimeType = AttachmentSecurity.requireMime(mimeType, purpose);
            if (sizeBytes < 0 || sizeBytes > AttachmentTransfer.MAX_BYTES) {
                throw new IllegalArgumentException("Invalid attachment size");
            }
            this.sizeBytes = sizeBytes;
            this.createdAt = Objects.requireNonNull(createdAt);
        }
    }

    public static final class DownloadResult {
        public final Metadata metadata;
        public DownloadResult(Metadata metadata) {
            this.metadata = Objects.requireNonNull(metadata);
        }
    }

    static String safeFileName(String name) {
        if (name == null || name.length() == 0 || name.length() > 255
                || name.indexOf('\u0000') >= 0 || name.contains("/") || name.contains("\\")
                || ".".equals(name) || "..".equals(name)) {
            throw new IllegalArgumentException("Invalid file name");
        }
        return name;
    }
}
