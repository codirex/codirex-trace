package org.codirex.trace.viewer.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.codirex.trace.sdk.model.LogEntry;
import org.junit.Test;

import java.util.Collections;

public class LogFilterTest {

    private static LogItem item(int level, String tag, String message) {
        return new LogItem(1, "com.app", new LogEntry(0, 1, 1, level, tag, message));
    }

    private static LogItem item(String pkg, String tag, String message) {
        return new LogItem(1, pkg, new LogEntry(0, 1, 1, LogEntry.INFO, tag, message));
    }

    private static LogItem withFields(String message, String key, String value) {
        return new LogItem(1, "com.app", new LogEntry(0, 1, 1, LogEntry.INFO, "Cart", message,
                Collections.singletonMap(key, value)));
    }

    @Test
    public void anEmptyFilterMatchesEverything() {
        assertTrue(LogFilter.NONE.matches(item(LogEntry.DEBUG, "T", "m")));
        assertFalse(LogFilter.NONE.hasSheetFilters());
        assertFalse(LogFilter.NONE.isActive());
    }

    @Test
    public void levelsAreCombinedWithOr() {
        LogFilter f = LogFilter.NONE.withLevel(LogEntry.WARN, true).withLevel(LogEntry.ERROR, true);

        assertTrue(f.matches(item(LogEntry.WARN, "T", "m")));
        assertTrue(f.matches(item(LogEntry.ERROR, "T", "m")));
        assertFalse(f.matches(item(LogEntry.INFO, "T", "m")));
        assertFalse(f.withLevel(LogEntry.WARN, false).matches(item(LogEntry.WARN, "T", "m")));
    }

    @Test
    public void appsRestrictTheLines() {
        LogFilter f = LogFilter.NONE.withPackage("com.shop", true);

        assertTrue(f.matches(item("com.shop", "T", "m")));
        assertFalse(f.matches(item("com.notes", "T", "m")));
    }

    @Test
    public void onlyTheChosenTagsPassAndHiddenTagsNever() {
        LogFilter only = LogFilter.NONE.withTag("Net", true);
        assertTrue(only.matches(item(LogEntry.INFO, "Net", "m")));
        assertFalse(only.matches(item(LogEntry.INFO, "Db", "m")));

        LogFilter hidden = LogFilter.NONE.withHiddenTag("Choreographer", true);
        assertFalse(hidden.matches(item(LogEntry.INFO, "Choreographer", "m")));
        assertTrue(hidden.matches(item(LogEntry.INFO, "Net", "m")));
    }

    @Test
    public void hidingATagDropsItFromTheOnlyList_andOnlyThisTagUnhidesIt() {
        LogFilter f = LogFilter.NONE.withTag("A", true).withHiddenTag("A", true);
        assertTrue(f.tags.isEmpty());
        assertTrue(f.hiddenTags.contains("A"));

        LogFilter only = f.withOnlyTag("A");
        assertEquals(Collections.singleton("A"), only.tags);
        assertTrue(only.hiddenTags.isEmpty());
    }

    @Test
    public void plainSearchIgnoresCaseAndLooksAtTagAndMessage() {
        LogFilter f = LogFilter.NONE.withQuery("  TIMEOUT ");

        assertTrue(f.matches(item(LogEntry.ERROR, "Net", "Socket timeout after 5s")));
        assertTrue(f.matches(item(LogEntry.ERROR, "TimeoutWatcher", "fired")));
        assertFalse(f.matches(item(LogEntry.ERROR, "Net", "connected")));
    }

    @Test
    public void searchAlsoCoversStructuredFields() {
        LogItem line = withFields("Item added", "sku", "ABC-123");

        assertTrue(LogFilter.NONE.withQuery("abc-123").matches(line));
        assertTrue(LogFilter.NONE.withRegex(true).withQuery("sku=ABC-\\d+").matches(line));
        assertFalse(LogFilter.NONE.withQuery("zzz").matches(line));
    }

