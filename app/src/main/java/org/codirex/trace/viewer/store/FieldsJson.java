package org.codirex.trace.viewer.store;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/** Structured log fields as a JSON object (for the database and for handing them to a sheet). */
public final class FieldsJson {

    private FieldsJson() {}

    /** @return the JSON text, or null when there are no fields */
    @Nullable
    public static String encode(@NonNull Map<String, String> fields) {
        return fields.isEmpty() ? null : new JSONObject(fields).toString();
    }

    /** Never null; unreadable input gives no fields. Keeps the stored order. */
    @NonNull
    public static Map<String, String> decode(@Nullable String json) {
        if (json == null || json.isEmpty()) return Collections.emptyMap();
        try {
            JSONObject object = new JSONObject(json);
            Map<String, String> out = new LinkedHashMap<>();
            Iterator<String> keys = object.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                out.put(key, object.optString(key));
            }
            return out;
        } catch (JSONException e) {
            return Collections.emptyMap();
        }
    }
}
