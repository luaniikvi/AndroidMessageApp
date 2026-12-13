package com.example.androidmessageapp.feature.chat.ui;

import com.example.androidmessageapp.feature.chat.data.AttachmentSecurity;
import com.example.androidmessageapp.feature.chat.model.ChatMessage;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.Test;
import static org.junit.Assert.*;

/** CHAT-08/CHAT-11: picker must mirror the accepted types and opening must stay private. */
public class AttachmentOpenRulesTest {
    @Test public void pickerTypesAreExactlySupportedChatTypes() {
        String[] types = AttachmentOpenRules.pickerMimeTypes();
        assertEquals(9, types.length);
        for (String mime : types) {
            assertEquals(mime, AttachmentSecurity.requireMime(mime, ChatMessage.Purpose.CHAT));
            assertFalse("No wildcard types", mime.contains("*"));
            assertFalse("Video is not supported", mime.startsWith("video/"));
        }
        assertArrayEquals(new String[] {
                "image/jpeg", "image/png", "audio/aac", "application/pdf", "text/plain",
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                "application/vnd.openxmlformats-officedocument.presentationml.presentation",
                "application/zip"
        }, types);
    }

    @Test public void pickerTypesDefensiveCopy() {
        String[] first = AttachmentOpenRules.pickerMimeTypes();
        first[0] = "video/mp4";
        assertEquals("image/jpeg", AttachmentOpenRules.pickerMimeTypes()[0]);
    }

    @Test public void canonicalPrivateAttachmentAcceptsOnlyDirectAttachments() throws Exception {
        Path directory = Files.createTempDirectory("chat-cache");
        Path completed = Files.createFile(directory.resolve(".attachment-abc.txt"));
        assertEquals(completed.toFile().getCanonicalFile(),
                AttachmentOpenRules.canonicalPrivateAttachment(completed.toFile(), directory.toFile()));

        Path wrongName = Files.createFile(directory.resolve("plain.txt"));
        assertThrows(IllegalArgumentException.class,
                () -> AttachmentOpenRules.canonicalPrivateAttachment(wrongName.toFile(), directory.toFile()));

        Path outside = Files.createTempFile("outside-cache", ".txt");
        assertThrows(IllegalArgumentException.class,
                () -> AttachmentOpenRules.canonicalPrivateAttachment(outside.toFile(), directory.toFile()));
    }
    @Test public void inspectReportsDeletedPrivateCacheFile() throws Exception {
        Path directory = Files.createTempDirectory("chat-cache");
        Path completed = Files.createFile(directory.resolve(".attachment-gone.txt"));
        assertEquals(AttachmentOpenRules.Status.READY,
                AttachmentOpenRules.inspect(completed.toFile(), directory.toFile()).status);
        Files.delete(completed);
        AttachmentOpenRules.Target missing =
                AttachmentOpenRules.inspect(completed.toFile(), directory.toFile());
        assertEquals(AttachmentOpenRules.Status.MISSING, missing.status);
        assertEquals(completed.toFile().getCanonicalFile(), missing.file);
    }
}