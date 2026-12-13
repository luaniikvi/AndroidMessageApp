package com.example.androidmessageapp.shell;

import com.google.firebase.messaging.FirebaseMessagingService;
import com.google.firebase.messaging.RemoteMessage;

/** Data payloads only. DeviceCoordinator and call repositories remain the trust boundary. */
public final class ProductionMessagingService extends FirebaseMessagingService {
    @Override public void onNewToken(String token) {
        ((ProductionApplication) getApplication()).pushToken(token);
    }
    @Override public void onMessageReceived(RemoteMessage message) {
        ((ProductionApplication) getApplication()).pushPayload(message.getData());
    }
}
