package com.example.androidmessageapp.feature.social.model;

import org.json.JSONException;
import org.json.JSONObject;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import com.example.androidmessageapp.feature.social.data.Json;

public final class Poll {
    public final String id, conversationId, creatorId, question, myOptionId, createdAt;
    public final List<Option> options;
    public final long version, totalVoters;
    public final boolean closed;
    public Poll(JSONObject o) throws JSONException {
        id = Json.id(o, "id"); conversationId = Json.id(o, "conversationId"); creatorId = Json.id(o, "creatorId");
        question = Json.text(o, "question"); myOptionId = Json.nullableId(o, "myOptionId");
        createdAt = Json.time(o, "createdAt", false); version = Json.number(o, "version", 1);
        totalVoters = Json.number(o, "totalVoters", 0); closed = Json.bool(o, "closed");
        options = Json.list(o.getJSONArray("options"), Option::new);
        Set<String> ids = new HashSet<>();
        for (Option option : options) if (!ids.add(option.id) || option.voteCount > totalVoters) throw new JSONException("poll options");
        if (options.size() < 2 || options.size() > 10 || (myOptionId != null && !ids.contains(myOptionId))) throw new JSONException("poll options");
    }
    public int percent(Option option) { return totalVoters == 0 ? 0 : (int) Math.round(option.voteCount * 100d / totalVoters); }
    public boolean supersedes(Poll old, long minimumVersion) {
        return version >= minimumVersion && (old == null || (id.equals(old.id) && conversationId.equals(old.conversationId)
                && creatorId.equals(old.creatorId) && version > old.version && (!old.closed || closed)));
    }
    public static final class Option {
        public final String id, text;
        public final long voteCount;
        public Option(JSONObject o) throws JSONException {
            id = Json.id(o, "id"); text = Json.text(o, "text"); voteCount = Json.number(o, "voteCount", 0);
        }
    }
}
