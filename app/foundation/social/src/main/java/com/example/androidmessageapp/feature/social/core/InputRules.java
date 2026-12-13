package com.example.androidmessageapp.feature.social.core;

import java.util.HashSet;
import java.util.List;
import java.util.UUID;

public final class InputRules {
    private InputRules() { }
    public static String text(String value, int max, String field) {
        if (value == null || value.codePoints().allMatch(c -> Character.isWhitespace(c) || Character.isSpaceChar(c))
                || value.codePointCount(0, value.length()) > max) throw new IllegalArgumentException(field);
        return value.trim();
    }
    public static String id(String value) {
        if (value == null || !UUID.fromString(value).toString().equalsIgnoreCase(value)) throw new IllegalArgumentException("id");
        return value;
    }
    public static void group(String name, List<String> members, String actorId) {
        text(name, Integer.MAX_VALUE, "name"); // Contract v1 does not define a group-name maximum.
        if (members.size() > 99 || members.contains(actorId) || new HashSet<>(members).size() != members.size()) throw new IllegalArgumentException("memberIds");
        for (String member : members) id(member);
    }
    public static void poll(String question, List<String> options) {
        text(question, 200, "question");
        if (options.size() < 2 || options.size() > 10) throw new IllegalArgumentException("options");
        for (String option : options) text(option, 100, "options");
    }
}
