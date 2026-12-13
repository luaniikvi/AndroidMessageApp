package com.example.androidmessageapp.feature.device;

import com.example.androidmessageapp.feature.device.data.PushRegistration;
import org.junit.Test;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import static org.junit.Assert.*;

public class PushRegistrationTest {
    private final List<String> writes = new ArrayList<>();
    private final List<Consumer<Boolean>> callbacks = new ArrayList<>();
    private final PushRegistration registration = new PushRegistration((token, done) -> {
        writes.add(token); callbacks.add(done);
    });
    @Test public void waitsForLoginAndCoalescesRotation() {
        registration.token("first"); assertTrue(writes.isEmpty());
        registration.session("a"); registration.token("second"); registration.token("third");
        assertEquals(List.of("first"), writes);
        callbacks.get(0).accept(true);
        assertEquals(List.of("first", "third"), writes);
        callbacks.get(1).accept(true); registration.token("third");
        assertEquals(2, writes.size());
    }
    @Test public void staleCallbacksCannotRegisterLoggedOutAccount() {
        registration.session("a"); registration.token("token");
        registration.session(null); callbacks.get(0).accept(true);
        assertEquals(1, writes.size());
        registration.session("b"); assertEquals(2, writes.size());
        callbacks.get(1).accept(true); registration.session("b");
        assertEquals(2, writes.size());
    }
    @Test public void accountSwitchDuringWriteSerializesNewRegistration() {
        registration.session("a"); registration.token("token"); registration.session("b");
        assertEquals(1, writes.size()); callbacks.get(0).accept(false);
        assertEquals(2, writes.size()); callbacks.get(1).accept(true);
    }
    @Test public void failureWaitsForExplicitRetryAndRejectsInvalidTokens() {
        registration.session("a"); registration.token(""); registration.token(null);
        registration.token(" "); registration.token("x".repeat(4097)); assertTrue(writes.isEmpty());
        registration.token("valid"); callbacks.get(0).accept(false);
        assertEquals(1, writes.size()); registration.retry(); assertEquals(2, writes.size());
    }
}
