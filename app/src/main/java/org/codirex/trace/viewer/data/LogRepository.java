package org.codirex.trace.viewer.data;

import android.os.Handler;
import android.os.Looper;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import org.codirex.trace.sdk.model.LogEntry;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * In-memory store of every received log. Socket threads call {@link #post}; everything else
 * happens on the main thread. Incoming lines are batched (~100 ms) so a log flood doesn't flood the UI.
 */
public final class LogRepository {

    public interface Listener {
        void onLogsAdded(List<LogItem> batch);
        void onLogsCleared();
    }

    /** Index of the number of crash / ANR lines in the array published by {@link #levelCounts()}. */
    public static final int COUNT_EVENTS = 1;
    /** Index of the overall count in the array published by {@link #levelCounts()}. */
    public static final int COUNT_TOTAL = 8;
    private static final int COUNT_SLOTS = 9;

    private static final int MAX_STORED = 50_000;
    private static final int TRIM_CHUNK = 5_000;
    private static final int BATCH_DELAY_MS = 100;
    private static final int MAX_PER_DRAIN = 5_000;

    private static final LogRepository INSTANCE = new LogRepository();

    public static LogRepository get() {
        return INSTANCE;
    }

    private static final class Pending {
        final String packageName;
        final LogEntry entry;

        Pending(String packageName, LogEntry entry) {
            this.packageName = packageName;
            this.entry = entry;
        }
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ConcurrentLinkedQueue<Pending> pending = new ConcurrentLinkedQueue<>();
    private final AtomicBoolean drainScheduled = new AtomicBoolean();
    private final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();
    private final ArrayList<LogItem> all = new ArrayList<>(); // main thread only
    private final int[] levelCounts = new int[8];              // main thread only: levels by priority, events at 1
    private long nextId = 1;                                   // main thread only

    private final TreeSet<String> knownPackages = new TreeSet<>();
    private final MutableLiveData<List<String>> packages = new MutableLiveData<>(Collections.emptyList());
    private final MutableLiveData<Integer> connected = new MutableLiveData<>(0);
    private final MutableLiveData<String> serverError = new MutableLiveData<>(null);
    private final MutableLiveData<int[]> counts = new MutableLiveData<>(new int[COUNT_SLOTS]);

    private final Runnable drain = this::drainPending;

    private LogRepository() {}

    // ---- any thread ----

    public void post(String packageName, LogEntry entry) {
        pending.add(new Pending(packageName, entry));
        if (drainScheduled.compareAndSet(false, true)) main.postDelayed(drain, BATCH_DELAY_MS);
    }

    public void registerPackage(String packageName) {
        synchronized (knownPackages) {
            if (knownPackages.add(packageName)) packages.postValue(new ArrayList<>(knownPackages));
        }
    }

    public void setConnectedCount(int count) {
        connected.postValue(count);
    }

    public void setServerError(String message) {
        serverError.postValue(message);
    }

    public LiveData<List<String>> packages() { return packages; }
    public LiveData<Integer> connectedCount() { return connected; }
    public LiveData<String> serverError() { return serverError; }

    /**
     * How many stored logs there are per level (indexed by android.util.Log priority), how many
     * belong to crashes / ANRs (at {@link #COUNT_EVENTS}) and in total (at {@link #COUNT_TOTAL}).
     * A fresh array is published on every change.
     */
    public LiveData<int[]> levelCounts() { return counts; }

    // ---- main thread ----

    public void addListener(Listener l) { listeners.add(l); }
    public void removeListener(Listener l) { listeners.remove(l); }

    public int size() { return all.size(); }

    public List<LogItem> snapshot() { return new ArrayList<>(all); }

    /** Items with an id greater than {@code id} (ids are ascending, so this is a binary search). */
    public List<LogItem> after(long id) {
        int lo = 0, hi = all.size();
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (all.get(mid).id <= id) lo = mid + 1; else hi = mid;
        }
        return new ArrayList<>(all.subList(lo, all.size()));
    }

    public void clear() {
        pending.clear();
        all.clear();
        Arrays.fill(levelCounts, 0);
        publishCounts();
        for (Listener l : listeners) l.onLogsCleared();
    }

    private void drainPending() {
        drainScheduled.set(false);
        ArrayList<LogItem> batch = new ArrayList<>();
        Pending p;
        while (batch.size() < MAX_PER_DRAIN && (p = pending.poll()) != null) {
            batch.add(new LogItem(nextId++, p.packageName, p.entry));
        }
        if (!pending.isEmpty() && drainScheduled.compareAndSet(false, true)) {
            main.postDelayed(drain, BATCH_DELAY_MS);
        }
        if (batch.isEmpty()) return;

        all.addAll(batch);
        for (LogItem item : batch) count(item, 1);
        if (all.size() > MAX_STORED + TRIM_CHUNK) {
            for (int i = 0; i < TRIM_CHUNK; i++) count(all.get(i), -1);
            all.subList(0, TRIM_CHUNK).clear();
        }
        publishCounts();
        for (Listener l : listeners) l.onLogsAdded(batch);
    }

    private void count(LogItem item, int delta) {
        int level = item.entry.level();
        if (level >= LogEntry.VERBOSE && level < levelCounts.length) levelCounts[level] += delta;
        if (item.event != LogItem.EVENT_NONE) levelCounts[COUNT_EVENTS] += delta;
    }

    private void publishCounts() {
        int[] out = Arrays.copyOf(levelCounts, COUNT_SLOTS);
        out[COUNT_TOTAL] = all.size();
        counts.setValue(out);
    }
}
