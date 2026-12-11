package com.example.androidmessageapp.shell;

public final class StartupTestRunner extends androidx.test.runner.AndroidJUnitRunner {
    @Override public android.app.Application newApplication(ClassLoader loader, String name, android.content.Context context)
            throws InstantiationException, IllegalAccessException, ClassNotFoundException {
        return super.newApplication(getClass().getClassLoader(), StartupTestApplication.class.getName(), context);
    }
}
