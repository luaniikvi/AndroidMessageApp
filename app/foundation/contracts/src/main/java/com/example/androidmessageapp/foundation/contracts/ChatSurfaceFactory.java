package com.example.androidmessageapp.foundation.contracts;

import android.content.Context;
import android.view.View;
import androidx.lifecycle.LifecycleOwner;
import androidx.lifecycle.ViewModelStoreOwner;

/** Shared MAIN/BUBBLE host seam. Calls and close run on the main thread.
 * The factory is application scoped; only the returned surface may retain host objects.
 * Each surface owns its lifecycle and room lease; closing it never closes the session.
 */
public interface ChatSurfaceFactory {
    enum Host { MAIN, BUBBLE }
    ChatSurface create(Context context, String conversationId, Host host,
            LifecycleOwner lifecycleOwner, ViewModelStoreOwner viewModelStoreOwner);

    interface ChatSurface extends AutoCloseable {
        /** Unattached root, ready for setContentView or insertion into a route container. */
        View view();
        @Override void close();
    }
}
