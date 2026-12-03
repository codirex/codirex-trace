package org.codirex.trace.viewer.data;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * Immutable filter state. An empty selection means "don't restrict on this dimension",
 * so selected chips are exactly the filters that are active.
 */
public final class LogFilter {

    public static final LogFilter NONE = new LogFilter(0, Collections.emptySet(), Collections.emptySet(),
            Collections.emptySet(), "", false, false, null, false);

    public final int levelMask;
    public final Set<String> packages;
    /** Only these tags (empty: every tag). */
    public final Set<String> tags;
    /** Never these tags. */
    public final Set<String> hiddenTags;
    /** The search text as typed (trimmed). */
    public final String query;
    /** The query is a regular expression (case-insensitive unless it says otherwise). */
    public final boolean regex;
    /** The regex mode is on but the query is not a valid pattern; it is ignored until it is. */
    public final boolean regexInvalid;
    /** Only lines that belong to a crash or an ANR. */
    public final boolean eventsOnly;

    private final String queryLower;
    private final Pattern pattern; // set only for a non-empty, valid regex

    private LogFilter(int levelMask, Set<String> packages, Set<String> tags, Set<String> hiddenTags,
                      String query, boolean regex, boolean eventsOnly, Pattern pattern, boolean regexInvalid) {
        this.levelMask = levelMask;
        this.packages = packages;
        this.tags = tags;
        this.hiddenTags = hiddenTags;
        this.query = query;
        this.regex = regex;
        this.eventsOnly = eventsOnly;
        this.pattern = pattern;
        this.regexInvalid = regexInvalid;
        this.queryLower = query.toLowerCase(Locale.ROOT);
    }

    /** Level / app / tag / event chips are active (the search text is not counted). */
    public boolean hasSheetFilters() {
        return levelMask != 0 || !packages.isEmpty() || !tags.isEmpty() || !hiddenTags.isEmpty() || eventsOnly;
    }

    public boolean isActive() {
        return hasSheetFilters() || !query.isEmpty();
    }

    public boolean isLevelSelected(int level) {
        return (levelMask & (1 << level)) != 0;
    }

    private LogFilter copy(int levelMask, Set<String> packages, Set<String> tags, Set<String> hiddenTags, boolean eventsOnly) {
        return new LogFilter(levelMask, packages, tags, hiddenTags, query, regex, eventsOnly, pattern, regexInvalid);
    }

    public LogFilter withLevel(int level, boolean on) {
        int mask = on ? levelMask | (1 << level) : levelMask & ~(1 << level);
        return copy(mask, packages, tags, hiddenTags, eventsOnly);
    }

    /** Drops every level and event selection (the "All" chip) but keeps apps, tags and the search text. */
    public LogFilter withoutLevels() {
        return copy(0, packages, tags, hiddenTags, false);
    }

    public LogFilter withEventsOnly(boolean on) {
        return copy(levelMask, packages, tags, hiddenTags, on);
    }

    public LogFilter withPackage(String pkg, boolean on) {
        return copy(levelMask, with(packages, pkg, on), tags, hiddenTags, eventsOnly);
    }

    public LogFilter withTag(String tag, boolean on) {
        return copy(levelMask, packages, with(tags, tag, on), hiddenTags, eventsOnly);
    }

    /** Show this tag and nothing else. */
    public LogFilter withOnlyTag(String tag) {
        return copy(levelMask, packages, with(Collections.emptySet(), tag, true), with(hiddenTags, tag, false), eventsOnly);
    }

    public LogFilter withHiddenTag(String tag, boolean on) {
        Set<String> nextTags = on ? with(tags, tag, false) : tags;
        return copy(levelMask, packages, nextTags, with(hiddenTags, tag, on), eventsOnly);
    }

    public LogFilter withHiddenTags(Set<String> hidden) {
        return copy(levelMask, packages, tags, Collections.unmodifiableSet(new LinkedHashSet<>(hidden)), eventsOnly);
    }

    public LogFilter withQuery(String text) {
        return withQueryAndMode(text == null ? "" : text.trim(), regex);
    }

    public LogFilter withRegex(boolean on) {
        return withQueryAndMode(query, on);
    }

    private LogFilter withQueryAndMode(String q, boolean rx) {
        Pattern p = null;
        boolean invalid = false;
        if (rx && !q.isEmpty()) {
            try {
                p = Pattern.compile(q, Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
            } catch (PatternSyntaxException e) {
                invalid = true;
            }
        }
        return new LogFilter(levelMask, packages, tags, hiddenTags, q, rx, eventsOnly, p, invalid);
    }

    /** Clears levels, apps, tags, hidden tags and events; the search text and its mode stay. */
    public LogFilter withoutSheetFilters() {
        return copy(0, Collections.emptySet(), Collections.emptySet(), Collections.emptySet(), false);
    }

    public boolean matches(LogItem item) {
        if (eventsOnly && item.event == LogItem.EVENT_NONE) return false;
        if (levelMask != 0 && (levelMask & (1 << item.entry.level())) == 0) return false;
        if (!packages.isEmpty() && !packages.contains(item.packageName)) return false;
        String tag = item.entry.tag();
        if (!tags.isEmpty() && !tags.contains(tag)) return false;
        if (!hiddenTags.isEmpty() && hiddenTags.contains(tag)) return false;
        return matchesQuery(item);
    }

    private boolean matchesQuery(LogItem item) {
        if (query.isEmpty()) return true;
        if (regex) {
            if (pattern == null) return true; // not a valid pattern (yet): don't hide everything while typing
            return pattern.matcher(item.entry.tag()).find()
                    || pattern.matcher(item.entry.message()).find()
                    || (!item.entry.fields().isEmpty() && pattern.matcher(item.fieldsText()).find());
        }
        return item.searchText().contains(queryLower);
    }

    // ---- saved filters ----

    public JSONObject toJson() {
        try {
            return new JSONObject()
                    .put("levels", levelMask)
                    .put("packages", new JSONArray(packages))
                    .put("tags", new JSONArray(tags))
                    .put("hidden", new JSONArray(hiddenTags))
                    .put("query", query)
                    .put("regex", regex)
                    .put("events", eventsOnly);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    public static LogFilter fromJson(JSONObject json) {
        LogFilter base = new LogFilter(json.optInt("levels"), strings(json.optJSONArray("packages")),
                strings(json.optJSONArray("tags")), strings(json.optJSONArray("hidden")), "", false,
                json.optBoolean("events"), null, false);
        return base.withQueryAndMode(json.optString("query", ""), json.optBoolean("regex"));
    }

    private static Set<String> strings(JSONArray array) {
        if (array == null) return Collections.emptySet();
        Set<String> out = new LinkedHashSet<>();
        for (int i = 0; i < array.length(); i++) out.add(array.optString(i));
        return Collections.unmodifiableSet(out);
    }

    private static Set<String> with(Set<String> base, String value, boolean on) {
        Set<String> next = new LinkedHashSet<>(base);
        if (on) next.add(value); else next.remove(value);
        return Collections.unmodifiableSet(next);
    }
}
