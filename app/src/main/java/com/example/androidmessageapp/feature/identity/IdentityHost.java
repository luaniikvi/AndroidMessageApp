package com.example.androidmessageapp.feature.identity;

import com.example.androidmessageapp.core.network.Api;
import com.example.androidmessageapp.core.network.SessionStore;

public interface IdentityHost {
    public Api identityApi();

    public SessionStore sessionStore();

    public void authenticated();

    public void openChat(String var1);

    public void openSettings();

    /** Opens the signed-in account's own profile ("Hồ sơ của tôi"). */
    public void openProfile();

    public void logout();
}

