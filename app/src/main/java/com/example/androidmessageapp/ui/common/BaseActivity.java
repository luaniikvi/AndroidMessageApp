package com.example.androidmessageapp.ui.common;

import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;

import androidx.activity.EdgeToEdge;
import androidx.annotation.LayoutRes;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.example.androidmessageapp.di.AppContainer;

/**
 * Base for screens: owns the shared {@link AppContainer}, turns both {@code setContentView}
 * overloads edge-to-edge, and provides the one place a ViewModel factory is created.
 */
public abstract class BaseActivity extends AppCompatActivity {

    private AppContainer container;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
    }

    /** Lazy graph so a screen that needs no storage never opens the database. */
    protected final AppContainer container() {
        if (container == null) container = AppContainer.create(this);
        return container;
    }

    @Override
    public void setContentView(View view) {
        super.setContentView(view);
        applyWindowInsets(view);
    }

    @Override
    public void setContentView(@LayoutRes int layoutResID) {
        super.setContentView(layoutResID);
        View contentView = ((ViewGroup) findViewById(android.R.id.content)).getChildAt(0);
        if (contentView != null) {
            applyWindowInsets(contentView);
        }
    }

    private void applyWindowInsets(View rootView) {
        ViewCompat.setOnApplyWindowInsetsListener(rootView, (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });
    }
}
