package com.example.androidmessageapp.feature.device;

import com.example.androidmessageapp.feature.device.platform.DeviceChatVisibility;
import org.junit.Test;
import java.util.*;
import static org.junit.Assert.*;

public final class DeviceChatVisibilityTest {
    @Test public void tracksDistinctSurfacesAndOnlyRemovesTheirConversation() {
        Set<String> notificationsSuppressedFor = new HashSet<>();
        DeviceChatVisibility visibility = new DeviceChatVisibility(snapshot -> {
            notificationsSuppressedFor.clear(); notificationsSuppressedFor.addAll(snapshot);
        });
        String main = UUID.randomUUID().toString(), bubble = UUID.randomUUID().toString();
        String first = UUID.randomUUID().toString(), second = UUID.randomUUID().toString();
        visibility.setVisible(main, first);
        visibility.setVisible(bubble, second);
        assertEquals(new HashSet<>(Arrays.asList(first, second)), notificationsSuppressedFor);
        visibility.remove(main);
        assertEquals(Collections.singleton(second), notificationsSuppressedFor);
        visibility.setVisible(main, second);
        visibility.remove(bubble);
        assertEquals(Collections.singleton(second), notificationsSuppressedFor);
        visibility.remove(main);
        assertTrue(notificationsSuppressedFor.isEmpty());
    }

    @Test public void clearAndCloseDropAllVisibilityAndRejectInvalidIds() {
        Set<String> current = new HashSet<>();
        DeviceChatVisibility visibility = new DeviceChatVisibility(snapshot -> {
            current.clear(); current.addAll(snapshot);
        });
        String id = UUID.randomUUID().toString();
        visibility.setVisible(UUID.randomUUID().toString(), id);
        visibility.clear();
        assertTrue(current.isEmpty());
        try { visibility.setVisible("not-an-id", id); fail("invalid surface ids must be rejected"); }
        catch (IllegalArgumentException expected) { }
        visibility.close();
        visibility.setVisible(UUID.randomUUID().toString(), id);
        assertTrue(current.isEmpty());
    }
}
