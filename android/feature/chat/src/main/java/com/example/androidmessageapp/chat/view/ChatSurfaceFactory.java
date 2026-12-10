package com.example.androidmessageapp.chat.view;

import android.content.Context;
import android.view.ViewGroup;
import androidx.lifecycle.LifecycleOwner;
import androidx.lifecycle.ViewModelStoreOwner;
import com.example.androidmessageapp.chat.data.ChatRepository;
import com.example.androidmessageapp.realtime.ChatRealtime;

/** Narrow host seam for the MAIN activity and BUBBLE surface. */
public interface ChatSurfaceFactory {
    ChatSurface create(Context context, ViewGroup container, String conversationId,
            ChatSurfaceSession.Host host, LifecycleOwner lifecycleOwner,
            ViewModelStoreOwner viewModelStoreOwner, ChatRepository.Conversation conversation,
            ChatRealtime realtime, ChatSurfaceSession.Visibility visibility,
            ChatNavigation navigation);
}