    @Test
    public void regexSearchIsCaseInsensitiveUnlessToldOtherwise() {
        LogFilter f = LogFilter.NONE.withRegex(true).withQuery("err(or)?\\s+\\d+");
        assertTrue(f.matches(item(LogEntry.ERROR, "T", "ERROR 42 happened")));
        assertFalse(f.matches(item(LogEntry.ERROR, "T", "all fine")));

        LogFilter strict = LogFilter.NONE.withRegex(true).withQuery("(?-i)ERR");
        assertTrue(strict.matches(item(LogEntry.ERROR, "T", "ERR happened")));
        assertFalse(strict.matches(item(LogEntry.ERROR, "T", "error happened")));
    }

    @Test
    public void anInvalidRegexIsFlaggedAndIgnored() {
        LogFilter f = LogFilter.NONE.withRegex(true).withQuery("(");

        assertTrue(f.regexInvalid);
        assertTrue("nothing is hidden while the pattern is incomplete", f.matches(item(LogEntry.INFO, "T", "m")));
        assertFalse(f.withQuery("ok").regexInvalid);
    }

    @Test
    public void switchingRegexOffReadsTheSameTextAsPlain() {
        LogFilter f = LogFilter.NONE.withRegex(true).withQuery("a.c").withRegex(false);

        assertTrue(f.matches(item(LogEntry.INFO, "T", "a.c")));
        assertFalse(f.matches(item(LogEntry.INFO, "T", "abc")));
    }

    @Test
    public void crashAndAnrLinesCanBeShownAlone() {
        LogItem crash = item(LogEntry.ERROR, "AndroidRuntime", "FATAL EXCEPTION: main");
        LogItem plain = item(LogEntry.ERROR, "Net", "timeout");
        LogFilter f = LogFilter.NONE.withEventsOnly(true);

        assertTrue(f.matches(crash));
        assertFalse(f.matches(plain));
    }

    @Test
    public void theAllChipClearsLevelsAndEventsButNotTheRest() {
        LogFilter f = LogFilter.NONE.withLevel(LogEntry.WARN, true).withEventsOnly(true)
                .withTag("Net", true).withPackage("com.shop", true).withQuery("x");

        LogFilter all = f.withoutLevels();

        assertEquals(0, all.levelMask);
        assertFalse(all.eventsOnly);
        assertTrue(all.tags.contains("Net"));
        assertTrue(all.packages.contains("com.shop"));
        assertEquals("x", all.query);
    }

    @Test
    public void resetClearsTheSheetFiltersButKeepsTheSearch() {
        LogFilter f = LogFilter.NONE.withLevel(LogEntry.WARN, true).withTag("Net", true)
                .withHiddenTag("Db", true).withEventsOnly(true).withRegex(true).withQuery("x");
        assertTrue(f.hasSheetFilters());

        LogFilter reset = f.withoutSheetFilters();

        assertFalse(reset.hasSheetFilters());
        assertEquals("x", reset.query);
        assertTrue(reset.regex);
        assertTrue(reset.isActive());
    }

    @Test
    public void hiddenTagsCountAsAnActiveFilter() {
        assertTrue(LogFilter.NONE.withHiddenTag("Db", true).hasSheetFilters());
    }

    @Test
    public void aSavedFilterComesBackAsItWas() {
        LogFilter f = LogFilter.NONE.withLevel(LogEntry.WARN, true).withPackage("com.shop", true)
                .withTag("Net", true).withHiddenTag("Db", true).withEventsOnly(true)
                .withRegex(true).withQuery("err.*");

        LogFilter back = LogFilter.fromJson(f.toJson());

        assertEquals(f.levelMask, back.levelMask);
        assertEquals(f.packages, back.packages);
        assertEquals(f.tags, back.tags);
        assertEquals(f.hiddenTags, back.hiddenTags);
        assertEquals(f.query, back.query);
        assertEquals(f.regex, back.regex);
        assertEquals(f.eventsOnly, back.eventsOnly);
        assertFalse(back.regexInvalid);
    }
}
