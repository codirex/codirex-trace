package org.codirex.trace.viewer.vm;

import android.os.Handler;
import android.os.Looper;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import org.codirex.trace.viewer.data.LogFilter;
import org.codirex.trace.viewer.data.LogItem;
import org.codirex.trace.viewer.data.LogRepository;
import org.codirex.trace.viewer.store.FilterPrefs;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Owns the filter and the filtered ("visible") list that adapters read from directly.
 * Adapters learn about changes through {@link #getChanges()} + {@link #getResetVersion()}:
 * same reset version means "only appended", a new one means "start over".
 *
 * <p>Pausing freezes that list: logs keep being stored by the repository, but nothing newer than
 * the moment of the pause is shown until {@link #setPaused} is called with false.
 *
 * <p>Hidden tags are a standing preference: they are restored when the app starts and saved
 * whenever they change.
 */
public class LogsViewModel extends ViewModel implements LogRepository.Listener {

    private static final int MAX_VISIBLE = 50_000;
    private static final int TRIM_CHUNK = 5_000;
    private static final long QUERY_DEBOUNCE_MS = 150;

    private final LogRepository repo = LogRepository.get();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();

    private final ArrayList<LogItem> visible = new ArrayList<>();
    private final MutableLiveData<LogFilter> filterLive = new MutableLiveData<>(LogFilter.NONE);
    private final MutableLiveData<Integer> changes = new MutableLiveData<>(0);
    private final MutableLiveData<Boolean> pausedLive = new MutableLiveData<>(false);
    private final MutableLiveData<Integer> pendingLive = new MutableLiveData<>(0);
    private final Runnable recomputeRunnable = this::recompute;

    private LogFilter filter = LogFilter.NONE;
    private int resetVersion;
    private int changeCounter;
    private int generation;
    private boolean recomputing;

    private boolean paused;
    private long pausedUpToId;   // newest log id that may be shown while paused
    private long lastKnownId;    // newest log id the repository has handed out
    private int pendingWhilePaused; // matching logs that arrived since the pause

    public LogsViewModel() {
        FilterPrefs prefs = FilterPrefs.get();
        if (prefs != null) {
            filter = LogFilter.NONE.withHiddenTags(prefs.hiddenTags());
            filterLive.setValue(filter);
        }
        repo.addListener(this);
        recompute();
    }

    // ---- state for the UI ----

    public List<LogItem> getVisible() { return visible; }
    public int getResetVersion() { return resetVersion; }
    public LiveData<Integer> getChanges() { return changes; }
    public LiveData<LogFilter> getFilter() { return filterLive; }
    public LogFilter getFilterValue() { return filter; }
    public LiveData<List<String>> getPackages() { return repo.packages(); }
    /** The most frequent tags of the live logs. */
    public LiveData<List<String>> getTags() { return repo.tags(); }
    public int getTotalCount() { return repo.size(); }

    public boolean isPaused() { return paused; }
    public LiveData<Boolean> getPaused() { return pausedLive; }
    /** Logs matching the current filter that arrived while paused (0 when not paused). */
    public LiveData<Integer> getPending() { return pendingLive; }

    // ---- pause / resume ----

    public void setPaused(boolean on) {
        if (paused == on) return;
        paused = on;
        pendingWhilePaused = 0;
        pendingLive.setValue(0);
        pausedLive.setValue(on);
        if (on) {
            pausedUpToId = lastKnownId;
        } else {
            main.removeCallbacks(recomputeRunnable);
            recompute(); // catch up with everything that arrived meanwhile
        }
    }

    // ---- filter changes (applied instantly, no "apply" step) ----

    public void setQuery(String text) {
        LogFilter next = filter.withQuery(text);
        if (next.query.equals(filter.query)) return;
        filter = next;
        filterLive.setValue(next);
        main.removeCallbacks(recomputeRunnable);
        main.postDelayed(recomputeRunnable, QUERY_DEBOUNCE_MS);
    }

    /** Treats the search text as a regular expression (or as plain text again). */
    public void setRegex(boolean on) { apply(filter.withRegex(on)); }

    public void setLevel(int level, boolean on) { apply(filter.withLevel(level, on)); }

    /** Clears every level and event selection in one pass (the "All" chip). */
    public void clearLevels() { apply(filter.withoutLevels()); }

    /** Shows only the lines that belong to a crash or an ANR. */
    public void setEventsOnly(boolean on) { apply(filter.withEventsOnly(on)); }

    public void setPackage(String packageName, boolean on) { apply(filter.withPackage(packageName, on)); }

    public void setTag(String tag, boolean on) { apply(filter.withTag(tag, on)); }

    /** Shows this tag and nothing else. */
    public void showOnlyTag(String tag) { apply(filter.withOnlyTag(tag)); }

    public void setHiddenTag(String tag, boolean hidden) { apply(filter.withHiddenTag(tag, hidden)); }

    public void resetSheetFilters() { apply(filter.withoutSheetFilters()); }

    /** Replaces the whole filter, e.g. with a saved one. */
    public void applyFilter(LogFilter next) { apply(next); }

    private void apply(LogFilter next) {
        boolean hiddenChanged = !next.hiddenTags.equals(filter.hiddenTags);
        filter = next;
        filterLive.setValue(next);
        if (hiddenChanged) {
            FilterPrefs prefs = FilterPrefs.get();
            if (prefs != null) prefs.setHiddenTags(next.hiddenTags);
        }
        main.removeCallbacks(recomputeRunnable);
        recompute();
    }

    // ---- repository callbacks (main thread) ----

    @Override
    public void onLogsAdded(List<LogItem> batch) {
        if (!batch.isEmpty()) lastKnownId = batch.get(batch.size() - 1).id;

        if (paused) { // keep the list frozen, just tell the UI how much it is missing
            int n = 0;
            for (LogItem item : batch) if (filter.matches(item)) n++;
            if (n > 0) {
                pendingWhilePaused += n;
                pendingLive.setValue(pendingWhilePaused);
            }
            return;
        }
        if (recomputing) return; // the pending recompute picks these up via repo.after()

        ArrayList<LogItem> add = null;
        for (LogItem item : batch) {
            if (filter.matches(item)) {
                if (add == null) add = new ArrayList<>();
                add.add(item);
            }
        }
        if (add == null) return;

        visible.addAll(add);
        if (visible.size() > MAX_VISIBLE + TRIM_CHUNK) {
            visible.subList(0, TRIM_CHUNK).clear();
            resetVersion++;
        }
        notifyChanged();
    }

    @Override
    public void onLogsCleared() {
        generation++;           // drop any in-flight recompute
        recomputing = false;
        visible.clear();
        resetVersion++;
        pendingWhilePaused = 0;
        pendingLive.setValue(0);
        notifyChanged();
    }

    /** A saved session was opened or closed: the repository's list is a different one now. */
    @Override
    public void onLogsReplaced() {
        if (paused) { // a frozen list makes no sense for a list that was just swapped
            paused = false;
            pendingWhilePaused = 0;
            pendingLive.setValue(0);
            pausedLive.setValue(false);
        }
        main.removeCallbacks(recomputeRunnable);
        recompute();
    }

    // ---- recompute off the main thread ----

    private void recompute() {
        final int gen = ++generation;
        recomputing = true;
        final LogFilter f = filter;
        final long cutoff = paused ? pausedUpToId : Long.MAX_VALUE;
        final List<LogItem> snapshot = repo.snapshot();
        final long lastId = snapshot.isEmpty() ? 0 : snapshot.get(snapshot.size() - 1).id;
        if (lastId > lastKnownId) lastKnownId = lastId;

        worker.execute(() -> {
            ArrayList<LogItem> out = new ArrayList<>();
            for (LogItem item : snapshot) if (item.id <= cutoff && f.matches(item)) out.add(item);

            main.post(() -> {
                if (gen != generation) return; // superseded by a newer filter or a clear
                // Re-read the pause state: it may have been switched on while this ran.
                long limit = paused ? pausedUpToId : Long.MAX_VALUE;
                for (LogItem item : repo.after(lastId)) {
                    if (item.id <= limit && f.matches(item)) out.add(item);
                }
                if (out.size() > MAX_VISIBLE) out.subList(0, out.size() - MAX_VISIBLE).clear();

                visible.clear();
                visible.addAll(out);
                recomputing = false;
                resetVersion++;

                if (paused) { // the filter may have changed: recount what is waiting behind the pause
                    int waiting = 0;
                    for (LogItem item : repo.after(pausedUpToId)) if (f.matches(item)) waiting++;
                    pendingWhilePaused = waiting;
                    pendingLive.setValue(waiting);
                }
                notifyChanged();
            });
        });
    }

    private void notifyChanged() {
        changes.setValue(++changeCounter);
    }

    @Override
    protected void onCleared() {
        main.removeCallbacksAndMessages(null);
        repo.removeListener(this);
        worker.shutdownNow();
    }
}
