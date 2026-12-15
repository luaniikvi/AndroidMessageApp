package com.example.androidmessageapp.feature.chat.ui;

import com.example.androidmessageapp.feature.chat.model.ChatMessage;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

/** CHAT-14/UI-01: sender, time, preview and reaction formatting stay deterministic. */
public class ChatMessageFormatTest {
    @Test public void sendRequiresContentBeyondUnicodeWhitespace() {
        assertFalse(ChatMessageFormat.hasContent(null));
        assertFalse(ChatMessageFormat.hasContent(""));
        assertFalse(ChatMessageFormat.hasContent(" \t\r\n\u00a0\u2007\u3000"));
        assertTrue(ChatMessageFormat.hasContent("   Đến rồi!\n"));
        assertTrue(ChatMessageFormat.hasContent("😀"));
    }

    @Test public void mineAndSenderTagReflectActor() {
        assertTrue(ChatMessageFormat.isMine("self-id", "self-id"));
        assertFalse(ChatMessageFormat.isMine("other-id", "self-id"));
        assertFalse(ChatMessageFormat.isMine(null, "self-id"));
        assertEquals("Bạn", ChatMessageFormat.senderTag("self-id", "self-id", "Bạn"));
        assertEquals("12345678", ChatMessageFormat.senderTag("1234567890", "self-id", "Bạn"));
        assertEquals("short", ChatMessageFormat.senderTag("short", "self-id", "Bạn"));
    }

    @Test public void timeUsesGivenZone() {
        Instant instant = Instant.parse("2026-12-12T12:34:56Z");
        assertEquals("12:34", ChatMessageFormat.time(instant, ZoneId.of("UTC")));
        assertEquals("19:34", ChatMessageFormat.time(instant, ZoneId.of("Asia/Bangkok")));
    }

    @Test public void previewFlattensAndTruncatesByCodepoint() {
        assertEquals("", ChatMessageFormat.preview(null));
        assertEquals("a b", ChatMessageFormat.preview("  a\n\tb  "));
        String longText = "a".repeat(61);
        String preview = ChatMessageFormat.preview(longText);
        assertEquals(60, preview.codePointCount(0, preview.length()) - 1);
        assertTrue(preview.endsWith("\u2026"));
        assertEquals("😀😀", ChatMessageFormat.preview("😀😀"));
    }

    @Test public void reactionPartsCarryEmojiCountAndMine() {
        List<ChatMessageFormat.ReactionPart> parts = ChatMessageFormat.reactionParts(Arrays.asList(
                new ChatMessage.ReactionCount("like", 3, true),
                new ChatMessage.ReactionCount("heart", 1, false)));
        assertEquals(2, parts.size());
        assertEquals("👍", parts.get(0).emoji);
        assertEquals(3, parts.get(0).count);
        assertTrue(parts.get(0).mine);
        assertEquals("❤️", parts.get(1).emoji);
        assertFalse(parts.get(1).mine);
        assertTrue(ChatMessageFormat.reactionParts(Collections.emptyList()).isEmpty());
    }
}
