package com.example.androidmessageapp.feature.device;

import com.example.androidmessageapp.feature.device.data.NotificationPolicy;
import com.example.androidmessageapp.feature.device.data.PushRegistration;
import com.example.androidmessageapp.data.social.rules.EventDeduplicator;
import static org.junit.Assert.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import org.junit.Test;

public class DeliveryRaceTest {
    private static String id(int n) { return new UUID(0, n).toString(); }
    @Test public void reconnectAndPushHaveOneWinnerPerMessage() throws Exception {
        NotificationPolicy policy = new NotificationPolicy();
        EventDeduplicator events = new EventDeduplicator(32);
        ExecutorService workers = Executors.newFixedThreadPool(8);
        try {
            CyclicBarrier start = new CyclicBarrier(8);
            List<Future<Integer>> attempts = new ArrayList<>();
            for (int i = 0; i < 8; i++) attempts.add(workers.submit(() -> {
                start.await(10, TimeUnit.SECONDS);
                return (policy.claim(id(1)) ? 1 : 0) + (events.first(id(1)) ? 10 : 0);
            }));
            int wins = 0;
            for (Future<Integer> result : attempts) wins += result.get(15, TimeUnit.SECONDS);
            assertEquals(11, wins);
        } finally { workers.shutdownNow(); }
    }
    @Test public void restoreKeepsMostRecent512AndDoesNotShareMutableSets() {
        NotificationPolicy policy = new NotificationPolicy();
        Set<String> history = new LinkedHashSet<>();
        for (int i = 0; i < 600; i++) history.add(id(i));
        policy.restore(history);
        history.clear();
        Set<String> snapshot = policy.snapshot();
        assertEquals(512, snapshot.size());
        assertEquals(id(88), snapshot.iterator().next());
        snapshot.clear();
        assertFalse(policy.claim(id(88)));
        assertFalse(policy.claim(id(599)));
        assertTrue(policy.claim(id(87)));
        assertTrue(policy.claim(id(88)));
        policy.clear();
        assertTrue(policy.claim(id(599)));
    }
    @Test public void replayDoesNotExtendEventLifetimeOrCrossSessionBoundary() {
        EventDeduplicator events = new EventDeduplicator(2);
        assertTrue(events.first(id(1)));
        assertTrue(events.first(id(2)));
        assertFalse(events.first(id(1)));
        assertThrows(IllegalArgumentException.class, () -> events.first("bad"));
        assertTrue(events.first(id(3)));
        assertFalse(events.first(id(2)));
        assertTrue(events.first(id(1)));
        events.clear();
        assertTrue(events.first(id(1)));
    }
    @Test public void rapidRotationAcrossLogoutRegistersOnlyLatestTokenAfterLogin() {
        for (boolean success : new boolean[]{true, false}) {
            List<String> writes = new ArrayList<>();
            Queue<Consumer<Boolean>> callbacks = new ArrayDeque<>();
            PushRegistration push = new PushRegistration((token, done) -> {
                writes.add(token);
                callbacks.add(done);
            });
            push.session("A");
            push.token("first");
            push.session(null);
            for (int i = 0; i < 50; i++) push.token("next" + i);
            callbacks.remove().accept(success);
            assertEquals(List.of("first"), writes);
            push.session("B");
            push.token(" ");
            push.retry();
            callbacks.remove().accept(true);
            push.token("next49");
            assertEquals(List.of("first", "next49"), writes);
            assertTrue(callbacks.isEmpty());
        }
    }
    @Test public void failedLatestWriteWaitsForRetryEvenAfterStaleSuccess() {
        Queue<Consumer<Boolean>> callbacks = new ArrayDeque<>();
        List<String> writes = new ArrayList<>();
        PushRegistration push = new PushRegistration((token, done) -> {
            writes.add(token);
            callbacks.add(done);
        });
        push.token("old");
        push.session("A");
        String latest = "x".repeat(4096);
        push.token(latest);
        push.token(latest + "x");
        callbacks.remove().accept(true);
        callbacks.remove().accept(false);
        assertTrue(callbacks.isEmpty());
        push.retry();
        callbacks.remove().accept(true);
        assertEquals(List.of("old", latest, latest), writes);
    }
}
