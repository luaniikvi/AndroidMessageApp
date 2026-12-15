package com.example.androidmessageapp.feature.chat.data;

import com.example.androidmessageapp.feature.chat.model.ChatMessage;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/** Local courtesy checks. Server authorization and content sniffing remain authoritative. */
public final class AttachmentSecurity {
    private static final Set<String> ALL = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "image/jpeg", "image/png", "audio/aac", "application/pdf", "text/plain", "application/zip",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            "application/vnd.openxmlformats-officedocument.presentationml.presentation")));

    private AttachmentSecurity() { }

    public static String requireMime(String mime, ChatMessage.Purpose purpose) {
        if (mime == null || !ALL.contains(mime)
                || purpose != ChatMessage.Purpose.CHAT
                && !((purpose == ChatMessage.Purpose.AVATAR || purpose == ChatMessage.Purpose.GROUP_AVATAR)
                        && ("image/jpeg".equals(mime) || "image/png".equals(mime)))) {
            throw new IllegalArgumentException("Unsupported content");
        }
        return mime;
    }
}
