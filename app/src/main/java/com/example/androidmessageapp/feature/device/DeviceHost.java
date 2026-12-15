package com.example.androidmessageapp.feature.device;

import com.example.androidmessageapp.core.contracts.ChatSurfaceFactory;
import com.example.androidmessageapp.core.network.Api;
import com.example.androidmessageapp.core.network.SessionStore;
import java.util.Map;

public interface DeviceHost {
    public Api deviceApi();

    public SessionStore sessionStore();

    /** Shared logout coordinator (device unregister + server revoke + fenced local clear). */
    public void logout();

    public void themeChanged(int mode);

    public void openConversation(String conversationId);

    public ChatSurfaceFactory chatSurfaces();

    public void incomingCall(Map<String, String> payload);
}

