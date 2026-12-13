package com.example.androidmessageapp.core.ui;

public interface SocialScreen extends AutoCloseable {
    default void onStart() { }
    default void onStop() { }
    @Override void close();
}
