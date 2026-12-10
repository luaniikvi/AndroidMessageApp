package com.example.androidmessageapp.chat.data;

/** Optional host-bound transport capabilities for message actions and attachment transfer. */
public interface ChatFeatureApi extends ChatActions.Api, ChatFileApi, AttachmentApi { }
