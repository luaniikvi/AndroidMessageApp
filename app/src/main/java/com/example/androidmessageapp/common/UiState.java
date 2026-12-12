package com.example.androidmessageapp.common;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.androidmessageapp.domain.ErrorCode;

/**
 * Immutable snapshot of one screen's data plus its load state. The View renders {@link #data()}
 * and switches on {@link #status()}; it never mutates the object.
 *
 * @param <T> payload of the screen: a list for list screens, a single row for a command result.
 */
public final class UiState<T> {

    public enum Status { IDLE, LOADING, SUCCESS, ERROR }

    @NonNull
    private final Status status;
    @Nullable
    private final T data;
    @Nullable
    private final ErrorCode error;

    private UiState(@NonNull Status status, @Nullable T data, @Nullable ErrorCode error) {
        this.status = status;
        this.data = data;
        this.error = error;
    }

    @NonNull
    public static <T> UiState<T> idle(@Nullable T data) {
        return new UiState<>(Status.IDLE, data, null);
    }

    @NonNull
    public static <T> UiState<T> loading(@Nullable T data) {
        return new UiState<>(Status.LOADING, data, null);
    }

    @NonNull
    public static <T> UiState<T> success(@Nullable T data) {
        return new UiState<>(Status.SUCCESS, data, null);
    }

    @NonNull
    public static <T> UiState<T> error(@Nullable T data, @NonNull ErrorCode error) {
        return new UiState<>(Status.ERROR, data, error);
    }

    @NonNull
    public Status status() {
        return status;
    }

    @Nullable
    public T data() {
        return data;
    }

    /** Failure cause for {@link Status#ERROR}; throws on any other status. */
    @NonNull
    public ErrorCode error() {
        if (error == null) throw new IllegalStateException("Status " + status + " has no error");
        return error;
    }

    @Nullable
    public ErrorCode errorOrNull() {
        return error;
    }

    public boolean isLoading() {
        return status == Status.LOADING;
    }

    public boolean isSuccess() {
        return status == Status.SUCCESS;
    }

    public boolean isError() {
        return status == Status.ERROR;
    }
}

