package org.codirex.trace.sdk.internal;

import org.codirex.trace.sdk.model.LogEntry;

import java.util.Calendar;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Parses lines produced by {@code logcat -v threadtime}. Pure Java so it can be unit-tested on the JVM. */
public final class LogcatParser {

    // 10-19 14:03:22.123  1234  5678 D MyTag   : message
    private static final Pattern LINE = Pattern.compile(
            "^(\\d{2})-(\\d{2}) (\\d{2}):(\\d{2}):(\\d{2})\\.(\\d{3})\\s+(\\d+)\\s+(\\d+)\\s+([VDIWEFA])\\s+(.*?)\\s*: ?(.*)$");

    private LogcatParser() {}

    /** Returns null for headers ("--------- beginning of main") and anything unparseable. */
    public static LogEntry parse(String line, long nowMillis) {
        if (line == null || line.isEmpty() || line.startsWith("---------")) return null;
        Matcher m = LINE.matcher(line);
        if (!m.matches()) return null;

        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(nowMillis);
        int year = c.get(Calendar.YEAR);
        c.clear();
        c.set(year, Integer.parseInt(m.group(1)) - 1, Integer.parseInt(m.group(2)),
                Integer.parseInt(m.group(3)), Integer.parseInt(m.group(4)), Integer.parseInt(m.group(5)));
        c.set(Calendar.MILLISECOND, Integer.parseInt(m.group(6)));
        long ts = c.getTimeInMillis();
        // logcat has no year: a "future" date means the line is from late last year (Dec -> Jan rollover).
        if (ts > nowMillis + 24L * 60 * 60 * 1000) {
            c.set(Calendar.YEAR, year - 1);
            ts = c.getTimeInMillis();
        }

        return new LogEntry(
                ts,
                Integer.parseInt(m.group(7)),
                Integer.parseInt(m.group(8)),
                LogEntry.levelFromLetter(m.group(9).charAt(0)),
                m.group(10),
                m.group(11));
    }
}
