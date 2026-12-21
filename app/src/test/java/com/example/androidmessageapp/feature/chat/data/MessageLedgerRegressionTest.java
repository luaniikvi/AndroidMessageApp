package com.example.androidmessageapp.feature.chat.data;

import com.example.androidmessageapp.feature.chat.model.ChatMessage;
import com.example.androidmessageapp.feature.chat.model.ChatMessage.ReceiptCounts;
import static org.junit.Assert.*;
import java.util.*;
import java.time.Instant;
import org.junit.Test;

public class MessageLedgerRegressionTest {
    private static String id(long n) { return new UUID(0, n).toString(); }
    private final MessageLedger ledger = new MessageLedger(id(1));
    private static ChatMessage row(long seq, long revision, boolean recalled, int delivered, int read) {
        return new ChatMessage(id(seq), id(seq + 1), id(1), id(2), seq, ChatMessage.Type.TEXT,
                recalled ? null : "edit " + revision, List.of(), null, null, false, recalled, List.of(),
                false, new ReceiptCounts(3, delivered, read), Instant.EPOCH, revision);
    }
    private static ChatMessage row(long seq) { return row(seq, 1, false, 0, 0); }
    @Test public void emptyAndSparseHistoryTracksOldest() {
        assertEquals(0, ledger.oldestSequence());
        ledger.merge(List.of(row(ChatMessage.MAX_SEQ), row(77), row(105)));
        assertEquals(77, ledger.oldestSequence());
        ledger.merge(List.of(row(1)));
        assertEquals(1, ledger.oldestSequence());
        assertEquals(ChatMessage.MAX_SEQ, ledger.ordered().get(3).seq);
    }
    @Test public void overlappingHistoryAndSocketEventsConvergeInAnyOrder() {
        for (int seed = 0; seed < 25; seed++) {
            MessageLedger replica = new MessageLedger(id(1));
            List<ChatMessage> traffic = new ArrayList<>();
            for (int seq = 1; seq <= 95; seq++) {
                traffic.add(row(seq));
                traffic.add(row(seq, 2, false, 3, 0));
                traffic.add(row(seq, 1, false, 2, 2));
                if (seq % 3 == 0) traffic.add(row(seq, 3, true, 0, 0));
            }
            Collections.shuffle(traffic, new Random(seed));
            for (int i = 0; i < traffic.size(); i += 23)
                replica.merge(traffic.subList(i, Math.min(i + 30, traffic.size())));
            List<ChatMessage> sorted = replica.ordered();
            assertEquals(95, sorted.size());
            for (int seq = 1; seq <= 95; seq++) {
                ChatMessage m = sorted.get(seq - 1);
                assertEquals("seed=" + seed, seq, m.seq);
                assertSame(m, replica.byId(id(seq)));
                assertEquals(seq % 3 == 0 ? null : "edit 2", m.text);
                assertEquals(3, m.receiptCounts.deliveredCount);
                assertEquals(2, m.receiptCounts.readCount);
            }
        }
    }
    @Test public void laterEditCannotRestoreRecalledContentButCanAdvanceReceipts() {
        ledger.merge(List.of(row(3, 2, true, 0, 0), row(3, 5, false, 3, 1)));
        assertNull(ledger.byId(id(3)).text);
        assertTrue(ledger.byId(id(3)).recalled);
        assertEquals(1, ledger.byId(id(3)).receiptCounts.readCount);
    }
    @Test public void snapshotsRemainDetachedAcrossPageAndCallerMutations() {
        ledger.merge(List.of(row(5)));
        List<ChatMessage> before = ledger.ordered();
        ledger.merge(List.of(row(5, 2, true, 0, 0), row(4)));
        assertEquals("edit 1", before.get(0).text);
        before.clear();
        assertEquals(2, ledger.ordered().size());
    }
    @Test public void identityConflictsRollBackEntirePageAndAllIndexes() {
        String[] conflicts = {"sequence", "client", "room", "author", "created", "forward", "cohort", "type"};
        for (String conflict : conflicts) {
            MessageLedger replica = new MessageLedger(id(1));
            replica.merge(List.of(row(3)));
            boolean poll = conflict.equals("type");
            ChatMessage bad = new ChatMessage(id(3), id(conflict.equals("client") ? 666 : 4),
                    id(conflict.equals("room") ? 9 : 1), id(conflict.equals("author") ? 4 : 2),
                    conflict.equals("sequence") ? 9 : 3, poll ? ChatMessage.Type.POLL : ChatMessage.Type.TEXT,
                    poll ? null : "mutated", List.of(), poll ? id(123) : null, null, conflict.equals("forward"),
                    false, List.of(), false, new ReceiptCounts(conflict.equals("cohort") ? 4 : 3, 0, 0),
                    conflict.equals("created") ? Instant.MAX : Instant.EPOCH, 3);
            assertThrows(conflict, IllegalArgumentException.class,
                    () -> replica.merge(List.of(row(1), row(3, 2, false, 2, 1), bad)));
            assertEquals(3, replica.oldestSequence());
            assertEquals(1, replica.byId(id(3)).revision);
            assertEquals(0, replica.byId(id(3)).receiptCounts.readCount);
            assertNull(replica.byId(id(1)));
            replica.merge(List.of(row(1), row(2)));
            assertEquals(3, replica.ordered().size());
        }
    }
}
