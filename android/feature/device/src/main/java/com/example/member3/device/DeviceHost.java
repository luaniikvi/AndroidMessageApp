package com.example.member3.device;

import android.content.Context;
import android.view.View;
import androidx.lifecycle.LifecycleOwner;
import com.example.member3.network.Api;
import com.example.member3.network.SessionStore;
import java.util.Map;

public interface DeviceHost {
    public Api deviceApi();

    public SessionStore sessionStore();

    public void themeChanged(int mode);

    public void openConversation(String conversationId);

    public View createChatSurface(Context context, String conversationId, String host, LifecycleOwner owner);

    public void surfaceVisible(String surfaceId, String conversationId);

    public void removeSurface(String surfaceId);

    public void incomingCall(Map<String, String> payload);
}

