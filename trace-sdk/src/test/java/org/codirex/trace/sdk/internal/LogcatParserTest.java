package org.codirex.trace.sdk.internal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import org.codirex.trace.sdk.model.LogEntry;
import org.junit.Test;

import java.util.Calendar;

public class LogcatParserTest {

    private static long at(int year, int month, int day, int hour, int minute, int second, int millis) {
        Calendar c = Calendar.getInstance();
        c.clear();
        c.set(year, month, day, hour, minute, second);
        c.set(Calendar.MILLISECOND, millis);
        return c.getTimeInMillis();
    }

    private static final long NOW = at(2026, Calendar.OCTOBER, 20, 12, 0, 0, 0);

    @Test
    public void parsesAThreadtimeLine() {
        LogEntry e = LogcatParser.parse("10-19 14:03:22.123  1234  5678 D MyTag   : hello world", NOW);

        assertNotNull(e);
        assertEquals(at(2026, Calendar.OCTOBER, 19, 14, 3, 22, 123), e.timestampMillis());
        assertEquals(1234, e.pid());
        assertEquals(5678, e.tid());
        assertEquals(LogEntry.DEBUG, e.level());
        assertEquals("MyTag", e.tag());
        assertEquals("hello world", e.message());
    }

    @Test
    public void theMessageMayContainColons() {
        LogEntry e = LogcatParser.parse("10-19 14:03:22.123  1  2 I Net: GET /a: 200 OK", NOW);

        assertNotNull(e);
        assertEquals("Net", e.tag());
        assertEquals("GET /a: 200 OK", e.message());
    }

    @Test
    public void everyLevelLetterIsRecognised() {
        String letters = "VDIWEA";
        int[] levels = {LogEntry.VERBOSE, LogEntry.DEBUG, LogEntry.INFO, LogEntry.WARN, LogEntry.ERROR, LogEntry.ASSERT};
        for (int i = 0; i < letters.length(); i++) {
            LogEntry e = LogcatParser.parse("10-19 14:03:22.123  1  2 " + letters.charAt(i) + " T: m", NOW);
            assertNotNull(e);
            assertEquals(levels[i], e.level());
        }
    }

    @Test
    public void fatalCountsAsError() {
        LogEntry e = LogcatParser.parse("10-19 14:03:22.123  1  2 F T: boom", NOW);
        assertNotNull(e);
        assertEquals(LogEntry.ERROR, e.level());
    }

    @Test
    public void headersAndGarbageAreIgnored() {
        assertNull(LogcatParser.parse("--------- beginning of main", NOW));
        assertNull(LogcatParser.parse("", NOW));
        assertNull(LogcatParser.parse(null, NOW));
        assertNull(LogcatParser.parse("not a log line at all", NOW));
    }

    @Test
    public void aDateInTheFutureBelongsToLastYear() {
        long january = at(2026, Calendar.JANUARY, 2, 12, 0, 0, 0);

        LogEntry e = LogcatParser.parse("12-31 23:59:59.000  1  2 I T: late", january);

        assertNotNull(e);
        assertEquals(at(2025, Calendar.DECEMBER, 31, 23, 59, 59, 0), e.timestampMillis());
    }
}
