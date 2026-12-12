package com.example.androidmessageapp.ui.common;

import androidx.annotation.NonNull;
import androidx.lifecycle.ViewModel;
import androidx.lifecycle.ViewModelProvider;

/** Creates one ViewModel with no View or Activity dependency; the factory receives the graph. */
public final class ViewModelFactory<VM extends ViewModel> implements ViewModelProvider.Factory {

    /** Builds the ViewModel from the shared {@code AppContainer}. */
    public interface Builder<VM extends ViewModel> {
        @NonNull
        VM create();
    }

    private final Builder<VM> builder;

    public ViewModelFactory(@NonNull Builder<VM> builder) {
        this.builder = builder;
    }

    @NonNull
    @Override
    @SuppressWarnings("unchecked")
    public <T extends ViewModel> T create(@NonNull Class<T> modelClass) {
        VM viewModel = builder.create();
        if (!modelClass.isInstance(viewModel)) {
            throw new IllegalArgumentException(
                    "Factory for " + viewModel.getClass().getName() + " cannot create "
                            + modelClass.getName());
        }
        return (T) viewModel;
    }
}
