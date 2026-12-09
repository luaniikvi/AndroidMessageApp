package com.example.androidmessageapp.chat.data;

import com.example.androidmessageapp.chat.data.AttachmentModels.DownloadResult;
import com.example.androidmessageapp.chat.data.AttachmentModels.Metadata;
import com.example.androidmessageapp.chat.data.AttachmentModels.UploadRequest;

/**
 * Narrow N3/N2 adapter seam for multipart upload and binary download.
 * Implementations bind the supplied session and cancel the underlying request
 * from Subscription.close(). They must not fall back to a fake on failures.
 */
public interface AttachmentApi {
    interface ProgressCallback {
        void onProgress(AttachmentTransfer.Progress progress);
    }

    Subscription upload(SessionScope session, UploadRequest request,
            AttachmentTransfer.Source source, ProgressCallback progress,
            ChatApi.Callback<Metadata> callback);

    Subscription download(SessionScope session, String attachmentId,
            AttachmentTransfer.Destination destination, ProgressCallback progress,
            ChatApi.Callback<DownloadResult> callback);
}
