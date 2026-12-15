package com.example.androidmessageapp.core.contracts;

/** close is idempotent; cancellation must suppress later callbacks. */
public interface Subscription extends AutoCloseable {
    @Override void close();
    Subscription NONE = () -> { };
}
