package com.example.androidmessageapp.feature.chat;

import com.example.androidmessageapp.feature.chat.data.AttachmentModels;
import com.example.androidmessageapp.feature.chat.data.AttachmentSecurity;
import com.example.androidmessageapp.feature.chat.model.ChatMessage;
import com.example.androidmessageapp.feature.chat.model.SendFileRequest;
import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class AttachmentSecurityTest {
    private static final String CONVERSATION = "00000000-0000-0000-0000-000000000001";

    @Test public void chatAllowsRecordedAac() {
        new AttachmentModels.UploadRequest(ChatMessage.Purpose.CHAT, CONVERSATION, "voice-1.aac",
                "audio/aac", 4096);
        assertEquals("audio/aac", AttachmentSecurity.requireMime("audio/aac", ChatMessage.Purpose.CHAT));
    }

    @Test(expected = IllegalArgumentException.class)
    public void avatarRejectsRecordedAudio() {
        new AttachmentModels.UploadRequest(ChatMessage.Purpose.AVATAR, null, "voice-1.aac",
                "audio/aac", 4096);
    }

    @Test public void avatarAllowsOnlyImages() {
        new AttachmentModels.UploadRequest(ChatMessage.Purpose.AVATAR, null, "avatar.png",
                "image/png", 4);
    }

    @Test(expected = IllegalArgumentException.class)
    public void avatarRejectsDocumentMime() {
        new AttachmentModels.UploadRequest(ChatMessage.Purpose.AVATAR, null, "avatar.pdf",
                "application/pdf", 4);
    }

    @Test(expected = IllegalArgumentException.class)
    public void groupAvatarRequiresConversation() {
        new AttachmentModels.UploadRequest(ChatMessage.Purpose.GROUP_AVATAR, null, "group.png",
                "image/png", 4);
    }

    @Test(expected = IllegalArgumentException.class)
    public void filenameCannotEscapePrivateStorage() {
        new AttachmentModels.UploadRequest(ChatMessage.Purpose.CHAT, CONVERSATION, "../secret.txt",
                "text/plain", 4);
    }

    @Test(expected = IllegalArgumentException.class)
    public void fileMessageRejectsDuplicateAttachmentIds() {
        String id = "00000000-0000-0000-0000-000000000002";
        new SendFileRequest("00000000-0000-0000-0000-000000000003",
                Arrays.asList(id, id), "caption", null);
    }

    @Test(expected = IllegalArgumentException.class)
    public void fileMessageRejectsMoreThanFiveAttachments() {
        new SendFileRequest("00000000-0000-0000-0000-000000000003",
                Arrays.asList(
                        "00000000-0000-0000-0000-000000000002",
                        "00000000-0000-0000-0000-000000000004",
                        "00000000-0000-0000-0000-000000000005",
                        "00000000-0000-0000-0000-000000000006",
                        "00000000-0000-0000-0000-000000000007",
                        "00000000-0000-0000-0000-000000000008"), null, null);
    }
}
