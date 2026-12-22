package com.example.androidmessageapp.feature.chat.data;

/** Optional host-bound transport capabilities for message actions and attachment transfer. */
public interface ChatFeatureApi extends ChatActions.Api, ChatFileApi, AttachmentApi {
    /** Resolve an off-page attachment without inserting an isolated row into history. */
    default Subscription original(SessionScope session, String id,
            ChatApi.Callback<com.example.androidmessageapp.feature.chat.model.ChatMessage> callback) {
        callback.onFailure(new ChatFailure("UNAVAILABLE"));
        return Subscription.NONE;
    }
}
