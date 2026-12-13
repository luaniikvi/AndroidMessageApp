package com.example.androidmessageapp.foundation.contracts;

import android.net.Uri;
import android.widget.ImageView;

/** Shared upload/content implementation supplied by the host, not by Social. */
public interface AttachmentGateway {
    Subscription uploadGroupAvatar(Uri uri, String conversationId, Callback<String> attachmentId);
    /** Must enforce access, downsample, and clear/revoke a previous request on close. */
    Subscription loadAvatar(String attachmentId, ImageView target);
}
