package com.example.androidmessageapp.feature.chat.data;

import com.example.androidmessageapp.feature.chat.data.AttachmentModels.DownloadResult;
import com.example.androidmessageapp.feature.chat.data.AttachmentModels.Metadata;
import com.example.androidmessageapp.feature.chat.data.AttachmentModels.UploadRequest;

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

/*
 * Adapter obligations: upload must consume Source as a bounded stream and
 * report bytes through ProgressCallback; download must write only to the
 * supplied destination and delete partial output on cancellation/failure.
 * Subscription.close() must cancel the underlying HTTP body and bind the
 * request to the supplied SessionScope. These are port requirements, not a
 * fake fallback or a claim that the owner HTTP implementation exists here.
 */
