package com.example.androidmessageapp.feature.chat;

import com.example.androidmessageapp.feature.chat.demo.ChatDemo;
import com.example.androidmessageapp.feature.chat.model.MessageRow;
import org.junit.Test;
import java.util.UUID;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/** Demo wiring stays behind the typed fake ports and exercises the same repository surface. */
public class ChatDemoTest {
    @Test public void fakeDemoSendsThroughRepositoryAndKeepsStableSession() {
        ChatDemo.Harness demo = ChatDemo.create(UUID.randomUUID().toString(), UUID.randomUUID().toString());
        try {
            String key = demo.conversation.sendText("demo message", null);
            assertEquals(1, demo.httpApi.messages().size());
            assertEquals(key, demo.httpApi.messages().get(0).clientMessageId);
            assertEquals(1, demo.conversation.snapshot().messages.size());
            assertEquals(MessageRow.SendState.SENT,
                    demo.conversation.snapshot().messages.get(0).sendState);
        } finally {
            demo.close();
        }
    }

    @Test public void fakeSocketUsesRealtimeCommandsWithoutCredentials() {
        ChatDemo.Harness demo = ChatDemo.create(UUID.randomUUID().toString(), UUID.randomUUID().toString());
        try {
            demo.startRealtime();
            assertTrue(demo.socket.connected());
            demo.realtime.open(demo.conversation.id);
            assertTrue(demo.socket.commands.contains("conversation.subscribe"));
            demo.realtime.close();
            assertTrue(!demo.socket.connected());
        } finally {
            demo.repository.close();
        }
    }
}
