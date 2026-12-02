package org.codirex.trace.viewer.store;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;

import org.codirex.trace.viewer.data.LogFilter;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Filter settings that outlive the process: the hidden tags and the named (saved) filters. Main thread only. */
public final class FilterPrefs {

    /** A filter the user saved under a name. */
    public static final class SavedFilter {
        public final String name;
        public final LogFilter filter;

        SavedFilter(String name, LogFilter filter) {
            this.name = name;
            this.filter = filter;
        }
    }

    private static final String PREFS = "trace_filters";
    private static final String KEY_HIDDEN = "hidden_tags";
    private static final String KEY_SAVED = "saved_filters";

    private static FilterPrefs instance;

    /** Call once from Application.onCreate. */
    public static synchronized void init(@NonNull Context context) {
        if (instance == null) instance = new FilterPrefs(context.getApplicationContext());
    }

    public static synchronized FilterPrefs get() {
        return instance;
    }

    private final SharedPreferences prefs;

    private FilterPrefs(Context context) {
        prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    // ---- hidden tags ----

    @NonNull
    public Set<String> hiddenTags() {
        // getStringSet's result must not be modified, so hand out a copy
        return new HashSet<>(prefs.getStringSet(KEY_HIDDEN, new HashSet<>()));
    }

    public void setHiddenTags(@NonNull Set<String> tags) {
        prefs.edit().putStringSet(KEY_HIDDEN, new HashSet<>(tags)).apply();
    }

    // ---- saved filters ----

    @NonNull
    public List<SavedFilter> savedFilters() {
        List<SavedFilter> out = new ArrayList<>();
        try {
            JSONArray array = new JSONArray(prefs.getString(KEY_SAVED, "[]"));
            for (int i = 0; i < array.length(); i++) {
                JSONObject o = array.getJSONObject(i);
                out.add(new SavedFilter(o.getString("name"), LogFilter.fromJson(o.getJSONObject("filter"))));
            }
        } catch (JSONException ignored) {
            // unreadable: show what was parsed
        }
        return out;
    }

    /** Saves {@code filter} under {@code name}, replacing a saved filter with the same name. */
    public void saveFilter(@NonNull String name, @NonNull LogFilter filter) {
        List<SavedFilter> all = savedFilters();
        List<SavedFilter> next = new ArrayList<>();
        for (SavedFilter s : all) if (!s.name.equals(name)) next.add(s);
        next.add(new SavedFilter(name, filter));
        write(next);
    }

    public void deleteFilter(@NonNull String name) {
        List<SavedFilter> next = new ArrayList<>();
        for (SavedFilter s : savedFilters()) if (!s.name.equals(name)) next.add(s);
        write(next);
    }

    private void write(List<SavedFilter> filters) {
        JSONArray array = new JSONArray();
        try {
            for (SavedFilter s : filters) {
                array.put(new JSONObject().put("name", s.name).put("filter", s.filter.toJson()));
            }
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        prefs.edit().putString(KEY_SAVED, array.toString()).apply();
    }
}
