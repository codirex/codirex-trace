package org.codirex.trace.sdk;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.os.Process;
import android.util.Log;

import org.codirex.trace.sdk.internal.AnrWatchdog;
import org.codirex.trace.sdk.internal.LogcatReader;
import org.codirex.trace.sdk.internal.TraceConnection;
import org.codirex.trace.sdk.protocol.Protocol;

/**
 * Entry point of the SDK. Normally you never call this: {@link TraceInitProvider} starts it at app launch.
 * It only runs in debuggable builds, so it is inert if the library ever ends up in a release APK.
 */
public final class Trace {

    /** Tag used for the SDK's own diagnostics; lines with this tag are never forwarded. */
    public static final String LOG_TAG = "CodirexTrace";
    public static final String SDK_VERSION = BuildConfig.SDK_VERSION;

    private static TraceConnection connection;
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

        String hello = Protocol.encodeHello(app.getPackageName(), Process.myPid(), SDK_VERSION);
        connection = new TraceConnection(app, hello);
        reader = new LogcatReader(connection::offer);
        connection.start();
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

    public static synchronized boolean isRunning() {
        return connection != null;
    }
}
