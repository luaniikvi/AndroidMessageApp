package com.example.androidmessageapp.common;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.androidmessageapp.domain.ErrorCode;

/**
 * Outcome of one data operation. Every repository/use case reports either a value or a
 * {@link ErrorCode}, never both, so the ViewModel can map failures to one-shot UI events.
 */
public final class Result<T> {

    private final T value;
    private final ErrorCode error;
    private final boolean success;

    private Result(@Nullable T value, @Nullable ErrorCode error, boolean success) {
        this.value = value;
        this.error = error;
        this.success = success;
    }

    @NonNull
    public static <T> Result<T> success(@Nullable T value) {
        return new Result<>(value, null, true);
    }

    @NonNull
    public static <T> Result<T> failure(@NonNull ErrorCode error) {
        return new Result<>(null, error, false);
    }

    public boolean isSuccess() {
        return success;
    }

    @Nullable
    public T value() {
        return value;
    }

    @NonNull
    public ErrorCode error() {
        if (error == null) throw new IllegalStateException("Successful result has no error");
        return error;
    }

    @NonNull
    public T valueOr(@NonNull T fallback) {
        return value == null ? fallback : value;
    }
}
