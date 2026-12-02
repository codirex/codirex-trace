package org.codirex.trace.sdk.timber;

import android.util.Log;

import org.codirex.trace.sdk.Trace;

import timber.log.Timber;

/**
 * A Timber tree that sends every Timber log to the Codirex Trace viewer through the Trace API.
 *
 * <p>Timber's own {@code DebugTree} already reaches the viewer, because its output goes to logcat. Use
 * this tree instead of it when you want control over that: {@code new TraceTree()} writes to logcat too
 * (a drop-in replacement for {@code DebugTree}), {@code new TraceTree(false)} sends to the viewer only,
 * which keeps chatty debug logs out of logcat.
 *
 * <p>Only available to apps that have Timber; the SDK itself does not depend on it.
 */
public class TraceTree extends Timber.Tree {

    private final boolean mirrorToLogcat;

    public TraceTree() {
        this(true);
    }

    /** @param mirrorToLogcat also write each line to logcat, like {@code DebugTree} */
    public TraceTree(boolean mirrorToLogcat) {
        this.mirrorToLogcat = mirrorToLogcat;
    }

    @Override
    protected void log(int priority, String tag, String message, Throwable t) {
        String text = t == null ? message : message + "\n" + Log.getStackTraceString(t);
        Trace.log(priority, tag == null ? "Timber" : tag, text, null, mirrorToLogcat);
    }
}
