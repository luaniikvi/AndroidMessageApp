package com.example.member3.demo.identity;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.member3.identity.IdentityRepository;
import com.example.member3.network.Api;
import com.example.member3.network.ApiFailure;
import com.example.member3.network.SessionStore;
import java.util.concurrent.atomic.AtomicReference;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class IdentityContractTest {
    @Test public void malformedProfileIsNotReportedAsSuccess() throws Exception {
        JSONObject invalid = new JSONObject().put("displayName", "Student");
        AtomicReference<ApiFailure> failure = new AtomicReference<>();
        IdentityRepository repository = repository((method, path, body, authenticated, callback) -> {
            callback.complete(invalid, null);
            return () -> { };
        });
        try {
            repository.call("GET", "me", null, true, (data, error) -> {
                assertNull(data);
                failure.set(error);
            });
            assertEquals("INVALID_RESPONSE", failure.get().code);
        } finally { repository.close(); }
    }

    @Test public void validationErrorRetainsServerFieldDetails() {
        ApiFailure expected = new ApiFailure("VALIDATION_ERROR", 422,
                "{\"displayName\":[\"Required\"]}", null);
        AtomicReference<ApiFailure> received = new AtomicReference<>();
        IdentityRepository repository = repository((method, path, body, authenticated, callback) -> {
            callback.complete(null, expected);
            return () -> { };
        });
        try {
            repository.call("PATCH", "me", new JSONObject(), true,
                    (data, error) -> received.set(error));
            assertSame(expected, received.get());
        } finally { repository.close(); }
    }

    @Test public void passwordChangeRequiresNullEnvelopeData() {
        AtomicReference<ApiFailure> failure = new AtomicReference<>();
        IdentityRepository repository = repository((method, path, body, authenticated, callback) -> {
            callback.complete(new JSONObject(), null);
            return () -> { };
        });
        try {
            repository.call("PUT", "me/password", new JSONObject(), true,
                    (data, error) -> failure.set(error));
            assertEquals("INVALID_RESPONSE", failure.get().code);
        } finally { repository.close(); }
    }

    private IdentityRepository repository(Api api) {
        return new IdentityRepository(api, new SessionStore(
                InstrumentationRegistry.getInstrumentation().getTargetContext()));
    }
}
