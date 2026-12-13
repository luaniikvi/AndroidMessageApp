package com.example.androidmessageapp.core.network;

import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

public final class SingleFlight<T> {
 private CompletableFuture<T> running;
 public synchronized CompletableFuture<T> run(Executor executor, Callable<T> operation) {
  if (running != null) return running;
  CompletableFuture<T> result = new CompletableFuture<>();
  running = result;
  try {
   executor.execute(() -> {
    try { result.complete(operation.call()); }
    catch (Exception error) { result.completeExceptionally(error); }
    finally { synchronized (this) { if (running == result) running = null; } }
   });
  } catch (RuntimeException rejected) { running = null; result.completeExceptionally(rejected); }
  return result;
 }
}
