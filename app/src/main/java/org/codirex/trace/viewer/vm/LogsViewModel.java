package org.codirex.trace.viewer.vm;

import android.os.Handler;
import android.os.Looper;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import org.codirex.trace.viewer.data.LogFilter;
import org.codirex.trace.viewer.data.LogItem;
import org.codirex.trace.viewer.data.LogRepository;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Owns the filter and the filtered ("visible") list that adapters read from directly.
 * Adapters learn about changes through {@link #getChanges()} + {@link #getResetVersion()}:
 * same reset version means "only appended", a new one means "start over".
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
    private final Runnable recomputeRunnable = this::recompute;

    private LogFilter filter = LogFilter.NONE;
    private int resetVersion;
    private int changeCounter;
    private int generation;
    private boolean recomputing;

    public LogsViewModel() {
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
    public int getTotalCount() { return repo.size(); }

    // ---- filter changes (applied instantly, no "apply" step) ----

    public void setQuery(String text) {
        LogFilter next = filter.withQuery(text);
        if (next.query.equals(filter.query)) return;
        filter = next;
        filterLive.setValue(next);
        main.removeCallbacks(recomputeRunnable);
        main.postDelayed(recomputeRunnable, QUERY_DEBOUNCE_MS);
    }

    public void setLevel(int level, boolean on) { apply(filter.withLevel(level, on)); }

    /** Clears every level selection in one pass (the "All" chip). */
    public void clearLevels() { apply(filter.withoutLevels()); }

    public void setPackage(String packageName, boolean on) { apply(filter.withPackage(packageName, on)); }

    public void resetSheetFilters() { apply(filter.withoutSheetFilters()); }

    private void apply(LogFilter next) {
        filter = next;
        filterLive.setValue(next);
        main.removeCallbacks(recomputeRunnable);
        recompute();
    }

    // ---- repository callbacks (main thread) ----

    @Override
    public void onLogsAdded(List<LogItem> batch) {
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
        notifyChanged();
    }

    // ---- recompute off the main thread ----

    private void recompute() {
        final int gen = ++generation;
        recomputing = true;
        final LogFilter f = filter;
        final List<LogItem> snapshot = repo.snapshot();
        final long lastId = snapshot.isEmpty() ? 0 : snapshot.get(snapshot.size() - 1).id;

        worker.execute(() -> {
            ArrayList<LogItem> out = new ArrayList<>();
            for (LogItem item : snapshot) if (f.matches(item)) out.add(item);

            main.post(() -> {
                if (gen != generation) return; // superseded by a newer filter or a clear
                for (LogItem item : repo.after(lastId)) if (f.matches(item)) out.add(item);
                if (out.size() > MAX_VISIBLE) out.subList(0, out.size() - MAX_VISIBLE).clear();

                visible.clear();
                visible.addAll(out);
                recomputing = false;
                resetVersion++;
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
