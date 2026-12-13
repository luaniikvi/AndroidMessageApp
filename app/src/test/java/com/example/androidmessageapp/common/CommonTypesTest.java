package com.example.androidmessageapp.common;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import com.example.androidmessageapp.domain.ErrorCode;

import org.junit.Test;

/** Contract of the small value types every layer shares. */
public final class CommonTypesTest {

    @Test
    public void resultCarriesExactlyOneOutcome() {
        Result<String> success = Result.success("value");
        assertTrue(success.isSuccess());
        assertEquals("value", success.value());
        assertEquals("value", success.valueOr("fallback"));

        Result<String> failure = Result.failure(ErrorCode.STORAGE);
        assertFalse(failure.isSuccess());
        assertEquals(ErrorCode.STORAGE, failure.error());
        assertNull(failure.value());
        assertEquals("fallback", failure.valueOr("fallback"));
    }

    @Test
    public void successWithoutValueIsNotNullButEmpty() {
        Result<String> success = Result.success(null);
        assertTrue(success.isSuccess());
        assertNull(success.value());
        assertEquals("fallback", success.valueOr("fallback"));
    }

    @Test(expected = IllegalStateException.class)
    public void readingErrorOfSuccessThrows() {
        Result.success("value").error();
    }

    @Test
    public void eventIsDeliveredExactlyOnce() {
        Event<String> event = new Event<>("payload");
        assertEquals("payload", event.contentIfNotHandled());
        assertNull(event.contentIfNotHandled());
        assertEquals("payload", event.peek());
    }

    @Test
    public void uiStateMapsStatusToData() {
        UiState<String> loading = UiState.loading("kept");
        assertTrue(loading.isLoading());
        assertFalse(loading.isSuccess());
        assertEquals("kept", loading.data());
        assertNull(loading.errorOrNull());

        UiState<String> success = UiState.success("row");
        assertTrue(success.isSuccess());
        assertEquals("row", success.data());

        UiState<String> error = UiState.error("kept", ErrorCode.NOT_FOUND);
        assertTrue(error.isError());
        assertEquals(ErrorCode.NOT_FOUND, error.error());
        assertEquals("kept", error.data());
    }

    @Test
    public void uiStateErrorAccessorIsGuarded() {
        UiState<String> success = UiState.success("row");
        try {
            success.error();
            fail("Expected IllegalStateException");
        } catch (IllegalStateException expected) {
            assertNull(success.errorOrNull());
        }
    }
}
