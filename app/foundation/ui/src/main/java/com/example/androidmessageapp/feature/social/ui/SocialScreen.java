package com.example.androidmessageapp.feature.social.ui;

public interface SocialScreen extends AutoCloseable {
    default void onStart() { }
    default void onStop() { }
    @Override void close();
}
