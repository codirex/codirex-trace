package org.codirex.trace.sdk.protocol;

import android.os.Build;

import org.codirex.trace.sdk.model.LogEntry;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Wire format shared by the SDK and the viewer: one JSON object per line (UTF-8, '\n' terminated).
 * Newlines inside messages are escaped by JSON, so a line is always exactly one frame.
 */
public final class Protocol {

    public static final int VERSION = 1;

    /** The viewer listens here (loopback only); the SDK connects to it. */
    public static final String HOST = "127.0.0.1";
    public static final int PORT = 47631;

    public static final String VIEWER_PACKAGE = "org.codirex.trace.viewer";
    public static final String VIEWER_SERVICE = "org.codirex.trace.viewer.service.TraceService";

    public static final String TYPE_HELLO = "hello";
    public static final String TYPE_LOG = "log";

    private Protocol() {}

    /** First frame on every new connection; identifies the app the following logs belong to. */
    public static String encodeHello(String packageName, int pid, String sdkVersion) {
        try {
            return new JSONObject()
                    .put("type", TYPE_HELLO)
                    .put("protocol", VERSION)
                    .put("package", packageName)
                    .put("pid", pid)
                    .put("sdk", sdkVersion)
                    .put("device", Build.MANUFACTURER + " " + Build.MODEL)
                    .put("api", Build.VERSION.SDK_INT)
                    .toString();
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    public static String encodeLog(LogEntry entry) {
        try {
            return new JSONObject()
                    .put("type", TYPE_LOG)
                    .put("ts", entry.timestampMillis())
                    .put("pid", entry.pid())
                    .put("tid", entry.tid())
                    .put("level", entry.level())
                    .put("tag", entry.tag())
                    .put("msg", entry.message())
                    .toString();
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
                json.optString("msg"));
    }
}
