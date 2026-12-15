package com.example.androidmessageapp.push;

import com.example.androidmessageapp.App;
import com.google.firebase.messaging.FirebaseMessagingService;
import com.google.firebase.messaging.RemoteMessage;

/** Data payloads only. DeviceCoordinator and call repositories remain the trust boundary. */
public final class ProductionMessagingService extends FirebaseMessagingService {
    @Override public void onNewToken(String token) {
        ((App) getApplication()).pushToken(token);
    }
    @Override public void onMessageReceived(RemoteMessage message) {
        ((App) getApplication()).pushPayload(message.getData());
    }
}
