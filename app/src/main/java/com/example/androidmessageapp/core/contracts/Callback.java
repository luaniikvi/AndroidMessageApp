package com.example.androidmessageapp.core.contracts;

public interface Callback<T> {
    void onSuccess(T value);
    void onError(ApiError error);
}
