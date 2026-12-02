package org.codirex.trace.viewer.data;

import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Immutable filter state. An empty selection means "don't restrict on this dimension",
 * so selected chips are exactly the filters that are active.
 */
public final class LogFilter {

    public static final LogFilter NONE = new LogFilter(0, Collections.emptySet(), "", false);

    public final int levelMask;
    public final Set<String> packages;
    public final String query;
    /** Only lines that belong to a crash or an ANR. */
    public final boolean eventsOnly;

    private LogFilter(int levelMask, Set<String> packages, String query, boolean eventsOnly) {
        this.levelMask = levelMask;
        this.packages = packages;
        this.query = query;
        this.eventsOnly = eventsOnly;
    }

    /** Level / app / event chips are active (the search text is not counted). */
    public boolean hasSheetFilters() {
        return levelMask != 0 || !packages.isEmpty() || eventsOnly;
    }

    public boolean isActive() {
        return hasSheetFilters() || !query.isEmpty();
    }

    public boolean isLevelSelected(int level) {
        return (levelMask & (1 << level)) != 0;
    }

    public LogFilter withLevel(int level, boolean on) {
        int mask = on ? levelMask | (1 << level) : levelMask & ~(1 << level);
        return new LogFilter(mask, packages, query, eventsOnly);
    }

    /** Drops every level and event selection (the "All" chip) but keeps apps and the search text. */
    public LogFilter withoutLevels() {
        return new LogFilter(0, packages, query, false);
    }

    public LogFilter withEventsOnly(boolean on) {
        return new LogFilter(levelMask, packages, query, on);
    }

    public LogFilter withPackage(String pkg, boolean on) {
        Set<String> next = new HashSet<>(packages);
        if (on) next.add(pkg); else next.remove(pkg);
        return new LogFilter(levelMask, Collections.unmodifiableSet(next), query, eventsOnly);
    }

    public LogFilter withQuery(String text) {
        String q = text == null ? "" : text.trim().toLowerCase(Locale.ROOT);
        return new LogFilter(levelMask, packages, q, eventsOnly);
    }

    public LogFilter withoutSheetFilters() {
        return new LogFilter(0, Collections.emptySet(), query, false);
    }

    public boolean matches(LogItem item) {
        if (eventsOnly && item.event == LogItem.EVENT_NONE) return false;
        if (levelMask != 0 && (levelMask & (1 << item.entry.level())) == 0) return false;
        if (!packages.isEmpty() && !packages.contains(item.packageName)) return false;
        return query.isEmpty() || item.searchText().contains(query);
    }
}
