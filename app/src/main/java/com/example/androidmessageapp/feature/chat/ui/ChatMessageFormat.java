package com.example.androidmessageapp.feature.chat.ui;

import com.example.androidmessageapp.feature.chat.model.ChatMessage;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/** Pure formatting helpers for chat rows; resources supply all user-facing words. */
public final class ChatMessageFormat {
    private static final int PREVIEW_CODEPOINTS = 60;
    private static final int SENDER_ID_CODEPOINTS = 8;
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

    private ChatMessageFormat() { }

    /** Match the repository's Unicode whitespace check before enabling the send action. */
    static boolean hasContent(CharSequence value) {
        return value != null && value.codePoints().anyMatch(c ->
                !Character.isWhitespace(c) && !Character.isSpaceChar(c));
    }

    public static boolean isMine(String senderId, String selfUserId) {
        return senderId != null && senderId.equals(selfUserId);
    }

    /** Self label for the current account, otherwise a bounded stable prefix of the sender id. */
    public static String senderTag(String senderId, String selfUserId, String selfLabel) {
        if (isMine(senderId, selfUserId)) return selfLabel;
        return shortId(senderId);
    }

    public static String shortId(String id) {
        if (id == null || id.isEmpty()) return "";
        int end = id.codePointCount(0, id.length()) <= SENDER_ID_CODEPOINTS
                ? id.length() : id.offsetByCodePoints(0, SENDER_ID_CODEPOINTS);
        return id.substring(0, end);
    }

    public static String time(Instant createdAt, ZoneId zone) {
        return TIME.withZone(zone).format(createdAt);
    }

    public static String preview(String text) {
        if (text == null) return "";
        String flat = text.replaceAll("\\s+", " ").trim();
        if (flat.codePointCount(0, flat.length()) <= PREVIEW_CODEPOINTS) return flat;
        int end = flat.offsetByCodePoints(0, PREVIEW_CODEPOINTS);
        return flat.substring(0, end) + "\u2026";
    }

    public static String reactionEmoji(String keyword) {
        if ("like".equals(keyword)) return "\uD83D\uDC4D";
        if ("heart".equals(keyword)) return "\u2764\uFE0F";
        if ("laugh".equals(keyword)) return "\uD83D\uDE02";
        if ("surprise".equals(keyword)) return "\uD83D\uDE2E";
        if ("sad".equals(keyword)) return "\uD83D\uDE22";
        if ("angry".equals(keyword)) return "\uD83D\uDE20";
        return keyword;
    }

    public static List<ReactionPart> reactionParts(List<ChatMessage.ReactionCount> reactions) {
        List<ReactionPart> parts = new ArrayList<>();
        for (ChatMessage.ReactionCount reaction : reactions) {
            parts.add(new ReactionPart(reactionEmoji(reaction.emoji), reaction.count, reaction.mine));
        }
        return parts;
    }

    public static final class ReactionPart {
        public final String emoji;
        public final int count;
        public final boolean mine;

        ReactionPart(String emoji, int count, boolean mine) {
            this.emoji = emoji;
            this.count = count;
            this.mine = mine;
        }
    }
}
