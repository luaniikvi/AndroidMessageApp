package com.example.androidmessageapp.shell;

import android.os.Handler;
import android.os.Looper;
import com.example.androidmessageapp.BuildConfig;
import com.example.member3.device.DeviceCoordinator;
import com.example.member3.device.PushRegistration;
import com.example.member3.network.SessionStore;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.messaging.FirebaseMessaging;
import java.util.Map;

/** Uses the production session. Provider token is installation state, never an auth credential. */
final class ProductionPush {
    private final Handler main = new Handler(Looper.getMainLooper());
    private final SessionStore sessions;
    private final DeviceCoordinator device;
    private final PushRegistration registration;
    private FirebaseMessaging messaging;
    private String state = "disabled";
    private long tokenRevision;

    ProductionPush(ProductionApplication app, SessionStore sessions, DeviceCoordinator device) {
        this.sessions = sessions; this.device = device;
        registration = new PushRegistration((token, done) ->
                device.register(token, (data, error) -> main.post(() -> done.accept(error == null))));
        if (!BuildConfig.FCM_ENABLED) return;
        try {
            try { FirebaseApp.getInstance(); }
            catch (IllegalStateException missing) {
                FirebaseApp.initializeApp(app, new FirebaseOptions.Builder()
                        .setApplicationId(BuildConfig.FCM_APPLICATION_ID).setApiKey(BuildConfig.FCM_API_KEY)
                        .setProjectId(BuildConfig.FCM_PROJECT_ID).setGcmSenderId(BuildConfig.FCM_SENDER_ID).build());
            }
            messaging = FirebaseMessaging.getInstance();
            messaging.setAutoInitEnabled(true);
            state = "configured";
            sessions.observeState().observeForever(ignored -> {
                registration.session(sessions.sessionId());
                if (sessions.userId() != null) refresh();
            });
            refresh();
        } catch (RuntimeException failure) { state = "unavailable"; }
    }

    String state() { return state; }
    void refresh() {
        if (messaging == null) return;
        registration.retry();
        long expected = tokenRevision;
        messaging.getToken().addOnCompleteListener(result -> {
            if (expected != tokenRevision) return;
            if (result.isSuccessful()) token(result.getResult());
            else state = "unavailable";
        });
    }
    void token(String token) {
        main.post(() -> {
            if (messaging == null) return;
            tokenRevision++;
            state = "configured";
            registration.session(sessions.sessionId());
            registration.token(token);
        });
    }
    void payload(Map<String, String> payload) {
        if (messaging != null) device.dispatch(payload);
    }
}
