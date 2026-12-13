package com.example.androidmessageapp.feature.chat.data;

import com.example.androidmessageapp.feature.chat.model.ChatMessage;
import com.example.androidmessageapp.feature.chat.model.MessagePage;
import com.example.androidmessageapp.feature.chat.model.SendTextRequest;

/**
 * N5 messaging boundary pending N3/social's shared HttpTransport/SessionProvider types.
 * Implementations bind credentials to the supplied scope, never a later current account.
 * Calls start on the repository's I/O executor and return promptly. Complete once on any thread.
 * Decode v1 success/error envelopes; only TOKEN_EXPIRED may use N3 refreshOnce.
 * Never substitute a fake on transport failure. Closing a request cancels underlying I/O.
 */
public interface ChatApi {
    interface Callback<T> {
        void onSuccess(T value);
        void onFailure(ChatFailure failure);
    }

    // POST /api/v1/conversations/{id}/messages (201 or idempotent 200)
    Subscription sendText(SessionScope session, String conversationId, SendTextRequest request,
            Callback<ChatMessage> callback);

    // GET /api/v1/conversations/{id}/messages?before=&limit= (null before omits query)
    Subscription history(SessionScope session, String conversationId, String before, int limit,
            Callback<MessagePage> callback);

    // GET /api/v1/conversations/{id}/messages/search?q=&cursor=&limit=
    Subscription search(SessionScope session, String conversationId, String query, String cursor,
            int limit, Callback<MessagePage> callback);

    /** GET /api/v1/conversations/{id}/pins — the full pin list, independent of the page
     * currently loaded, so a pin outside the visible window is still reachable. The default
     * keeps simple/test APIs source-compatible; production implements it. */
    default Subscription pins(SessionScope session, String conversationId, String cursor, int limit,
            Callback<MessagePage> callback) {
        callback.onFailure(new ChatFailure("UNSUPPORTED"));
        return Subscription.NONE;
    }
}
