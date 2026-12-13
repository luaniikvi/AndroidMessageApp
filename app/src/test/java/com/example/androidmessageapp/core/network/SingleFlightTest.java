package com.example.androidmessageapp.core.network;
import org.junit.Test;
import static org.junit.Assert.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
public class SingleFlightTest {
 @Test public void overlappingRequestsShareOneOperation() throws Exception {
  SingleFlight<String> flight = new SingleFlight<>();
  java.util.List<Runnable> queue = new java.util.ArrayList<>();
  AtomicInteger calls = new AtomicInteger();
  CompletableFuture<String> first = flight.run(queue::add, () -> { calls.incrementAndGet(); return "token"; });
  assertSame(first, flight.run(queue::add, () -> "wrong"));
  queue.remove(0).run(); assertEquals("token", first.get()); assertEquals(1,calls.get());
  assertNotSame(first,flight.run(Runnable::run, () -> "new"));
 }
 @Test public void rejectedExecutorDoesNotPermanentlyBlockRefresh() throws Exception {
  SingleFlight<String> flight = new SingleFlight<>();
  assertTrue(flight.run(task -> { throw new RejectedExecutionException(); }, () -> "x").isCompletedExceptionally());
  assertEquals("ok",flight.run(Runnable::run, () -> "ok").get());
 }
 @Test public void failedRefreshCanBeRetriedExplicitly() throws Exception {
  SingleFlight<String> flight = new SingleFlight<>();
  assertTrue(flight.run(Runnable::run, () -> { throw new Exception(); }).isCompletedExceptionally());
  assertEquals("ok",flight.run(Runnable::run, () -> "ok").get());
 }
}