package org.codirex.trace.sdk.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.util.HashMap;
import java.util.Map;

public class LogEntryTest {

    @Test
    public void levelLettersRoundTrip() {
        int[] levels = {LogEntry.VERBOSE, LogEntry.DEBUG, LogEntry.INFO, LogEntry.WARN, LogEntry.ERROR, LogEntry.ASSERT};
        for (int level : levels) {
            LogEntry e = new LogEntry(0, 1, 1, level, "T", "m");
            assertEquals(level, LogEntry.levelFromLetter(e.levelLetter()));
        }
    }

    @Test
    public void fatalAndUnknownLettersAreMapped() {
        assertEquals(LogEntry.ERROR, LogEntry.levelFromLetter('F'));
        assertEquals(LogEntry.INFO, LogEntry.levelFromLetter('?'));
    }

    @Test
    public void sixArgumentConstructorHasNoFields() {
        LogEntry e = new LogEntry(0, 1, 1, LogEntry.INFO, "T", "m");
        assertTrue(e.fields().isEmpty());
    }

    @Test
    public void nullFieldsBecomeEmpty() {
        assertTrue(new LogEntry(0, 1, 1, LogEntry.INFO, "T", "m", null).fields().isEmpty());
    }

    @Test
    public void fieldsAreCopiedAndCannotBeChanged() {
        Map<String, String> source = new HashMap<>();
        source.put("a", "1");
        LogEntry e = new LogEntry(0, 1, 1, LogEntry.INFO, "T", "m", source);

        source.put("b", "2"); // later changes to the caller's map must not leak in
        assertEquals(1, e.fields().size());
        assertEquals("1", e.fields().get("a"));

        try {
            e.fields().put("x", "y");
            fail("fields must be read-only");
        } catch (UnsupportedOperationException expected) {
            // ok
        }
    }
}
