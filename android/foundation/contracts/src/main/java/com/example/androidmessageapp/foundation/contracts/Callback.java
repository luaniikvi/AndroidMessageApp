package com.example.androidmessageapp.foundation.contracts;

public interface Callback<T> {
    void onSuccess(T value);
    void onError(ApiError error);
}
