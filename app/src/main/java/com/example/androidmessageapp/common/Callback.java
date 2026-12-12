package com.example.androidmessageapp.common;

/** Single async completion contract shared by repositories and use cases. */
public interface Callback<T> {
    void onResult(Result<T> result);
}
