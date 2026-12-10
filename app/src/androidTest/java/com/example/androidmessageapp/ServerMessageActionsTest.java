package com.example.androidmessageapp;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.androidmessageapp.demo.ServerChatRepository;
import com.example.androidmessageapp.demo.ServerMessage;
import com.example.androidmessageapp.demo.ServerFileTransfer;
import android.net.Uri;
import org.json.JSONObject;
import org.json.JSONArray;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class ServerMessageActionsTest {
    private String address() {
        return InstrumentationRegistry.getArguments().getString("serverUrl", "http://127.0.0.1:3199");
    }
    private <T> T result(Consumer<ServerChatRepository.Result<T>> invoke) throws Exception {
        AtomicReference<T> value = new AtomicReference<>();
        AtomicReference<String> problem = new AtomicReference<>();
        CountDownLatch done = new CountDownLatch(1);
        invoke.accept((data, error) -> { value.set(data); problem.set(error); done.countDown(); });
        assertTrue("Timeout", done.await(20, TimeUnit.SECONDS));
        assertNull(problem.get(), problem.get()); return value.get();
    }
    @Test public void replyReactionPinsSearchAndForwardUseServerState() throws Exception {
        try (ServerChatRepository alice = new ServerChatRepository(address(), "alice");
             ServerChatRepository bob = new ServerChatRepository(address(), "bob")) {
            String text = "actions-" + UUID.randomUUID();
            ServerMessage parent = this.<ServerMessage>result(cb -> alice.send(text, UUID.randomUUID().toString(), cb));
            JSONObject reply = new JSONObject().put("type", "TEXT").put("text", "Trả lời")
                    .put("clientMessageId", UUID.randomUUID().toString()).put("replyToMessageId", parent.id);
            ServerMessage answer = this.<ServerMessage>result(cb -> bob.sendBody(reply, cb));
            assertEquals(parent.id, answer.replyId);
            assertEquals(text, answer.replyPreview);
            ServerMessage reacted = this.<ServerMessage>result(cb -> bob.action(parent.id, "reactions/heart", "PUT", cb));
            assertTrue(reacted.reactions.contains("heart 1 ✓"));
            ServerMessage aliceView = this.<ServerMessage>result(cb -> alice.get(parent.id, cb));
            assertFalse(aliceView.reactions.contains("✓"));
            this.<ServerMessage>result(cb -> alice.action(parent.id, "pins", "PUT", cb));
            ServerChatRepository.Page pins = this.<ServerChatRepository.Page>result(cb -> bob.browse("", true, null, cb));
            assertTrue(pins.items.stream().anyMatch(item -> item.id.equals(parent.id)));
            ServerChatRepository.Page search = this.<ServerChatRepository.Page>result(cb -> bob.browse(text, false, null, cb));
            assertEquals(parent.id, search.items.get(0).id);
            String key = UUID.randomUUID().toString();
            ServerMessage forwarded = this.<ServerMessage>result(cb -> bob.forward(parent.id, key, cb));
            ServerMessage retry = this.<ServerMessage>result(cb -> bob.forward(parent.id, key, cb));
            assertTrue(forwarded.forwarded); assertEquals(forwarded.id, retry.id);
            this.<ServerMessage>result(cb -> alice.recall(parent.id, cb));
            ServerMessage cleaned = this.<ServerMessage>result(cb -> bob.get(answer.id, cb));
            assertEquals("Tin nhắn đã thu hồi", cleaned.replyPreview);
            ServerMessage copy = this.<ServerMessage>result(cb -> bob.get(forwarded.id, cb));
            assertEquals(text, copy.text);
        }
    }
    @Test public void pendingRetryRestoresPerAccountAndDoesNotDuplicateSavedMessage() throws Exception {
        android.content.Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        android.content.SharedPreferences prefs = context.getSharedPreferences("pending-test", 0);
        String clientId = UUID.randomUUID().toString(), text = "restore-" + clientId;
        String key = "pending-" + address() + "-alice-" + ServerChatRepository.CONVERSATION;
        JSONObject body = new JSONObject().put("type", "TEXT").put("text", text).put("clientMessageId", clientId);
        try (ServerChatRepository alice = new ServerChatRepository(address(), "alice")) {
            ServerMessage sent = this.<ServerMessage>result(cb -> alice.sendBody(body, cb));
            prefs.edit().clear().putString(key, new JSONObject().put("id", clientId).put("text", text).put("body", body).toString()).commit();
            AtomicReference<com.example.androidmessageapp.demo.ServerChatViewModel> holder = new AtomicReference<>();
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> holder.set(new com.example.androidmessageapp.demo.ServerChatViewModel()));
            com.example.androidmessageapp.demo.ServerChatViewModel model = holder.get();
            androidx.lifecycle.ViewModelStore store = new androidx.lifecycle.ViewModelStore(); store.put("chat", model);
            CountDownLatch finished = new CountDownLatch(1);
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
                model.storage(prefs); model.connect(address(), "bob");
                assertNull(model.state().getValue().pending);
                model.connect(address(), "alice");
                assertEquals(text, model.state().getValue().pending);
                androidx.lifecycle.Observer<com.example.androidmessageapp.demo.ServerChatViewModel.State> observer =
                        new androidx.lifecycle.Observer<com.example.androidmessageapp.demo.ServerChatViewModel.State>() {
                    @Override public void onChanged(com.example.androidmessageapp.demo.ServerChatViewModel.State state) {
                        if (state.pending == null && state.items.stream().anyMatch(m -> m.id.equals(sent.id))) {
                            model.state().removeObserver(this); finished.countDown();
                        }
                    }
                };
                model.state().observeForever(observer); model.retry();
            });
            try {
                assertTrue(finished.await(15, TimeUnit.SECONDS)); assertFalse(prefs.contains(key));
                ServerChatRepository.Page history = this.<ServerChatRepository.Page>result(cb -> alice.history(null, cb));
                assertEquals(1, history.items.stream().filter(m -> m.clientId.equals(clientId)).count());
            } finally { InstrumentationRegistry.getInstrumentation().runOnMainSync(store::clear); prefs.edit().clear().commit(); }
        }
    }
    @Test public void fileRoundTripAndRevokedDownloadUseAndroidResolver() throws Exception {
        android.content.Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        java.io.File source = java.io.File.createTempFile("upload-", ".txt", context.getCacheDir());
        java.io.File destination = java.io.File.createTempFile("download-", ".txt", context.getCacheDir());
        byte[] content = "Tệp từ Android — nội dung kiểm tra".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        try (java.io.OutputStream out = new java.io.FileOutputStream(source)) { out.write(content); }
        try (ServerChatRepository alice = new ServerChatRepository(address(), "alice");
             ServerChatRepository bob = new ServerChatRepository(address(), "bob")) {
            ServerFileTransfer upload = alice.fileTransfer(context.getContentResolver());
            String id = this.<String>result(cb -> alice.task(() -> upload.upload(Uri.fromFile(source), n -> {}), cb));
            JSONObject body = new JSONObject().put("type", "FILE").put("clientMessageId", UUID.randomUUID().toString())
                    .put("attachmentIds", new JSONArray().put(id));
            ServerMessage sent = this.<ServerMessage>result(cb -> alice.sendBody(body, cb));
            ServerMessage received = this.<ServerMessage>result(cb -> bob.get(sent.id, cb));
            assertEquals(1, received.attachments.size());
            ServerFileTransfer download = bob.fileTransfer(context.getContentResolver());
            this.<Boolean>result(cb -> bob.task(() -> {
                download.download(received.attachments.get(0), Uri.fromFile(destination), n -> {}); return true;
            }, cb));
            assertArrayEquals(content, java.nio.file.Files.readAllBytes(destination.toPath()));
            this.<ServerMessage>result(cb -> alice.recall(sent.id, cb));
            CountDownLatch rejected = new CountDownLatch(1);
            AtomicReference<String> error = new AtomicReference<>();
            bob.task(() -> { download.download(received.attachments.get(0), Uri.fromFile(destination), n -> {}); return true; },
                    (data, problem) -> { error.set(problem); rejected.countDown(); });
            assertTrue(rejected.await(15, TimeUnit.SECONDS)); assertNotNull(error.get()); assertTrue(error.get().contains("403"));
        } finally { source.delete(); destination.delete(); }
    }
}