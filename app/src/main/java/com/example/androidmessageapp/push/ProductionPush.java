package com.example.androidmessageapp.push;

import com.example.androidmessageapp.App;
import android.os.Handler;
import android.os.Looper;
import com.example.androidmessageapp.BuildConfig;
import com.example.androidmessageapp.feature.device.platform.DeviceCoordinator;
import com.example.androidmessageapp.feature.device.data.PushRegistration;
import com.example.androidmessageapp.core.network.SessionStore;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.messaging.FirebaseMessaging;
import java.util.Map;

/** Uses the production session. Provider token is installation state, never an auth credential. */
public final class ProductionPush {
    private final Handler main = new Handler(Looper.getMainLooper());
    private final SessionStore sessions;
    private final DeviceCoordinator device;
    private final PushRegistration registration;
    private FirebaseMessaging messaging;
    private String state = "disabled";
    private long tokenRevision;
    private long retryDelay = 5_000;
    private final Runnable retry = this::refresh;

    private void retryLater() {
        if (sessions.userId() == null || main.hasCallbacks(retry)) return;
        main.postDelayed(retry, retryDelay);
        retryDelay = Math.min(300_000, retryDelay * 2);
    }

    public void foreground() {
        if (main.hasCallbacks(retry)) refresh();
    }

    public ProductionPush(App app, SessionStore sessions, DeviceCoordinator device) {
        this.sessions = sessions; this.device = device;
        registration = new PushRegistration((token, done) ->
                device.register(token, (data, error) -> main.post(() -> {
                    done.accept(error == null);
                    if (BuildConfig.DEBUG) android.util.Log.d("ProductionPush",
                            error == null ? "Device registered" : "Registration failed");
                    if (error == null) {
                        main.removeCallbacks(retry);
                        retryDelay = 5_000;
                    } else if (error.status == 0 || error.status >= 500 || error.status == 429) {
                        retryLater();
                    }
                })));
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
                else main.removeCallbacks(retry);
            });
            refresh();
        } catch (RuntimeException failure) { state = "unavailable"; }
    }

    public String state() { return state; }
    public void refresh() {
        if (messaging == null) return;
        main.removeCallbacks(retry);
        registration.retry();
        long expected = tokenRevision;
        messaging.getToken().addOnCompleteListener(result -> {
            if (expected != tokenRevision) return;
            if (result.isSuccessful()) token(result.getResult());
            else { state = "unavailable"; retryLater(); }
        });
    }
    public void token(String token) {
        main.post(() -> {
            if (messaging == null) return;
            tokenRevision++;
            state = "configured";
            registration.session(sessions.sessionId());
            registration.token(token);
        });
    }
    public void payload(Map<String, String> payload) {
        payload(payload, () -> {});
    }
    public void payload(Map<String, String> payload, Runnable done) {
        if (messaging != null) device.dispatch(payload, done);
        else done.run();
    }
}
