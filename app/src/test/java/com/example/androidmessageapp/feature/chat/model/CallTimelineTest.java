package com.example.androidmessageapp.feature.chat.model;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.Test;
import static org.junit.Assert.*;

public class CallTimelineTest {
    private static String id() { return UUID.randomUUID().toString(); }

    private static MessageRow call(int time) {
        return MessageRow.call(id(), new MessageRow.CallEntry(Instant.ofEpochSecond(time),
                "Call", "", false, false, false));
    }

    @Test public void callsSortBeforeTiesAndLocalSendsStayLast() {
        MessageRow sent = MessageRow.sent(new ChatMessage(id(), id(), id(), id(), 1,
                ChatMessage.Type.TEXT, "Hi", List.of(), null, null, false, false, List.of(),
                false, new ChatMessage.ReceiptCounts(1,0,0), Instant.ofEpochSecond(2), 1));
        MessageRow pending = MessageRow.outgoing(id(), new SendTextRequest(id(), "Hi", null), null);
        MessageRow before = call(1), tie = call(2), after = call(3);
        List<MessageRow> messages = List.of(sent, pending);
        assertEquals(List.of(before,tie,sent,after,pending),
                MessageRow.interleave(messages, List.of(before,tie,after)));
        assertSame(messages, MessageRow.interleave(messages, List.of()));
    }

    @Test public void callsVisibleWithoutMessages() {
        List<MessageRow> calls = List.of(call(1), call(2));
        assertEquals(calls, MessageRow.interleave(List.of(), calls));
    }
}
