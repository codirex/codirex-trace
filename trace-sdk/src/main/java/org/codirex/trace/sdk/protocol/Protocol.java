package org.codirex.trace.sdk.protocol;

import android.os.Build;

import org.codirex.trace.sdk.model.LogEntry;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Wire format shared by the SDK and the viewer: one JSON object per line (UTF-8, '\n' terminated).
 * Newlines inside messages are escaped by JSON, so a line is always exactly one frame.
 *
 * <p>Protocol 2 adds authentication: before connecting, the SDK asks the viewer's token provider
 * ({@link #TOKEN_AUTHORITY}) for a token bound to its own package, and sends it in the hello frame.
 * The viewer only hands tokens to debuggable apps, and only for the caller's own package, so an
 * app cannot stream logs under another app's name.
 *
 * <p>A log frame may carry a {@code fields} object of string key-values (the Trace API's structured
 * logs). It is optional, so older viewers simply ignore it.
 */
public final class Protocol {

    public static final int VERSION = 2;

    /** The viewer listens here (loopback only); the SDK connects to it. */
    public static final String HOST = "127.0.0.1";
    public static final int PORT = 47631;

    public static final String VIEWER_PACKAGE = "org.codirex.trace.viewer";
    public static final String VIEWER_SERVICE = "org.codirex.trace.viewer.service.TraceService";

    /** Content provider of the viewer that issues connection tokens (see {@link #METHOD_GET_TOKEN}). */
    public static final String TOKEN_AUTHORITY = "org.codirex.trace.viewer.token";
    public static final String METHOD_GET_TOKEN = "get_token";
    public static final String KEY_TOKEN = "token";

    public static final String TYPE_HELLO = "hello";
    public static final String TYPE_LOG = "log";

    // Limits applied when reading fields, so one frame can't make the viewer allocate without bound.
    private static final int MAX_FIELDS = 32;
    private static final int MAX_FIELD_KEY = 64;
    private static final int MAX_FIELD_VALUE = 2_048;

    private Protocol() {}

    /** First frame on every new connection; identifies the app the following logs belong to. */
    public static String encodeHello(String packageName, int pid, String sdkVersion, String token) {
        try {
            return new JSONObject()
                    .put("type", TYPE_HELLO)
                    .put("protocol", VERSION)
                    .put("package", packageName)
                    .put("pid", pid)
                    .put("sdk", sdkVersion)
                    .put("token", token == null ? "" : token)
                    .put("device", Build.MANUFACTURER + " " + Build.MODEL)
                    .put("api", Build.VERSION.SDK_INT)
                    .toString();
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Hello without a token, as sent by SDKs before protocol 2. */
    public static String encodeHello(String packageName, int pid, String sdkVersion) {
        return encodeHello(packageName, pid, sdkVersion, null);
    }

    public static String encodeLog(LogEntry entry) {
        try {
            JSONObject json = new JSONObject()
                    .put("type", TYPE_LOG)
                    .put("ts", entry.timestampMillis())
                    .put("pid", entry.pid())
                    .put("tid", entry.tid())
                    .put("level", entry.level())
                    .put("tag", entry.tag())
                    .put("msg", entry.message());
            if (!entry.fields().isEmpty()) json.put("fields", new JSONObject(entry.fields()));
            return json.toString();
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Decodes a "log" frame; returns null for any other frame type. */
    public static LogEntry decodeLog(JSONObject json) {
        if (!TYPE_LOG.equals(json.optString("type"))) return null;
        return new LogEntry(
                json.optLong("ts"),
                json.optInt("pid"),
                json.optInt("tid"),
                json.optInt("level", LogEntry.INFO),
                json.optString("tag"),
                json.optString("msg"),
                decodeFields(json.optJSONObject("fields")));
    }

    private static Map<String, String> decodeFields(JSONObject object) {
        if (object == null || object.length() == 0) return Collections.emptyMap();
        Map<String, String> fields = new LinkedHashMap<>();
        Iterator<String> keys = object.keys();
        while (keys.hasNext() && fields.size() < MAX_FIELDS) {
            String key = keys.next();
            fields.put(clip(key, MAX_FIELD_KEY), clip(object.optString(key), MAX_FIELD_VALUE));
        }
        return fields;
    }

    private static String clip(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max);
    }
}
