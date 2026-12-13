package com.example.androidmessageapp.feature.calls.core;

import com.example.androidmessageapp.feature.social.core.InputRules;
import java.util.LinkedHashSet;

/** UUIDs have no order. Remember retired negotiations so a delayed OFFER cannot revive one. */
public final class NegotiationWindow {
    private final LinkedHashSet<String> retired = new LinkedHashSet<>();
    private String current;
    public boolean begin(String id) {
        InputRules.id(id);
        if (id.equals(current) || retired.contains(id)) return false;
        if (current != null) retired.add(current);
        if (retired.size() > 32) retired.remove(retired.iterator().next());
        current = id; return true;
    }
    public boolean current(String id) { return id != null && id.equals(current); }
    public boolean retired(String id) { return retired.contains(id); }
    public void clear() { current = null; retired.clear(); }
}
