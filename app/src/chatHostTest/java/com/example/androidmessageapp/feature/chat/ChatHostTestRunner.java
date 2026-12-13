package com.example.androidmessageapp.feature.chat;

import android.app.Application;
import android.content.Context;
import androidx.test.runner.AndroidJUnitRunner;

/** Opt-in runner for the isolated DeviceHost fixture, never used by production. */
public final class ChatHostTestRunner extends AndroidJUnitRunner {
    @Override public Application newApplication(ClassLoader loader, String name, Context context)
            throws InstantiationException, IllegalAccessException, ClassNotFoundException {
        return super.newApplication(getClass().getClassLoader(),
                ChatHostTestApplication.class.getName(), context);
    }
}
