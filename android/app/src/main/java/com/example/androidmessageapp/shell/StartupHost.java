package com.example.androidmessageapp.shell;

/** Application startup is available before an authenticated shell exists. */
public interface StartupHost {
    ProductionBootstrap startup();
    void openAuthentication();
}
