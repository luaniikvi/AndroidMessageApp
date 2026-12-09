package com.example.androidmessageapp.foundation.contracts;

import android.view.View;
import androidx.lifecycle.LifecycleOwner;

/** N5 supplies the chat surface; N3 can host it in a bubble without importing chat. */
public interface ChatSurfaceFactory {
    enum Host { MAIN, BUBBLE }
    ChatSurface create(String conversationId, Host host, LifecycleOwner lifecycleOwner);

    /** The implementation binds to the supplied lifecycle and releases its own room lease. */
    interface ChatSurface extends AutoCloseable {
        View view();
        @Override void close();
    }
}
