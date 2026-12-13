package com.example.androidmessageapp.core.network;

import org.json.JSONObject;
import org.junit.*;
import static org.junit.Assert.*;

/**
 * A failed request must reach the caller with the server's own code and message.
 * Regression: an interrupted identity epoch used to rewrite every failure to
 * SESSION_REVOKED, which is what showed "Phiên không còn hợp lệ" on a wrong
 * password, and the envelope's message was dropped entirely so the UI could only
 * guess from the status code.
 */
public class ApiFailureMessageTest {
    @Test public void keepsServerCodeAndMessageForARejectedLogin() {
        ApiFailure failure = new ApiFailure("AUTH_REQUIRED", 401, null, null, "Thông tin đăng nhập không đúng");
        assertEquals("AUTH_REQUIRED", failure.code);
        assertEquals(401, failure.status);
        assertEquals("Thông tin đăng nhập không đúng", failure.message);
        assertEquals("Thông tin đăng nhập không đúng", failure.getMessage());
    }

    @Test public void keepsServerMessageForADuplicateEmail() {
        ApiFailure failure = new ApiFailure("ALREADY_EXISTS", 409, null, null, "Email đã được sử dụng");
        assertEquals("ALREADY_EXISTS", failure.code);
        assertEquals(409, failure.status);
        assertEquals("Email đã được sử dụng", failure.message);
    }

    @Test public void fallsBackToCodeWhenTheServerSendsNoMessage() {
        ApiFailure failure = new ApiFailure("SESSION_REVOKED", 401, null, null, null);
        assertNull(failure.message);
        assertEquals("SESSION_REVOKED", failure.getMessage());
    }

    @Test public void preservesTheExistingFourArgumentContract() {
        ApiFailure failure = new ApiFailure("RATE_LIMITED", 429, null, "30");
        assertEquals("RATE_LIMITED", failure.getMessage());
        assertEquals("30", failure.retryAfter);
        assertNull(failure.message);
    }
}
