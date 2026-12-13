package com.example.androidmessageapp.foundation.contracts;

/** Social app shell owns registration. Other owners supply entries through this port. */
public interface RouteRegistry {
    void register(Route.Name name, Entry entry);
    interface Entry { void open(Route route); }
}
