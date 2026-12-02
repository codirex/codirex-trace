package org.codirex.trace.viewer.data;

import android.os.Handler;
import android.os.Looper;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import org.codirex.trace.sdk.model.LogEntry;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * In-memory store of every received log. Socket threads call {@link #post}; everything else
 * happens on the main thread. Incoming lines are batched (~100 ms) so a log flood doesn't flood the UI.
 *
 * <p>While a saved session is open ("archive mode") the list shows that session instead; live logs
 * keep arriving (and keep being saved) and are put back when the archive is closed.
 */
public final class LogRepository {

    public interface Listener {
        void onLogsAdded(List<LogItem> batch);
        void onLogsCleared();

        /** The whole list was swapped (a saved session was opened or closed): start over from {@link #snapshot}. */
        default void onLogsReplaced() {}
    }

    /** Receives every batch of live logs, whether or not they are being shown (used to save history). */
    public interface Sink {
        void onBatch(List<LogItem> batch);
        void onClear();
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

    private static final int MAX_TAGS = 2_000;
    private static final int TOP_TAGS = 40;
    private static final long TAGS_PUBLISH_MS = 1_000;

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
    private final ArrayList<LogItem> all = new ArrayList<>();  // main thread only: what the list shows
    private final ArrayList<LogItem> held = new ArrayList<>(); // main thread only: live logs while an archive is open
    private final int[] levelCounts = new int[8];              // main thread only: levels by priority, events at 1
    private final HashMap<String, int[]> tagCounts = new HashMap<>(); // main thread only
    private final AtomicLong nextId = new AtomicLong(1);
    private volatile Sink sink;
    private boolean archive;                                   // main thread only
    private boolean tagsPublishScheduled;                      // main thread only

    private final TreeSet<String> knownPackages = new TreeSet<>();
    private final MutableLiveData<List<String>> packages = new MutableLiveData<>(Collections.emptyList());
    private final MutableLiveData<List<String>> tags = new MutableLiveData<>(Collections.emptyList());
    private final MutableLiveData<Integer> connected = new MutableLiveData<>(0);
    private final MutableLiveData<String> serverError = new MutableLiveData<>(null);
    private final MutableLiveData<int[]> counts = new MutableLiveData<>(new int[COUNT_SLOTS]);
    private final MutableLiveData<String> archiveInfo = new MutableLiveData<>(null);

    private final Runnable drain = this::drainPending;
    private final Runnable publishTags = this::publishTagsNow;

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

    /** Reserves {@code count} consecutive ids (returns the first), for items built off the main thread. */
    public long reserveIds(int count) {
        return nextId.getAndAdd(count);
    }

    public void setSink(Sink sink) {
        this.sink = sink;
    }

    public LiveData<List<String>> packages() { return packages; }
    public LiveData<Integer> connectedCount() { return connected; }
    public LiveData<String> serverError() { return serverError; }

    /** The most frequent tags of the live logs (up to {@value #TOP_TAGS}), most frequent first. */
    public LiveData<List<String>> tags() { return tags; }

    /**
     * How many shown logs there are per level (indexed by android.util.Log priority), how many
     * belong to crashes / ANRs (at {@link #COUNT_EVENTS}) and in total (at {@link #COUNT_TOTAL}).
     * A fresh array is published on every change.
     */
    public LiveData<int[]> levelCounts() { return counts; }

    /** Title of the saved session being shown, or null while showing live logs. */
    public LiveData<String> archiveInfo() { return archiveInfo; }

    // ---- main thread ----

    public void addListener(Listener l) { listeners.add(l); }
    public void removeListener(Listener l) { listeners.remove(l); }

    public int size() { return all.size(); }

    public boolean isArchive() { return archive; }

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

    /** Clears the live logs. Ignored while a saved session is open: that one is not ours to clear. */
    public void clear() {
        if (archive) return;
        pending.clear();
        all.clear();
        Arrays.fill(levelCounts, 0);
        publishCounts();
        tagCounts.clear();
        main.removeCallbacks(publishTags);
        tagsPublishScheduled = false;
        tags.setValue(Collections.emptyList());
        Sink s = sink;
        if (s != null) s.onClear();
        for (Listener l : listeners) l.onLogsCleared();
    }

    /** Shows a saved session instead of the live logs; live logs are kept aside until {@link #exitArchive}. */
    public void loadArchive(String title, List<LogItem> items) {
        if (!archive) {
            held.clear();
            held.addAll(all);
            archive = true;
        }
        all.clear();
        all.addAll(items);
        recount();
        archiveInfo.setValue(title);
        for (Listener l : listeners) l.onLogsReplaced();
    }

    /** Back to the live logs, including everything that arrived meanwhile. */
    public void exitArchive() {
        if (!archive) return;
        archive = false;
        all.clear();
        all.addAll(held);
        held.clear();
        recount();
        archiveInfo.setValue(null);
        for (Listener l : listeners) l.onLogsReplaced();
    }

    private void drainPending() {
        drainScheduled.set(false);
        ArrayList<LogItem> batch = new ArrayList<>();
        Pending p;
        while (batch.size() < MAX_PER_DRAIN && (p = pending.poll()) != null) {
            batch.add(new LogItem(nextId.getAndIncrement(), p.packageName, p.entry));
        }
        if (!pending.isEmpty() && drainScheduled.compareAndSet(false, true)) {
            main.postDelayed(drain, BATCH_DELAY_MS);
        }
        if (batch.isEmpty()) return;

        Sink s = sink;
        if (s != null) s.onBatch(batch); // saved even while an archive is on screen
        countTags(batch);

        if (archive) {
            held.addAll(batch);
            if (held.size() > MAX_STORED + TRIM_CHUNK) held.subList(0, TRIM_CHUNK).clear();
            return;
        }

        all.addAll(batch);
        for (LogItem item : batch) count(item, 1);
        if (all.size() > MAX_STORED + TRIM_CHUNK) {
            for (int i = 0; i < TRIM_CHUNK; i++) count(all.get(i), -1);
            all.subList(0, TRIM_CHUNK).clear();
        }
        publishCounts();
        for (Listener l : listeners) l.onLogsAdded(batch);
    }

    private void recount() {
        Arrays.fill(levelCounts, 0);
        for (LogItem item : all) count(item, 1);
        publishCounts();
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

    // ---- tags: counted per batch, published at most once a second ----

    private void countTags(List<LogItem> batch) {
        for (LogItem item : batch) {
            String tag = item.entry.tag();
            if (tag == null || tag.isEmpty()) continue;
            int[] c = tagCounts.get(tag);
            if (c != null) c[0]++;
            else if (tagCounts.size() < MAX_TAGS) tagCounts.put(tag, new int[]{1});
        }
        if (!tagsPublishScheduled) {
            tagsPublishScheduled = true;
            main.postDelayed(publishTags, TAGS_PUBLISH_MS);
        }
    }

    private void publishTagsNow() {
        tagsPublishScheduled = false;
        ArrayList<Map.Entry<String, int[]>> entries = new ArrayList<>(tagCounts.entrySet());
        Collections.sort(entries, (a, b) -> Integer.compare(b.getValue()[0], a.getValue()[0]));
        ArrayList<String> top = new ArrayList<>();
        for (int i = 0; i < entries.size() && i < TOP_TAGS; i++) top.add(entries.get(i).getKey());
        tags.setValue(top);
    }
}
