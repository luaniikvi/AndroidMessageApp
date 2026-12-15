package com.example.androidmessageapp.feature.chat.data;

/** Idempotent, nonblocking cancellation; late callbacks must still be fenced by the consumer. */
public interface Subscription extends AutoCloseable {
    Subscription NONE = () -> { };

    @Override
    void close();
}
