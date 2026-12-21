package com.example.androidmessageapp.feature.chat.model;

import static org.junit.Assert.*;
import static com.example.androidmessageapp.feature.chat.model.ChatMessage.*;
import java.util.*;
import java.time.Instant;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;

@RunWith(Parameterized.class)
public class MessagePayloadTest {
    private static String id(int i) { return new UUID(0, i).toString(); }
    @Parameterized.Parameters(name="{0}, attachments={1}, text={2}, poll={3}")
    public static List<Object[]> payloads() {
        List<Object[]> cases = new ArrayList<>();
        for (Type type : Type.values()) for (int count : new int[]{0, 1, 5, 6})
            for (String content : new String[]{"absent", "caption"}) for (boolean poll : new boolean[]{false, true})
                cases.add(new Object[]{type, count, content, poll});
        return cases;
    }
    @Parameterized.Parameter(0) public Type type;
    @Parameterized.Parameter(1) public int count;
    @Parameterized.Parameter(2) public String content;
    @Parameterized.Parameter(3) public boolean poll;
    private ChatMessage message(List<Attachment> files) {
        return new ChatMessage(id(1), id(2), id(3), id(4), 1, type, content.equals("absent") ? null : "Chào 👋",
                files, poll ? id(5) : null, null, false, false, List.of(), false,
                new ReceiptCounts(1, 0, 0), Instant.EPOCH, 1);
    }
    @Test public void messageTypeDeterminesAllowedPayloadAndCopiesAttachmentList() {
        List<Attachment> files = new ArrayList<>();
        for (int i = 0; i < count; i++) files.add(new Attachment(id(20 + i), Purpose.CHAT,
                "ảnh " + i + ".png", "image/png", 55, Instant.EPOCH));
        boolean valid;
        switch (type) {
            case TEXT: valid = count == 0 && content.equals("caption") && !poll; break;
            case POLL: valid = count == 0 && content.equals("absent") && poll; break;
            case FILE: valid = (count == 1 || count == 5) && !poll; break;
            default: throw new AssertionError(type);
        }
        if (!valid) {
            assertThrows(IllegalArgumentException.class, () -> message(files));
            return;
        }
        ChatMessage result = message(files);
        files.clear();
        assertEquals(count, result.attachments.size());
        assertEquals(content.equals("absent") ? null : "Chào 👋", result.text);
        assertEquals(poll ? id(5) : null, result.pollId);
        assertThrows(UnsupportedOperationException.class, result.attachments::clear);
    }
}
