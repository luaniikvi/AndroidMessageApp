package com.example.androidmessageapp.feature.polls.data;

import com.example.androidmessageapp.foundation.contracts.*;
import com.example.androidmessageapp.feature.social.core.InputRules;
import com.example.androidmessageapp.feature.social.data.*;
import com.example.androidmessageapp.feature.social.model.Poll;
import org.json.JSONArray;
import java.util.List;

public final class PollRepository {
    private final SocialApi api;
    public PollRepository(SocialApi api) { this.api = api; }
    public Subscription create(String conversationId, String question, List<String> options, String clientMessageId, Callback<Poll> callback) {
        InputRules.poll(question, options);
        return api.request("POST", "/conversations/" + InputRules.id(conversationId) + "/polls",
                Json.object("question", question.trim(), "options", new JSONArray(options), "clientMessageId", InputRules.id(clientMessageId)),
                o -> {
                    Poll poll = new Poll(o.getJSONObject("poll")); org.json.JSONObject message = o.getJSONObject("message");
                    if (!conversationId.equals(poll.conversationId) || !"POLL".equals(Json.text(message, "type")) || !poll.id.equals(Json.id(message, "pollId"))
                            || !conversationId.equals(Json.id(message, "conversationId")) || !clientMessageId.equals(Json.id(message, "clientMessageId"))) throw new org.json.JSONException("poll announcement");
                    return poll;
                }, callback);
    }
    public Subscription get(String id, Callback<Poll> callback) { return api.request("GET", path(id), null, o -> decode(id, o), callback); }
    public Subscription vote(String id, String optionId, Callback<Poll> callback) { return api.request("PUT", path(id) + "/vote", Json.object("optionId", InputRules.id(optionId)), o -> decode(id, o), callback); }
    public Subscription close(String id, Callback<Poll> callback) { return api.request("POST", path(id) + "/close", Json.object(), o -> decode(id, o), callback); }
    private Poll decode(String id, org.json.JSONObject o) throws org.json.JSONException {
        Poll value = new Poll(o); if (!id.equals(value.id)) throw new org.json.JSONException("poll identity"); return value;
    }
    private String path(String id) { return "/polls/" + InputRules.id(id); }
}
