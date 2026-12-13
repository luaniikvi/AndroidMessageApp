package com.example.androidmessageapp.feature.groups.data;

import com.example.androidmessageapp.foundation.contracts.Callback;
import com.example.androidmessageapp.foundation.contracts.Subscription;
import com.example.androidmessageapp.feature.social.data.SocialApi;
import com.example.androidmessageapp.feature.social.model.Page;
import com.example.androidmessageapp.feature.social.model.UserPublic;
import java.util.Objects;

/** Backend user search for the group picker; the session owner closes the supplied API. */
public final class HttpPeopleSource implements PeopleSource {
    private final SocialApi api;

    public HttpPeopleSource(SocialApi api) { this.api = Objects.requireNonNull(api, "api"); }

    @Override public Subscription search(String q, String cursor, Callback<Page<UserPublic>> callback) {
        Objects.requireNonNull(q, "q");
        if (q.codePointCount(0, q.length()) > 100) throw new IllegalArgumentException("q");
        return api.request("GET", "/users?q=" + SocialApi.query(q) + "&limit=30"
                        + (cursor == null ? "" : "&cursor=" + SocialApi.query(cursor)), null,
                data -> new Page<>(data, UserPublic::new), callback);
    }
}
