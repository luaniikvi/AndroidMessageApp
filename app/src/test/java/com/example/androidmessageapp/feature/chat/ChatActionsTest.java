package com.example.androidmessageapp.feature.chat;

import com.example.androidmessageapp.feature.chat.data.ChatActions;
import com.example.androidmessageapp.feature.chat.model.ChatMessage;
import java.time.Instant;
import java.util.Collections;
import java.util.UUID;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

public class ChatActionsTest {
    private static final String MESSAGE = "00000000-0000-0000-0000-000000000001";
    private static final String CONVERSATION = "00000000-0000-0000-0000-000000000002";
    private static final String TARGET = "00000000-0000-0000-0000-000000000003";

    private static ChatMessage text(boolean recalled) {
        return new ChatMessage(MESSAGE, UUID.randomUUID().toString(), CONVERSATION,
                "00000000-0000-0000-0000-000000000004", 1, ChatMessage.Type.TEXT,
                recalled ? null : "hello", Collections.emptyList(), null, null, false, recalled,
                Collections.emptyList(), false, new ChatMessage.ReceiptCounts(1, 0, 0),
                Instant.parse("2026-12-10T00:00:00Z"), 1);
    }

    @Test public void forwardHasStableDestinationAndFreshId() {
        ChatActions.Command first = ChatActions.command(ChatActions.Kind.FORWARD, text(false), TARGET, null);
        ChatActions.Command second = ChatActions.command(ChatActions.Kind.FORWARD, text(false), TARGET, null);
        assertEquals(TARGET, first.targetConversationId);
        assertNotEquals(first.clientMessageId, second.clientMessageId);
        assertEquals("hello", ChatActions.copy(text(false)));
    }

    @Test(expected = IllegalArgumentException.class)
    public void recalledMessageCannotBeCopied() {
        ChatActions.copy(text(true));
    }

    @Test(expected = IllegalArgumentException.class)
    public void recalledMessageCannotBeReactedTo() {
        ChatActions.command(ChatActions.Kind.REACT, text(true), null, "heart");
    }

    @Test(expected = IllegalArgumentException.class)
    public void forwardRejectsPoll() {
        ChatMessage poll = new ChatMessage(MESSAGE, UUID.randomUUID().toString(), CONVERSATION,
                "00000000-0000-0000-0000-000000000004", 1, ChatMessage.Type.POLL, null,
                Collections.emptyList(), TARGET, null, false, false, Collections.emptyList(), false,
                new ChatMessage.ReceiptCounts(1, 0, 0), Instant.parse("2026-12-10T00:00:00Z"), 1);
        ChatActions.command(ChatActions.Kind.FORWARD, poll, TARGET, null);
    }
}
