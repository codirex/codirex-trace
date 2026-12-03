package org.codirex.trace.viewer.data;

import org.codirex.trace.sdk.internal.AnrWatchdog;
import org.codirex.trace.sdk.model.LogEntry;

import java.util.Locale;
import java.util.Map;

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
    private String fieldsText;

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

    /** The structured fields as "key=value, key2=value2", or "" when the line has none. Built once. */
    public String fieldsText() {
        String s = fieldsText;
        if (s == null) {
            StringBuilder sb = new StringBuilder();
            for (Map.Entry<String, String> e : entry.fields().entrySet()) {
                if (sb.length() > 0) sb.append(", ");
                sb.append(e.getKey()).append('=').append(e.getValue());
            }
            s = sb.toString();
            fieldsText = s;
        }
        return s;
    }

    /** Lower-cased "tag\nmessage\nfields", built lazily and reused by every search. */
    public String searchText() {
        String s = searchText;
        if (s == null) {
            String fields = entry.fields().isEmpty() ? "" : "\n" + fieldsText();
            s = (entry.tag() + '\n' + entry.message() + fields).toLowerCase(Locale.ROOT);
            searchText = s;
        }
        return s;
    }
}
