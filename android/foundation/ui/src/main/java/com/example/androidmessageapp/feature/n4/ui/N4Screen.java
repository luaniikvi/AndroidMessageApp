package com.example.androidmessageapp.feature.n4.ui;

public interface N4Screen extends AutoCloseable {
    default void onStart() { }
    default void onStop() { }
    @Override void close();
}
