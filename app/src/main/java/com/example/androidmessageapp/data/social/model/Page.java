package com.example.androidmessageapp.data.social.model;

import org.json.JSONException;
import org.json.JSONObject;
import java.util.List;
import com.example.androidmessageapp.data.social.Json;

public final class Page<T> {
    public final List<T> items;
    public final String nextCursor;
    public Page(JSONObject o, Json.Parser<T> parser) throws JSONException {
        items = Json.list(o.getJSONArray("items"), parser); nextCursor = Json.nullable(o, "nextCursor");
    }
}
