package com.example.androidmessageapp.feature.chat;

import com.example.androidmessageapp.feature.chat.ui.ChatSurfaceSession;
import org.junit.Test;
import java.util.*;
import static org.junit.Assert.*;

public class ChatSurfaceSessionTest {
    private final String room = UUID.randomUUID().toString();
    private final Map<String, String> visible = new HashMap<>();
    private final List<Lease> opened = new ArrayList<>();
    private boolean active = true;
    private final ChatSurfaceSession.Visibility tracker = new ChatSurfaceSession.Visibility() {
        public void setVisible(String id, String conversation) { visible.put(id, conversation); }
        public void remove(String id) { visible.remove(id); }
    };
    private ChatSurfaceSession surface(ChatSurfaceSession.Host host) {
        return new ChatSurfaceSession(room, host, tracker, ignored -> {
            Lease lease = new Lease(); opened.add(lease); return lease;
        }, () -> active);
    }
    @Test public void bubbleStopPreservesMainVisibilityAndLease() {
        ChatSurfaceSession main = surface(ChatSurfaceSession.Host.MAIN);
        ChatSurfaceSession bubble = surface(ChatSurfaceSession.Host.BUBBLE);
        main.start(); bubble.start(); bubble.close();
        assertEquals(Collections.singletonMap(main.surfaceId, room), visible);
        assertFalse(opened.get(0).closed); assertTrue(opened.get(1).closed);
        main.close(); assertTrue(visible.isEmpty());
    }
    @Test public void hiddenSurfaceCannotSendReadOrTypingAndRestartGetsFreshLease() {
        ChatSurfaceSession main = surface(ChatSurfaceSession.Host.MAIN);
        main.visibleMessages(Collections.singleton("hidden")); assertTrue(opened.isEmpty());
        main.start(); main.start(); assertEquals(1, opened.size());
        main.visibleMessages(Collections.singleton("visible"));
        assertEquals(Collections.singletonList("visible"), opened.get(0).ids);
        main.stop(); main.typing(true); main.visibleMessages(Collections.singleton("hidden"));
        assertTrue(opened.get(0).ids.isEmpty()); assertFalse(opened.get(0).typing);
        main.start(); assertEquals(2, opened.size());
        main.close(); main.start(); assertEquals(2, opened.size());
    }
    @Test public void revokedSessionDropsVisibilityAndCannotReopen() {
        ChatSurfaceSession bubble = surface(ChatSurfaceSession.Host.BUBBLE);
        bubble.start(); active = false;
        bubble.visibleMessages(Collections.singleton("private"));
        assertTrue(visible.isEmpty()); assertTrue(opened.get(0).closed);
        bubble.start(); assertEquals(1, opened.size());
    }
    private static final class Lease implements ChatSurfaceSession.Lease {
        List<String> ids = Collections.emptyList(); boolean typing, closed;
        public void visibleMessages(Collection<String> ids) { this.ids = new ArrayList<>(ids); }
        public void typing(boolean value) { typing = value; }
        public void close() { closed = true; }
    }
}
