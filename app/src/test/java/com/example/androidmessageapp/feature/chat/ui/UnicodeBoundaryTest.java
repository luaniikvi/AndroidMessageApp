package com.example.androidmessageapp.feature.chat.ui;

import com.example.androidmessageapp.feature.chat.model.ChatValues;
import com.example.androidmessageapp.feature.identity.model.Validation;
import com.example.androidmessageapp.data.social.rules.InputRules;
import static org.junit.Assert.*;
import java.util.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;

@RunWith(Parameterized.class)
public class UnicodeBoundaryTest {
    @Parameterized.Parameters(name="{0}, character {1}, length {2}")
    public static List<Object[]> lengths() {
        List<Object[]> cases = new ArrayList<>();
        for (String field : List.of("name", "bio", "message", "question", "option", "preview")) {
            int limit;
            switch (field) {
                case "name": limit = 50; break;
                case "message": limit = 4000; break;
                case "option": limit = 100; break;
                case "preview": limit = 60; break;
                default: limit = 200;
            }
            for (String symbol : List.of("ộ", "😀"))
                for (int length : new int[]{limit - 1, limit, limit + 1})
                    cases.add(new Object[]{field, symbol, length, limit});
        }
        return cases;
    }
    @Parameterized.Parameter(0) public String field;
    @Parameterized.Parameter(1) public String symbol;
    @Parameterized.Parameter(2) public int length;
    @Parameterized.Parameter(3) public int limit;
    private void validate(String text) {
        switch (field) {
            case "message": assertEquals(text, ChatValues.text(text, 4000, true)); break;
            case "question": InputRules.poll(text, List.of("Một", "Hai")); break;
            case "option": InputRules.poll("Đi đâu?", List.of(text, "Khác")); break;
            case "name": assertEquals(text, Validation.text(text, 50, true)); break;
            case "bio": assertEquals(text, Validation.text(text, 200, false)); break;
            default: throw new AssertionError(field);
        }
    }
    @Test public void neverSplitSupplementaryCharactersAtBoundary() {
        String value = symbol.repeat(length);
        if (field.equals("preview")) {
            String expected = length <= limit ? value : symbol.repeat(limit) + "…";
            assertEquals(expected, ChatMessageFormat.preview("  " + value + "\r\n"));
        } else if (length <= limit) validate(value);
        else assertThrows(IllegalArgumentException.class, () -> validate(value));
    }
}
