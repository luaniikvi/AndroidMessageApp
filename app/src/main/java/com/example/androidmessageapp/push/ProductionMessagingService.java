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
        App app = (App) getApplication();
        String type = message.getData().get("type");
        if (!"call.incoming".equals(type) && !"call.ended".equals(type)) {
            app.pushPayload(message.getData());
            return;
        }
        // FCM owns this worker only until the callback returns. Keep its execution
        // window through session restore and call verification, never block the UI.
        java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(1);
        app.callPush(message.getData(), done::countDown);
        try { done.await(8, java.util.concurrent.TimeUnit.SECONDS); }
        catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); }
    }
}
