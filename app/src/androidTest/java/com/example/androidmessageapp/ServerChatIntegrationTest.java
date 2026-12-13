package com.example.androidmessageapp;

import android.os.Handler;
import android.os.Looper;
import android.content.Intent;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import com.example.androidmessageapp.demo.ServerChatRepository;
import com.example.androidmessageapp.demo.ServerChatActivity;
import com.example.androidmessageapp.demo.ServerMessage;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.Assert.*;
import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.matcher.ViewMatchers.*;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.action.ViewActions.*;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.allOf;

@RunWith(AndroidJUnit4.class)
public class ServerChatIntegrationTest {
    private final Handler main = new Handler(Looper.getMainLooper());
    private String address() {
        return InstrumentationRegistry.getArguments().getString("serverUrl", "http://127.0.0.1:3199");
    }
    private void await(CountDownLatch latch) throws Exception {
        assertTrue("Server không phản hồi trong 15 giây", latch.await(15, TimeUnit.SECONDS));
    }
    private ServerChatRepository.Events events(CountDownLatch connected, CountDownLatch received, AtomicReference<String> id) {
        return new ServerChatRepository.Events() {
            @Override public void connected(boolean ready, String problem) { if (ready) connected.countDown(); }
            @Override public void invalidated(String value) { if (value != null) { id.set(value); received.countDown(); } }
            @Override public void typing(boolean active) {}
        };
    }
    @Test public void twoAccountsSendReceiveAndRetryWithoutDuplicate() throws Exception {
        ServerChatRepository alice = new ServerChatRepository(address(), "alice");
        ServerChatRepository bob = new ServerChatRepository(address(), "bob");
        try {
            CountDownLatch connected = new CountDownLatch(2), received = new CountDownLatch(1);
            AtomicReference<String> eventId = new AtomicReference<>();
            main.post(() -> {
                alice.start(events(connected, new CountDownLatch(0), new AtomicReference<>()));
                bob.start(events(connected, received, eventId));
            });
            await(connected);
            String clientId = UUID.randomUUID().toString(), text = "Android " + clientId;
            AtomicReference<ServerMessage> sent = new AtomicReference<>();
            AtomicReference<String> error = new AtomicReference<>();
            CountDownLatch posted = new CountDownLatch(1);
            alice.send(text, clientId, (value, problem) -> { sent.set(value); error.set(problem); posted.countDown(); });
            await(posted); assertNull(error.get()); assertNotNull(sent.get()); await(received);
            assertEquals(sent.get().id, eventId.get());
            CountDownLatch retried = new CountDownLatch(1);
            alice.send(text, clientId, (value, problem) -> { assertNull(problem); assertEquals(sent.get().id, value.id); retried.countDown(); });
            await(retried);
            CountDownLatch history = new CountDownLatch(1);
            bob.history(null, (page, problem) -> {
                assertNull(problem); assertEquals(1, page.items.stream().filter(m -> m.clientId.equals(clientId)).count());
                history.countDown();
            });
            await(history);
        } finally { main.post(() -> { alice.close(); bob.close(); }); }
    }
    @Test public void screenConnectsSendsAndSurvivesRotation() throws Exception {
        android.content.Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        context.getSharedPreferences("server-chat-demo", 0).edit().clear()
                .putString("address", address()).putInt("account", 0).commit();
        try (ActivityScenario<ServerChatActivity> screen = ActivityScenario.launch(new Intent(context, ServerChatActivity.class))) {
            onView(withId(R.id.connect)).perform(click());
            waitText(R.id.connection, "Đã kết nối");
            String text = "Màn hình " + UUID.randomUUID();
            onView(withId(R.id.composer)).perform(replaceText(text), closeSoftKeyboard());
            onView(withId(R.id.send)).perform(click());
            long until = System.currentTimeMillis() + 15000;
            while (true) {
                try { onView(withText(text)).check(matches(isDisplayed())); break; }
                catch (AssertionError | androidx.test.espresso.NoMatchingViewException e) {
                    if (System.currentTimeMillis() > until) throw e;
                    Thread.sleep(200);
                }
            }
            screen.recreate();
            waitText(R.id.connection, "Đã kết nối");
            onView(withText(text)).check(matches(isDisplayed()));
        } finally {
            context.getSharedPreferences("server-chat-demo", 0).edit().clear().commit();
        }
    }
    @Test public void screenMenuReactsPinsAndSearches() throws Exception {
        android.content.Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        context.getSharedPreferences("server-chat-demo", 0).edit().clear()
                .putString("address", address()).putInt("account", 0).commit();
        try (ActivityScenario<ServerChatActivity> screen = ActivityScenario.launch(new Intent(context, ServerChatActivity.class))) {
            onView(withId(R.id.connect)).perform(click());
            waitText(R.id.connection, "Đã kết nối");
            String text = "menu-" + UUID.randomUUID();
            onView(withId(R.id.composer)).perform(replaceText(text), closeSoftKeyboard());
            onView(withId(R.id.send)).perform(click());
            waitMessage(text);
            onView(allOf(withId(R.id.content), withText(containsString(text)))).perform(longClick());
            onView(withText("Biểu cảm")).perform(click());
            onView(withText("❤️ Yêu thích")).perform(click());
            waitMessage(text + "\n❤️ 1");
            onView(allOf(withId(R.id.content), withText(containsString(text)))).perform(longClick());
            onView(withText("Ghim")).perform(click());
            waitMessage("📌 " + text);
            onView(withId(R.id.pins)).perform(click()); waitText(R.id.viewLabel, "Tin đã ghim");
            waitMessage(text);
            onView(withId(R.id.search)).perform(click());
            onView(withHint("Từ khóa trong hội thoại")).perform(replaceText(text), closeSoftKeyboard());
            onView(withText("Tìm")).perform(click());
            waitText(R.id.viewLabel, "Tìm kiếm"); waitMessage(text);
            onView(withId(R.id.backToChat)).perform(click());
            String output = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir");
            if (output != null) {
                java.io.File dir = new java.io.File(output); dir.mkdirs();
                android.graphics.Bitmap screenshot = InstrumentationRegistry.getInstrumentation().getUiAutomation().takeScreenshot();
                if (screenshot != null) try (java.io.OutputStream out = new java.io.FileOutputStream(new java.io.File(dir, "chat-actions.png"))) {
                    screenshot.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out);
                }
            }
        } finally { context.getSharedPreferences("server-chat-demo", 0).edit().clear().commit(); }
    }
    private void waitMessage(String text) throws Exception {
        long until = System.currentTimeMillis() + 15000;
        while (true) {
            try { onView(allOf(withId(R.id.content), withText(containsString(text)))).check(matches(isDisplayed())); return; }
            catch (AssertionError | androidx.test.espresso.NoMatchingViewException e) {
                if (System.currentTimeMillis() > until) throw e;
                Thread.sleep(200);
            }
        }
    }
    private void waitText(int id, String value) throws Exception {
        long until = System.currentTimeMillis() + 15000;
        while (true) {
            try { onView(withId(id)).check(matches(withText(containsString(value)))); return; }
            catch (AssertionError e) {
                if (System.currentTimeMillis() > until) throw e;
                Thread.sleep(200);
            }
        }
    }
}