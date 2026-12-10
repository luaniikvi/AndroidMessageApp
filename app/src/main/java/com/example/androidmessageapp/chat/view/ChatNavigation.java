package com.example.androidmessageapp.chat.view;

import android.net.Uri;
import com.example.androidmessageapp.chat.data.Subscription;
import java.util.function.Consumer;

/** Host-owned routes. Callbacks are one-shot actions, never replayed screen state. */
public interface ChatNavigation {
    enum CallMode { AUDIO, VIDEO }
    void openGroup(String conversationId);
    void openPoll(String pollId);
    void startCall(String conversationId, CallMode mode);
    void conversationPicked(String requestId, String conversationId);
    /** Returns null on cancellation; close must release the callback. */
    Subscription pickConversation(String requestId, Consumer<String> result);
    /** Host launches its system document picker with a narrow read grant. */
    Subscription pickAttachment(String requestId, Consumer<Uri> result);
}
