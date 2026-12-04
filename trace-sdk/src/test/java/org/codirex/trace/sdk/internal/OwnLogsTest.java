package org.codirex.trace.sdk.internal;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.codirex.trace.sdk.model.LogEntry;
import org.junit.Test;

public class OwnLogsTest {

    // The registry is global, so every test uses its own tag.

    private static LogEntry line(int level, String tag, String message) {
        return new LogEntry(0, 1, 1, level, tag, message);
    }

    @Test
    public void aMirroredLineIsConsumedOnce() {
        OwnLogs.expect(LogEntry.INFO, "OwnLogsOnce", "hello");

        assertTrue(OwnLogs.consume(line(LogEntry.INFO, "OwnLogsOnce", "hello")));
        assertFalse(OwnLogs.consume(line(LogEntry.INFO, "OwnLogsOnce", "hello")));
    }

    @Test
    public void otherLinesAreLeftAlone() {
        OwnLogs.expect(LogEntry.INFO, "OwnLogsOther", "hello");

        assertFalse(OwnLogs.consume(line(LogEntry.WARN, "OwnLogsOther", "hello")));   // other level
        assertFalse(OwnLogs.consume(line(LogEntry.INFO, "OwnLogsOther2", "hello")));  // other tag
        assertFalse(OwnLogs.consume(line(LogEntry.INFO, "OwnLogsOther", "bye")));     // other message
        assertTrue(OwnLogs.consume(line(LogEntry.INFO, "OwnLogsOther", "hello")));    // the real one is still there
    }

    @Test
    public void aMultiLineMessageIsOneLogcatLinePerLine() {
        OwnLogs.expect(LogEntry.ERROR, "OwnLogsMulti", "first\nsecond");

        assertTrue(OwnLogs.consume(line(LogEntry.ERROR, "OwnLogsMulti", "first")));
        assertTrue(OwnLogs.consume(line(LogEntry.ERROR, "OwnLogsMulti", "second")));
        assertFalse(OwnLogs.consume(line(LogEntry.ERROR, "OwnLogsMulti", "first")));
    }

    @Test
    public void twoMirroredCopiesAreConsumedTwice() {
        OwnLogs.expect(LogEntry.DEBUG, "OwnLogsTwice", "same");
        OwnLogs.expect(LogEntry.DEBUG, "OwnLogsTwice", "same");

        assertTrue(OwnLogs.consume(line(LogEntry.DEBUG, "OwnLogsTwice", "same")));
        assertTrue(OwnLogs.consume(line(LogEntry.DEBUG, "OwnLogsTwice", "same")));
        assertFalse(OwnLogs.consume(line(LogEntry.DEBUG, "OwnLogsTwice", "same")));
    }

    @Test
    public void nothingIsConsumedWhenNothingWasExpected() {
        assertFalse(OwnLogs.consume(line(LogEntry.INFO, "OwnLogsNever", "x")));
    }
}
