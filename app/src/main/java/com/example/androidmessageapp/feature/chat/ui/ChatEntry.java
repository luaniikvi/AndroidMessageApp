package com.example.androidmessageapp.feature.chat.ui;

import android.content.Context;
import android.view.ViewGroup;
import androidx.lifecycle.LifecycleOwner;
import androidx.lifecycle.ViewModelProvider;
import androidx.lifecycle.ViewModelStoreOwner;
import com.example.androidmessageapp.feature.chat.data.ChatRepository;
import com.example.androidmessageapp.feature.chat.data.ChatFeatureApi;
import com.example.androidmessageapp.feature.chat.data.Subscription;
import com.example.androidmessageapp.feature.chat.data.remote.ChatRealtime;

/** Shared UI entry for Social's MAIN route and N3's BUBBLE host. */
public final class ChatEntry {
    private ChatEntry() { }

    /** Entry used by the app-shell owner for the full-screen chat route. */
    public static ChatSurface attachMain(Context context, ViewGroup container,
            String conversationId, LifecycleOwner lifecycleOwner,
            ViewModelStoreOwner viewModelStoreOwner, ChatRepository.Conversation conversation,
            ChatRealtime realtime, ChatSurfaceSession.Visibility visibility,
            ChatNavigation navigation) {
        return attach(context, container, conversationId, ChatSurfaceSession.Host.MAIN,
                lifecycleOwner, viewModelStoreOwner, conversation, realtime, visibility,
                navigation);
    }

    /** Entry used by the bubble host; it owns an independent visibility lease. */
    public static ChatSurface attachBubble(Context context, ViewGroup container,
            String conversationId, LifecycleOwner lifecycleOwner,
            ViewModelStoreOwner viewModelStoreOwner, ChatRepository.Conversation conversation,
            ChatRealtime realtime, ChatSurfaceSession.Visibility visibility,
            ChatNavigation navigation) {
        return attach(context, container, conversationId, ChatSurfaceSession.Host.BUBBLE,
                lifecycleOwner, viewModelStoreOwner, conversation, realtime, visibility,
                navigation);
    }

    public static ChatSurface attach(Context context, ViewGroup container, String conversationId,
            ChatSurfaceSession.Host host, LifecycleOwner lifecycleOwner,
            ViewModelStoreOwner viewModelStoreOwner, ChatRepository.Conversation conversation,
            ChatRealtime realtime, ChatSurfaceSession.Visibility visibility,
            ChatNavigation navigation) {
        return attach(context, container, conversationId, host, lifecycleOwner, viewModelStoreOwner,
                conversation, realtime, visibility, navigation, null);
    }

    /** Host overload that binds the real message-action and attachment adapters. */
    public static ChatSurface attach(Context context, ViewGroup container, String conversationId,
            ChatSurfaceSession.Host host, LifecycleOwner lifecycleOwner,
            ViewModelStoreOwner viewModelStoreOwner, ChatRepository.Conversation conversation,
            ChatRealtime realtime, ChatSurfaceSession.Visibility visibility,
            ChatNavigation navigation, ChatFeatureApi features) {
        ChatViewModel model = new ViewModelProvider(viewModelStoreOwner,
                new ViewModelProvider.Factory() {
                    @Override public <T extends androidx.lifecycle.ViewModel> T create(Class<T> type) {
                        if (type != ChatViewModel.class) throw new IllegalArgumentException("Unknown ViewModel");
                        return type.cast(new ChatViewModel(conversation));
                    }
                }).get("chat:" + conversationId + ":session:" + conversation.sessionGeneration(),
                        ChatViewModel.class);
        ChatSurfaceSession.Leases leases = id -> {
            ChatRealtime.Surface realtimeSurface = realtime.open(id);
            return new ChatSurfaceSession.Lease() {
                @Override public void visibleMessages(java.util.Collection<String> ids) {
                    realtimeSurface.visibleMessages(ids);
                }
                @Override public void typing(boolean value) { realtimeSurface.typing(value); }
                @Override public java.util.Set<String> typingUsers() { return realtimeSurface.typingUsers(); }
                @Override public com.example.androidmessageapp.feature.chat.data.ChatFailure syncFailure() {
                    return realtimeSurface.syncFailure();
                }
                @Override public void retrySync() { realtimeSurface.retrySync(); }
                @Override public void close() { realtimeSurface.close(); }
            };
        };
        ChatSurfaceSession session = new ChatSurfaceSession(conversationId, host, visibility,
                leases, () -> conversation.snapshot().active);
        ChatSurface surface = new ChatSurface(context, conversationId, model, session, navigation,
                features,
                // The banner must react to CONNECT/DISCONNECT, not only to chat data changing.
                listener -> realtime.addConnectionListener(state -> {
                    if (state == com.example.androidmessageapp.core.contracts.RealtimeClient
                            .ConnectionState.CONNECTED
                            || state == com.example.androidmessageapp.core.contracts.RealtimeClient
                            .ConnectionState.DISCONNECTED) listener.run();
                }));
        if (container != null) container.addView(surface.view(), new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        surface.bind(lifecycleOwner);
        return surface;
    }
}
