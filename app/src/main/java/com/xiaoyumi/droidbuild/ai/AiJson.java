package com.xiaoyumi.droidbuild.ai;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Small JSON helpers shared by the AI module (org.json is built into Android). */
final class AiJson {

    private AiJson() {}

    /** Builds an object from alternating key/value pairs; null values are skipped. */
    static JSONObject obj(Object... pairs) {
        JSONObject o = new JSONObject();
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            Object value = pairs[i + 1];
            if (value == null) continue;
            try {
                o.put(String.valueOf(pairs[i]), value);
            } catch (JSONException ignored) {
                // only reachable for non-serializable values, which never occur here
            }
        }
        return o;
    }

    static JSONArray arr(Object... items) {
        JSONArray a = new JSONArray();
        for (Object item : items) a.put(item);
        return a;
    }

    /** JSONObject.put is checked; this keeps call sites readable. */
    static void put(JSONObject target, String key, Object value) {
        try {
            target.put(key, value);
        } catch (JSONException ignored) {
            // only non-serializable values would land here
        }
    }

    static JSONObject parseObject(String raw) {
        try {
            return new JSONObject(raw);
        } catch (JSONException ex) {
            return null;
        }
    }
}
