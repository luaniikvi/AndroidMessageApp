package com.example.androidmessageapp.di;

/** Application startup is available before an authenticated shell exists. */
public interface StartupHost {
    ProductionBootstrap startup();
    void openAuthentication();
}
