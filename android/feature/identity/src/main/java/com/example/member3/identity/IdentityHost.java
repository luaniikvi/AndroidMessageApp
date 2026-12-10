package com.example.member3.identity;

import com.example.member3.network.Api;
import com.example.member3.network.SessionStore;

public interface IdentityHost {
    public Api identityApi();

    public SessionStore sessionStore();

    public void authenticated();

    public void openChat(String var1);

    public void openSettings();

    public void logout();
}

