package com.example.member3.device;

import com.example.androidmessageapp.foundation.contracts.ChatSurfaceFactory;
import com.example.member3.network.Api;
import com.example.member3.network.SessionStore;
import java.util.Map;

public interface DeviceHost {
    public Api deviceApi();

    public SessionStore sessionStore();

    public void themeChanged(int mode);

    public void openConversation(String conversationId);

    public ChatSurfaceFactory chatSurfaces();

    public void incomingCall(Map<String, String> payload);
}

