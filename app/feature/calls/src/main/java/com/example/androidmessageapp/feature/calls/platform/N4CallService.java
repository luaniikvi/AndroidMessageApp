package com.example.androidmessageapp.feature.calls.platform;

import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.IBinder;
import androidx.core.app.ServiceCompat;
import com.example.androidmessageapp.feature.calls.CallsHost;
import com.example.androidmessageapp.feature.calls.CallsRuntime;

/** Foreground service begins only after the visible call screen has obtained runtime grants. */
public final class N4CallService extends Service {
    private CallsHost graph;
    private OutgoingRingback ringback;
    private final androidx.lifecycle.Observer<com.example.androidmessageapp.feature.calls.model.Call> callObserver = call -> {
        if (graph == null || graph.isClosed() || !graph.calls().hasConsent() || call == null) {
            ringback.stop();
            return;
        }
        ringback.update(call, graph.actorId());
        if (!call.ended()) graph.notifications().updateOngoing(call.id);
    };
    private final androidx.lifecycle.Observer<Boolean> endingObserver = ending -> {
        if (Boolean.TRUE.equals(ending)) ringback.stop();
    };
    private boolean observing;
    @Override public void onCreate() {
        super.onCreate();
        ringback = new OutgoingRingback(this);
    }
    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        graph = CallsRuntime.current();
        if (graph == null || graph.isClosed() || !graph.calls().hasConsent()) { stopSelf(); return START_NOT_STICKY; }
        boolean video = intent != null && "VIDEO".equals(intent.getStringExtra("mode"));
        int types = ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE | (video ? ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA : 0);
        try {
            com.example.androidmessageapp.feature.calls.model.Call call = graph.calls().call.getValue();
            ServiceCompat.startForeground(this, CallNotifications.SERVICE_ID, graph.notifications().ongoing(call == null ? null : call.id), types);
            graph.calls().serviceReady(this);
            if (!observing) {
                observing = true;
                graph.calls().call.observeForever(callObserver);
                graph.calls().ending.observeForever(endingObserver);
            }
        } catch (RuntimeException e) { graph.calls().permissionDenied(); stopSelf(); }
        return START_NOT_STICKY;
    }
    @Override public void onTaskRemoved(Intent rootIntent) { if (graph != null && !graph.isClosed()) graph.calls().end(); stopSelf(); }
    @Override public void onDestroy() {
        ringback.stop();
        if (graph != null) {
            if (observing) {
                graph.calls().call.removeObserver(callObserver);
                graph.calls().ending.removeObserver(endingObserver);
            }
            if (!graph.isClosed()) graph.calls().serviceStopped(this);
        }
        super.onDestroy();
    }
    @Override public IBinder onBind(Intent intent) { return null; }
}
