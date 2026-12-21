package com.example.androidmessageapp.social;

import com.example.androidmessageapp.data.social.model.Conversation;
import static org.junit.Assert.*;
import static com.example.androidmessageapp.data.social.Json.object;
import java.util.*;
import java.time.Instant;
import org.json.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;

@RunWith(Parameterized.class)
public class ConversationBoundaryTest {
    private static final String CHAT = new UUID(0, 10).toString();
    private static final String PHOTO = new UUID(0, 20).toString();
    @Parameterized.Parameters(name="{0}: pinned={1}, hidden={2}, muted={3}")
    public static List<Object[]> cases() {
        List<Object[]> cases = new ArrayList<>();
        for (String kind : new String[]{"friend", "private", "blocked", "group", "legacy"})
            for (int bits = 0; bits < 8; bits++)
                cases.add(new Object[]{kind, (bits & 1) != 0, (bits & 2) != 0, (bits & 4) != 0});
        return cases;
    }
    @Parameterized.Parameter(0) public String kind;
    @Parameterized.Parameter(1) public boolean pinned;
    @Parameterized.Parameter(2) public boolean hidden;
    @Parameterized.Parameter(3) public boolean muted;
    @Test public void preferencesNeverOverrideProfileAccess() throws Exception {
        boolean group = kind.equals("group"), restricted = kind.equals("private") || kind.equals("blocked");
        JSONObject peer = object("id", new UUID(0, 30).toString(), "displayName", "Hà", "bio", "bio",
                "blocked", kind.equals("blocked"), "profileVisible", !kind.equals("private"), "avatarAttachmentId", PHOTO);
        JSONObject wire = object("type", group ? "GROUP" : "DIRECT", "id", CHAT, "title", "Title",
                "myRole", group ? "MEMBER" : null, "peer", group ? null : peer, "avatarAttachmentId", PHOTO,
                "preferences", object("pinned", pinned, "hidden", hidden, "muted", muted),
                "createdAt", Instant.EPOCH.toString(), "summary", object("conversationId", CHAT,
                "lastMessageId", null, "lastMessagePreview", null, "lastMessageAt", null, "lastSeq", 0, "unreadCount", 0));
        if (!kind.equals("legacy")) wire.put("stranger", restricted);
        Conversation result = new Conversation(wire);
        assertEquals(pinned, result.preferences.pinned);
        assertEquals(hidden, result.preferences.hidden);
        assertEquals(muted, result.preferences.muted);
        assertEquals(!kind.equals("legacy"), result.hasStrangerStatus);
        assertEquals(restricted, result.stranger);
        assertEquals(restricted ? null : PHOTO, result.avatarAttachmentId);
        if (group) assertNull(result.peer);
        else assertEquals(result.avatarAttachmentId, result.peer.avatarAttachmentId);
    }
}
