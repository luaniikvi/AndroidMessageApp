package com.example.androidmessageapp.core.network;

import java.util.Objects;
import java.util.function.LongConsumer;

/** Session-bound binary transport. No bytes escape until the complete body is validated.
 * The chat bridge must copy this bounded result into its private destination using
 * AttachmentTransfer; transport success alone does not publish a downloaded file.
 */
public final class AttachmentDownloadClient {
    public static final class Request {
        public final String attachmentId, mimeType;
        public final long sizeBytes;

        /** Size and MIME must come from authenticated attachment metadata. */
        public Request(String attachmentId, String mimeType, long sizeBytes) {
            if (attachmentId == null
                    || !attachmentId.matches("[0-9a-fA-F]{8}(-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}")
                    || mimeType == null || !mimeType.matches("[a-z0-9.+-]+/[a-z0-9.+-]+")
                    || sizeBytes < 0 || sizeBytes > 10L * 1024 * 1024) {
                throw new IllegalArgumentException("Invalid download");
            }
            this.attachmentId = attachmentId; this.mimeType = mimeType; this.sizeBytes = sizeBytes;
        }
    }

    private final HttpApi api;
    private final long identity;
    AttachmentDownloadClient(HttpApi api, long identity) { this.api = api; this.identity = identity; }

    /** Callback data is byte[]; partial bodies and HTTP error bodies are never returned. */
    public Api.Task download(Request request, LongConsumer progress, Api.Callback callback) {
        return api.downloadAttachment(identity, Objects.requireNonNull(request),
                Objects.requireNonNull(progress), Objects.requireNonNull(callback));
    }
}
