package com.example.androidmessageapp.foundation.contracts;

/** Host N3 implements registration; N4 does not replace the application's navigator. */
public interface RouteRegistry {
    void register(Route.Name name, Entry entry);
    interface Entry { void open(Route route); }
}
