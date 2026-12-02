package org.codirex.trace.sdk;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.os.Process;
import android.util.Log;

import org.codirex.trace.sdk.internal.AnrWatchdog;
import org.codirex.trace.sdk.internal.LogcatReader;
import org.codirex.trace.sdk.internal.OwnLogs;
import org.codirex.trace.sdk.internal.TraceConnection;
import org.codirex.trace.sdk.model.LogEntry;
import org.codirex.trace.sdk.protocol.Protocol;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Entry point of the SDK. Normally you never start it: {@link TraceInitProvider} does that at app launch.
 * It only runs in debuggable builds, so it is inert if the library ever ends up in a release APK.
 *
 * <p>Besides streaming logcat it offers structured logs: {@code Trace.i("Cart", "Item added", "sku", sku,
 * "qty", 2)} sends the message together with its key-values (shown as fields in the viewer, and
 * searchable), and writes the usual line to logcat as well.
 */
public final class Trace {

    /** Tag used for the SDK's own diagnostics; lines with this tag are never forwarded. */
    public static final String LOG_TAG = "CodirexTrace";
    public static final String SDK_VERSION = BuildConfig.SDK_VERSION;

    private static volatile TraceConnection connection;
    private static LogcatReader reader;
    private static AnrWatchdog anrWatchdog;

    private Trace() {}

    public static synchronized void start(Context context) {
        if (connection != null) return;
        Context app = context.getApplicationContext() != null ? context.getApplicationContext() : context;

        // The viewer links this SDK for the wire format only; it must never stream its own logs to itself.
        if (Protocol.VIEWER_PACKAGE.equals(app.getPackageName())) return;

        if ((app.getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) == 0) {
            Log.w(LOG_TAG, "App is not debuggable; Codirex Trace stays disabled.");
            return;
        }

        final TraceConnection conn = new TraceConnection(app, app.getPackageName(), Process.myPid(), SDK_VERSION);
        connection = conn;
        // Lines written by the structured API were already sent; don't send their logcat copy again.
        reader = new LogcatReader(entry -> {
            if (!OwnLogs.consume(entry)) conn.offer(entry);
        });
        conn.start();
        reader.start();
        // Reports a blocked main thread as a TraceANR error line, which the viewer shows as an ANR event.
        anrWatchdog = new AnrWatchdog();
        anrWatchdog.start();
        Log.i(LOG_TAG, "Streaming logcat to the Codirex Trace viewer.");
    }

    public static synchronized void stop() {
        if (anrWatchdog != null) anrWatchdog.stop();
        if (reader != null) reader.stop();
        if (connection != null) connection.stop();
        anrWatchdog = null;
        reader = null;
        connection = null;
    }

    public static boolean isRunning() {
        return connection != null;
    }

    // ---- structured logs ----

    /** @param keyValues alternating keys and values: {@code "sku", sku, "qty", 2} */
    public static void v(String tag, String message, Object... keyValues) {
        log(Log.VERBOSE, tag, message, pairs(keyValues));
    }

    public static void d(String tag, String message, Object... keyValues) {
        log(Log.DEBUG, tag, message, pairs(keyValues));
    }

    public static void i(String tag, String message, Object... keyValues) {
        log(Log.INFO, tag, message, pairs(keyValues));
    }

    public static void w(String tag, String message, Object... keyValues) {
        log(Log.WARN, tag, message, pairs(keyValues));
    }

    public static void e(String tag, String message, Object... keyValues) {
        log(Log.ERROR, tag, message, pairs(keyValues));
    }

    /** Logs to the viewer and to logcat. */
    public static void log(int level, String tag, String message, Map<String, ?> fields) {
        log(level, tag, message, fields, true);
    }

    /**
     * Sends a log with structured fields to the viewer. Does nothing when the SDK is not running
     * (release builds, or the viewer app itself).
     *
     * @param level          an {@code android.util.Log} priority (VERBOSE..ASSERT)
     * @param mirrorToLogcat also write the line to logcat, as {@code message  {key=value, ...}}; pass false
     *                       for a log that should only exist in the viewer
     */
    public static void log(int level, String tag, String message, Map<String, ?> fields, boolean mirrorToLogcat) {
        TraceConnection conn = connection;
        if (conn == null) return;

        String safeTag = tag == null ? "Trace" : tag;
        String text = message == null ? "" : message;
        Map<String, String> kv = stringify(fields);

        if (mirrorToLogcat) {
            String line = kv.isEmpty() ? text : text + "  " + render(kv);
            OwnLogs.expect(level, safeTag, line); // before writing, so the reader can't win the race
            Log.println(level, safeTag, line);
        }
        conn.offer(new LogEntry(System.currentTimeMillis(), Process.myPid(), Process.myTid(),
                level, safeTag, text, kv));
    }

    private static Map<String, Object> pairs(Object[] keyValues) {
        if (keyValues == null || keyValues.length == 0) return Collections.emptyMap();
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i < keyValues.length; i += 2) {
            map.put(String.valueOf(keyValues[i]), i + 1 < keyValues.length ? keyValues[i + 1] : "(missing)");
        }
        return map;
    }

    private static Map<String, String> stringify(Map<String, ?> fields) {
        if (fields == null || fields.isEmpty()) return Collections.emptyMap();
        Map<String, String> out = new LinkedHashMap<>();
        for (Map.Entry<String, ?> e : fields.entrySet()) {
            Object v = e.getValue();
            out.put(String.valueOf(e.getKey()), v instanceof Object[] ? Arrays.deepToString((Object[]) v) : String.valueOf(v));
        }
        return out;
    }

    private static String render(Map<String, String> fields) {
        StringBuilder sb = new StringBuilder("{");
        for (Map.Entry<String, String> e : fields.entrySet()) {
            if (sb.length() > 1) sb.append(", ");
            sb.append(e.getKey()).append('=').append(e.getValue());
        }
        return sb.append('}').toString();
    }
}
