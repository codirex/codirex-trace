package org.codirex.trace.sdk.internal;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Detects a blocked main thread (an ANR in the making) and reports it through logcat, so it flows
 * to the viewer like any other line. The report is one {@link #TAG} error with the main thread's
 * stack trace, written once per blocking episode.
 *
 * <p>Detection is sampled: a tick is posted to the main thread and, if it hasn't run after
 * {@link #THRESHOLD_MS}, the thread counts as blocked. The reported duration is therefore a lower
 * bound.
 */
public final class AnrWatchdog {

    /** Tag of the report line; the viewer recognises it as an ANR event. */
    public static final String TAG = "TraceANR";

    private static final long THRESHOLD_MS = 5_000;
    private static final long RECHECK_MS = 250;

    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile boolean running;
    private Thread thread;

    public synchronized void start() {
        if (running) return;
        running = true;
        thread = new Thread(this::loop, "codirex-trace-anr");
        thread.setDaemon(true);
        thread.start();
    }

    public synchronized void stop() {
        running = false;
        if (thread != null) thread.interrupt();
        thread = null;
    }

    private void loop() {
        AtomicBoolean ticked = new AtomicBoolean();
        try {
            while (running) {
                ticked.set(false);
                long postedAt = SystemClock.uptimeMillis();
                main.post(() -> ticked.set(true));
                Thread.sleep(THRESHOLD_MS);
                if (ticked.get()) continue;

                // Right after the process is thawed the tick may simply not have run yet.
                Thread.sleep(RECHECK_MS);
                if (ticked.get()) continue;

                report(SystemClock.uptimeMillis() - postedAt);
                while (running && !ticked.get()) Thread.sleep(RECHECK_MS); // one report per episode
            }
        } catch (InterruptedException ignored) {
            // stopped
        }
    }

    private static void report(long blockedMs) {
        StringBuilder sb = new StringBuilder("Main thread not responding for at least ")
                .append(blockedMs).append(" ms");
        for (StackTraceElement frame : Looper.getMainLooper().getThread().getStackTrace()) {
            sb.append("\n\tat ").append(frame);
        }
        Log.e(TAG, sb.toString());
    }
}
