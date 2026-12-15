package com.example.androidmessageapp.feature.chat.ui;

import android.net.Uri;
import com.example.androidmessageapp.feature.chat.data.Subscription;
import java.util.function.Consumer;

/** Host-owned routes. Callbacks are one-shot actions, never replayed screen state. */
public interface ChatNavigation {
    /** Releases callbacks owned by one surface, even if the Activity is still resumed. */
    default void onSurfaceClosed() { }
    enum CallMode { AUDIO, VIDEO }
    void openGroup(String conversationId);
    void openPoll(String pollId);
    void startCall(String conversationId, CallMode mode);
    void conversationPicked(String requestId, String conversationId);
    /** Returns null on cancellation; close must release the callback. */
    Subscription pickConversation(String requestId, Consumer<String> result);
    /** Host launches its system document picker with a narrow read grant. */
    Subscription pickAttachment(String requestId, Consumer<Uri> result);
    /** User-requested open of a completed private file. Host must use FileProvider with a
     * narrow read grant, never a file URI. Output is deleted on cancel/logout/model disposal;
     * host must copy it to owned storage before retaining it beyond this session. */
    void openAttachment(java.io.File privateFile,
            com.example.androidmessageapp.feature.chat.data.AttachmentModels.Metadata metadata);
}
