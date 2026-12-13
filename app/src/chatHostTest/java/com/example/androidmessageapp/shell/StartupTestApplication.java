package com.example.androidmessageapp.shell;

/** Only the launcher startup boundary; no HTTP, persistent credentials or providers. */
public final class StartupTestApplication extends android.app.Application implements StartupHost {
    ProductionBootstrap bootstrap;
    int authOpens;
    @Override public ProductionBootstrap startup() { return bootstrap; }
    @Override public void openAuthentication() { authOpens++; }
}
