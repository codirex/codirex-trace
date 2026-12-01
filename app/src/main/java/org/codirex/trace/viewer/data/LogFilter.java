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

    public static final LogFilter NONE = new LogFilter(0, Collections.emptySet(), "");

    public final int levelMask;
    public final Set<String> packages;
    public final String query;

    private LogFilter(int levelMask, Set<String> packages, String query) {
        this.levelMask = levelMask;
        this.packages = packages;
        this.query = query;
    }

    /** Level / app chips are active (the search text is not counted). */
    public boolean hasSheetFilters() {
        return levelMask != 0 || !packages.isEmpty();
    }

    public boolean isActive() {
        return hasSheetFilters() || !query.isEmpty();
    }

    public boolean isLevelSelected(int level) {
        return (levelMask & (1 << level)) != 0;
    }

    public LogFilter withLevel(int level, boolean on) {
        int mask = on ? levelMask | (1 << level) : levelMask & ~(1 << level);
        return new LogFilter(mask, packages, query);
    }

    /** Drops every level selection (the "All" chip) but keeps apps and the search text. */
    public LogFilter withoutLevels() {
        return new LogFilter(0, packages, query);
    }

    public LogFilter withPackage(String pkg, boolean on) {
        Set<String> next = new HashSet<>(packages);
        if (on) next.add(pkg); else next.remove(pkg);
        return new LogFilter(levelMask, Collections.unmodifiableSet(next), query);
    }

    public LogFilter withQuery(String text) {
        String q = text == null ? "" : text.trim().toLowerCase(Locale.ROOT);
        return new LogFilter(levelMask, packages, q);
    }

    public LogFilter withoutSheetFilters() {
        return new LogFilter(0, Collections.emptySet(), query);
    }

    public boolean matches(LogItem item) {
        if (levelMask != 0 && (levelMask & (1 << item.entry.level())) == 0) return false;
        if (!packages.isEmpty() && !packages.contains(item.packageName)) return false;
        return query.isEmpty() || item.searchText().contains(query);
    }
}
