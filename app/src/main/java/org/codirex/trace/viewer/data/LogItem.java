package org.codirex.trace.viewer.data;

import org.codirex.trace.sdk.internal.AnrWatchdog;
import org.codirex.trace.sdk.model.LogEntry;

import java.util.Locale;

/** A received log line plus viewer-side metadata. Immutable. */
public final class LogItem {

    public static final int EVENT_NONE = 0;
    public static final int EVENT_CRASH = 1;
    public static final int EVENT_ANR = 2;

    public final long id;
    public final String packageName;
    public final LogEntry entry;
    /** {@link #EVENT_NONE}, {@link #EVENT_CRASH} or {@link #EVENT_ANR}: lines that belong to a crash or an ANR. */
    public final int event;

    private String searchText;

    public LogItem(long id, String packageName, LogEntry entry) {
        this.id = id;
        this.packageName = packageName;
        this.entry = entry;
        this.event = detectEvent(entry);
    }

    /**
     * Every line of a crash stack trace is tagged AndroidRuntime, so the whole trace is marked, not
     * just its first line. ANRs come from the SDK watchdog (or from a system "ANR in" line if one
     * ever reaches the viewer).
     */
    private static int detectEvent(LogEntry e) {
        String tag = e.tag();
        String msg = e.message();
        if (AnrWatchdog.TAG.equals(tag)) return EVENT_ANR;
        if ("AndroidRuntime".equals(tag) && e.level() >= LogEntry.ERROR) return EVENT_CRASH;
        if (msg != null) {
            if ("libc".equals(tag) && msg.startsWith("Fatal signal")) return EVENT_CRASH;
            if (msg.startsWith("ANR in ")) return EVENT_ANR;
        }
        return EVENT_NONE;
    }

    /** Lower-cased "tag\nmessage", built lazily and reused by every search. */
    public String searchText() {
        String s = searchText;
        if (s == null) {
            s = (entry.tag() + '\n' + entry.message()).toLowerCase(Locale.ROOT);
            searchText = s;
        }
        return s;
    }
}
