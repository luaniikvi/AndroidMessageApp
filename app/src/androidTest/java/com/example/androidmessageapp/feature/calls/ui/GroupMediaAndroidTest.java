package com.example.androidmessageapp.feature.calls.ui;

import android.webkit.WebView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.androidmessageapp.feature.chat.HostActivity;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.Test;
import static org.junit.Assert.*;

public class GroupMediaAndroidTest {
    // Opt in only on an emulator provisioned with microphone permission.
    @Test public void localRoomCapturesAndReleasesAudio() throws Exception {
        org.junit.Assume.assumeTrue("true".equals(InstrumentationRegistry.getArguments().getString("groupMedia")));
        try (ActivityScenario<HostActivity> scene = ActivityScenario.launch(HostActivity.class)) {
            CountDownLatch ready = new CountDownLatch(1);
            AtomicReference<WebView> ref = new AtomicReference<>();
            scene.onActivity(host -> {
                WebView web = new WebView(host);
                host.setContentView(web);
                ref.set(web);
                try {
                    GroupCallActivity.loadRoom(web, "test", false, () -> true, ready::countDown);
                } catch (java.io.IOException error) { throw new AssertionError(error); }
            });
            assertTrue(ready.await(15, TimeUnit.SECONDS));
            String packet = "null";
            for (int i=0; i<40 && "null".equals(packet); i++) {
                Thread.sleep(250);
                CompletableFuture<String> value = new CompletableFuture<>();
                scene.onActivity(a -> ref.get().evaluateJavascript("outgoing()", value::complete));
                packet = value.get(4, TimeUnit.SECONDS);
            }
            assertTrue(packet, packet.contains("signals"));
            CompletableFuture<String> end = new CompletableFuture<>();
            scene.onActivity(a -> ref.get().evaluateJavascript("leave();stream.getAudioTracks()[0].readyState",end::complete));
            assertEquals("\"ended\"", end.get(4,TimeUnit.SECONDS));
            scene.onActivity(a -> {
                WebView web = ref.get();
                ((android.view.ViewGroup)web.getParent()).removeView(web);
                web.destroy();
            });
        }
    }
}
