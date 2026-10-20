package org.codirex.trace.viewer.data;

import org.codirex.trace.sdk.model.LogEntry;

import java.util.Locale;

/** A received log line plus viewer-side metadata. Immutable. */
public final class LogItem {

    public final long id;
    public final String packageName;
    public final LogEntry entry;

    private String searchText;

    public LogItem(long id, String packageName, LogEntry entry) {
        this.id = id;
        this.packageName = packageName;
        this.entry = entry;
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
