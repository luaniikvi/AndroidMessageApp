package com.example.androidmessageapp.feature.chat.ui;

import android.content.Context;
import android.os.Looper;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.LifecycleOwner;
import androidx.lifecycle.ViewModelStoreOwner;
import com.example.androidmessageapp.feature.chat.data.ChatFeatureApi;
import com.example.androidmessageapp.feature.chat.data.ChatRepository;
import com.example.androidmessageapp.core.contracts.ChatSurfaceFactory;
import com.example.androidmessageapp.feature.chat.data.remote.ChatRealtime;
import java.util.Objects;
import java.util.function.Function;

/** Application-scoped adapter. Resolvers must not capture an Activity or an old session.
 * Resolve current session data per creation; navigation is created for this host only.
 */
public final class HostedChatSurfaceFactory implements ChatSurfaceFactory {
    public static final class Binding {
        final ChatRepository.Conversation conversation;
        final ChatRealtime realtime;
        final ChatFeatureApi features;
        public Binding(ChatRepository.Conversation conversation, ChatRealtime realtime,
                ChatFeatureApi features) {
            this.conversation = Objects.requireNonNull(conversation);
            this.realtime = Objects.requireNonNull(realtime);
            this.features = features;
        }
    }

    private final Function<String, Binding> bindings;
    private final Function<Context, ChatNavigation> navigation;
    private final ChatSurfaceSession.Visibility visibility;

    public HostedChatSurfaceFactory(Function<String, Binding> bindings,
            ChatSurfaceSession.Visibility visibility, Function<Context, ChatNavigation> navigation) {
        this.bindings = Objects.requireNonNull(bindings);
        this.visibility = Objects.requireNonNull(visibility);
        this.navigation = Objects.requireNonNull(navigation);
    }

    @Override public ChatSurface create(Context context, String conversationId, Host host,
            LifecycleOwner owner, ViewModelStoreOwner models) {
        if (Looper.myLooper() != Looper.getMainLooper())
            throw new IllegalStateException("Chat surfaces require main thread");
        Objects.requireNonNull(context); Objects.requireNonNull(host);
        Objects.requireNonNull(owner); Objects.requireNonNull(models);
        if (owner.getLifecycle().getCurrentState() == Lifecycle.State.DESTROYED)
            throw new IllegalStateException("Chat host destroyed");
        Binding binding = Objects.requireNonNull(bindings.apply(conversationId));
        if (!binding.conversation.id.equals(conversationId) || !binding.conversation.snapshot().active)
            throw new IllegalStateException("Chat session unavailable");
        return ChatEntry.attach(context, null, conversationId,
                ChatSurfaceSession.Host.valueOf(host.name()), owner, models,
                binding.conversation, binding.realtime, visibility, navigation.apply(context),
                binding.features);
    }
}
