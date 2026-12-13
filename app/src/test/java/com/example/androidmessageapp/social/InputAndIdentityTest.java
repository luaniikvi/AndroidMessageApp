package com.example.androidmessageapp.social;

import org.junit.Test;
import static org.junit.Assert.*;
import com.example.androidmessageapp.feature.social.core.*;
import com.example.androidmessageapp.foundation.contracts.Route;
import java.util.*;

public class InputAndIdentityTest {
    @Test public void unicodeLimitsCountCodePoints() { InputRules.poll("😀".repeat(200), Arrays.asList("Một", "Hai")); assertThrows(IllegalArgumentException.class, () -> InputRules.poll("😀".repeat(201), Arrays.asList("A", "B"))); }
    @Test public void whitespaceAndNonBreakingSpaceAreRejected() { for (String value : Arrays.asList("", "  ", "\t\n", "\u00a0\u2003")) assertThrows(IllegalArgumentException.class, () -> InputRules.text(value, 200, "question")); }
    @Test public void optionCountAndLengthAreValidated() { assertThrows(IllegalArgumentException.class, () -> InputRules.poll("Câu hỏi", Collections.singletonList("A"))); assertThrows(IllegalArgumentException.class, () -> InputRules.poll("Câu hỏi", Collections.nCopies(11, "A"))); assertThrows(IllegalArgumentException.class, () -> InputRules.poll("Câu hỏi", Arrays.asList("A".repeat(101), "B"))); }
    @Test public void groupIncludesCreatorInLimitAndRejectsDuplicates() {
        List<String> members = new ArrayList<>(); for (int i = 2; i <= 100; i++) members.add(Fixtures.id(i)); InputRules.group("Nhóm học", members, Fixtures.id(1));
        members.add(Fixtures.id(101)); assertThrows(IllegalArgumentException.class, () -> InputRules.group("Nhóm học", members, Fixtures.id(1)));
        assertThrows(IllegalArgumentException.class, () -> InputRules.group("Nhóm", Arrays.asList(Fixtures.id(2), Fixtures.id(2)), Fixtures.id(1)));
        assertThrows(IllegalArgumentException.class, () -> InputRules.group("Nhóm", Collections.singletonList(Fixtures.id(1)), Fixtures.id(1)));
    }
    @Test public void timeoutKeepsKeyAndOriginalPayload() {
        IdempotentOperation op = new IdempotentOperation(); String key = op.begin("payload-1"); assertEquals(key, op.begin("payload-1"));
        assertThrows(IllegalStateException.class, () -> op.begin("payload-2"));
        IdempotentOperation restored = new IdempotentOperation(); restored.restore(op.key(), op.payload()); assertEquals(key, restored.begin("payload-1"));
        op.completed(); assertNotEquals(key, op.begin("payload-2"));
    }
    @Test public void eventDedupIsBoundedAndThreadSafe() throws Exception {
        EventDeduplicator dedup = new EventDeduplicator(2); java.util.concurrent.atomic.AtomicInteger accepted = new java.util.concurrent.atomic.AtomicInteger();
        List<Thread> threads = new ArrayList<>(); for (int i = 0; i < 20; i++) { Thread t = new Thread(() -> { if (dedup.first(Fixtures.id(1))) accepted.incrementAndGet(); }); threads.add(t); t.start(); } for (Thread t : threads) t.join();
        assertEquals(1, accepted.get()); assertTrue(dedup.first(Fixtures.id(2))); assertTrue(dedup.first(Fixtures.id(3))); assertTrue(dedup.first(Fixtures.id(1)));
    }
    @Test public void navigationValidatesModeAndEntityId() { assertNull(Route.of(Route.Name.CallHistory, null).id); assertThrows(IllegalArgumentException.class, () -> new Route(Route.Name.StartCall, Fixtures.id(101), "GROUP")); assertThrows(RuntimeException.class, () -> Route.of(Route.Name.Chat, null)); assertThrows(IllegalArgumentException.class, () -> Route.of(Route.Name.Chat, "1-1-1-1-1")); assertThrows(IllegalArgumentException.class, () -> InputRules.id("1-1-1-1-1")); }
}
