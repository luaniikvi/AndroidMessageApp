package com.example.androidmessageapp.ui.common;

import androidx.annotation.NonNull;
import androidx.lifecycle.ViewModel;

import java.util.concurrent.Executor;

/**
 * Base ViewModel that owns the "deliver on main" hop. Use cases and repositories complete on a
 * worker thread; subclasses post with {@link #post(Runnable)} so no LiveData write happens off main.
 */
public abstract class BaseViewModel extends ViewModel {

    private final Executor main;

    protected BaseViewModel(@NonNull Executor main) {
        this.main = main;
    }

    /** Runs {@code action} on the main thread, now or after the current worker task finishes. */
    protected final void post(@NonNull Runnable action) {
        main.execute(action);
    }
}
