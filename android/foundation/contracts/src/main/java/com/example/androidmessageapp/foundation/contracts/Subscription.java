package com.example.androidmessageapp.foundation.contracts;

/** close is idempotent; cancellation must suppress later callbacks. */
public interface Subscription extends AutoCloseable {
    @Override void close();
    Subscription NONE = () -> { };
}
