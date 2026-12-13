package com.example.androidmessageapp.common;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * One-shot payload. LiveData replays its value on every observer registration (rotation, back
 * stack); an Event lets the View act exactly once per emission.
 */
public final class Event<T> {

    private final T content;
    private boolean handled;

    public Event(@Nullable T content) {
        this.content = content;
    }

    @Nullable
    public T contentIfNotHandled() {
        if (handled) return null;
        handled = true;
        return content;
    }

    @Nullable
    public T peek() {
        return content;
    }

    @NonNull
    public static <T> Event<T> of(@Nullable T content) {
        return new Event<>(content);
    }
}
