package com.example.androidmessageapp.feature.identity;

import android.net.Uri;
import com.example.androidmessageapp.core.network.Api;

public interface AvatarHost {
    public Api.Task loadAvatar(String attachmentId, Api.Callback callback);

    public Api.Task uploadAvatar(Uri uri, Api.Callback callback);
}

