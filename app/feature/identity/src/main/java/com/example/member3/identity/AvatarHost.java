package com.example.member3.identity;

import android.net.Uri;
import com.example.member3.network.Api;

public interface AvatarHost {
    public Api.Task loadAvatar(String attachmentId, Api.Callback callback);

    public Api.Task uploadAvatar(Uri uri, Api.Callback callback);
}

