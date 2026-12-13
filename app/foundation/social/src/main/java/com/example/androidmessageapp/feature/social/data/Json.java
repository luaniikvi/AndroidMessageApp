package com.example.androidmessageapp.feature.social.data;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/** Fail closed on missing required fields; null is different from an absent field. */
public final class Json {
    private Json() { }
    public interface Parser<T> { T parse(JSONObject value) throws JSONException; }
    public static JSONObject object(Object... pairs) {
        JSONObject result = new JSONObject();
        try {
            for (int i = 0; i < pairs.length; i += 2) result.put((String) pairs[i], pairs[i + 1] == null ? JSONObject.NULL : pairs[i + 1]);
        } catch (JSONException e) { throw new IllegalArgumentException("JSON fields", e); }
        return result;
    }
    public static String text(JSONObject o, String key) throws JSONException {
        Object value = o.get(key);
        if (!(value instanceof String)) throw new JSONException(key);
        return (String) value;
    }
    public static String nullable(JSONObject o, String key) throws JSONException {
        Object value = o.get(key);
        return value == JSONObject.NULL ? null : text(o, key);
    }
    public static String id(JSONObject o, String key) throws JSONException {
        String value = text(o, key);
        try { if (!UUID.fromString(value).toString().equalsIgnoreCase(value)) throw new IllegalArgumentException(); }
        catch (IllegalArgumentException e) { throw new JSONException(key); }
        return value;
    }
    public static String nullableId(JSONObject o, String key) throws JSONException {
        return nullable(o, key) == null ? null : id(o, key);
    }
    public static String time(JSONObject o, String key, boolean nullable) throws JSONException {
        String value = nullable ? nullable(o, key) : text(o, key);
        try { if (value != null) Instant.parse(value); }
        catch (RuntimeException e) { throw new JSONException(key); }
        return value;
    }
    public static boolean bool(JSONObject o, String key) throws JSONException {
        Object value = o.get(key);
        if (!(value instanceof Boolean)) throw new JSONException(key);
        return (Boolean) value;
    }
    public static long number(JSONObject o, String key, long minimum) throws JSONException {
        Object value = o.get(key);
        if (!(value instanceof Number)) throw new JSONException(key);
        double d = ((Number) value).doubleValue();
        if (!Double.isFinite(d) || d != Math.floor(d) || d < minimum || d > 9007199254740991L) throw new JSONException(key);
        return ((Number) value).longValue();
    }
    public static String oneOf(JSONObject o, String key, String... values) throws JSONException {
        String value = text(o, key);
        for (String allowed : values) if (allowed.equals(value)) return value;
        throw new JSONException(key);
    }
    public static <T> List<T> list(JSONArray array, Parser<T> parser) throws JSONException {
        List<T> result = new ArrayList<>();
        for (int i = 0; i < array.length(); i++) result.add(parser.parse(array.getJSONObject(i)));
        return Collections.unmodifiableList(result);
    }
}
