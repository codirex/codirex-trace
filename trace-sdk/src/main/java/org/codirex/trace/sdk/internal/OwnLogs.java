package org.codirex.trace.sdk.internal;

import org.codirex.trace.sdk.model.LogEntry;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Lines the Trace API wrote to logcat itself ("mirrored") after sending them to the viewer directly.
 * The logcat reader would pick them up again, so it asks here and skips them: a line is expected
 * once per mirrored copy, and forgotten after a few seconds if logcat never delivers it.
 */
public final class OwnLogs {

    private static final long TTL_MS = 5_000;
    private static final int PURGE_ABOVE = 256;

    private static final Object LOCK = new Object();
    /** key -> {copies still expected, time the last one was registered} */
    private static final Map<String, long[]> EXPECTED = new HashMap<>();

    private OwnLogs() {}

    /** Registers a message about to be written to logcat; multi-line messages are one logcat line per line. */
    public static void expect(int level, String tag, String message) {
        long now = System.currentTimeMillis();
        synchronized (LOCK) {
            if (EXPECTED.size() > PURGE_ABOVE) purge(now);
            for (String line : message.split("\n", -1)) {
                long[] slot = EXPECTED.get(key(level, tag, line));
                if (slot == null) {
                    slot = new long[2];
                    EXPECTED.put(key(level, tag, line), slot);
                }
                slot[0]++;
                slot[1] = now;
            }
        }
    }

    /** @return true if {@code entry} is one of our own mirrored lines, which must not be sent a second time */
    public static boolean consume(LogEntry entry) {
        synchronized (LOCK) {
            if (EXPECTED.isEmpty()) return false;
            String key = key(entry.level(), entry.tag(), entry.message());
            long[] slot = EXPECTED.get(key);
            if (slot == null) return false;
            if (--slot[0] <= 0) EXPECTED.remove(key);
            return true;
        }
    }

    private static void purge(long now) {
        Iterator<long[]> it = EXPECTED.values().iterator();
        while (it.hasNext()) {
            if (now - it.next()[1] > TTL_MS) it.remove();
        }
    }

    private static String key(int level, String tag, String line) {
        return level + "\u0000" + tag + "\u0000" + line;
    }
}
