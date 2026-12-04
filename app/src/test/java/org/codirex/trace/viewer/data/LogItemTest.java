package org.codirex.trace.viewer.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.codirex.trace.sdk.model.LogEntry;
import org.junit.Test;

import java.util.LinkedHashMap;
import java.util.Map;

public class LogItemTest {

    private static LogItem item(int level, String tag, String message) {
        return new LogItem(1, "com.app", new LogEntry(0, 1, 1, level, tag, message));
    }

    @Test
    public void everyLineOfACrashTraceIsACrashEvent() {
        assertEquals(LogItem.EVENT_CRASH, item(LogEntry.ERROR, "AndroidRuntime", "FATAL EXCEPTION: main").event);
        assertEquals(LogItem.EVENT_CRASH, item(LogEntry.ERROR, "AndroidRuntime", "\tat com.app.Foo.bar(Foo.java:1)").event);
    }

    @Test
    public void quietAndroidRuntimeLinesAreNotCrashes() {
        assertEquals(LogItem.EVENT_NONE, item(LogEntry.DEBUG, "AndroidRuntime", "Shutting down VM").event);
    }

    @Test
    public void nativeCrashesAreCrashEvents() {
        assertEquals(LogItem.EVENT_CRASH, item(LogEntry.ERROR, "libc", "Fatal signal 11 (SIGSEGV), code 1").event);
        assertEquals(LogItem.EVENT_NONE, item(LogEntry.ERROR, "libc", "something else").event);
    }

    @Test
    public void anrsComeFromTheWatchdogOrTheSystemMessage() {
        assertEquals(LogItem.EVENT_ANR, item(LogEntry.ERROR, "TraceANR", "Main thread not responding for at least 5003 ms").event);
        assertEquals(LogItem.EVENT_ANR, item(LogEntry.ERROR, "ActivityManager", "ANR in com.app (com.app/.Main)").event);
    }

    @Test
    public void ordinaryLinesAreNotEvents() {
        assertEquals(LogItem.EVENT_NONE, item(LogEntry.ERROR, "Net", "timeout").event);
        assertEquals(LogItem.EVENT_NONE, item(LogEntry.INFO, "Main", "started").event);
    }

    @Test
    public void fieldsReadAsKeyEqualsValue() {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("sku", "A1");
        fields.put("qty", "2");
        LogItem line = new LogItem(1, "com.app", new LogEntry(0, 1, 1, LogEntry.INFO, "Cart", "Item added", fields));

        assertEquals("sku=A1, qty=2", line.fieldsText());
        assertEquals("", item(LogEntry.INFO, "T", "m").fieldsText());
    }

    @Test
    public void searchTextIsLowerCaseAndIncludesTagMessageAndFields() {
        LogItem line = new LogItem(1, "com.app", new LogEntry(0, 1, 1, LogEntry.INFO, "Cart", "Item Added",
                java.util.Collections.singletonMap("SKU", "A1")));

        String text = line.searchText();

        assertTrue(text.contains("cart"));
        assertTrue(text.contains("item added"));
        assertTrue(text.contains("sku=a1"));
        assertEquals(text, text.toLowerCase(java.util.Locale.ROOT));
    }
}
