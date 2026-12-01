package org.codirex.trace.viewer.ui.util;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton;

import org.codirex.trace.viewer.ui.adapter.LogAdapter;

/**
 * Live-tail behaviour for a log list:
 * <ul>
 *   <li>new logs keep the list pinned to the bottom (auto-scroll on);</li>
 *   <li>scrolling up turns auto-scroll off and shows the "jump to latest" button;</li>
 *   <li>scrolling by hand back to the very bottom turns it on again (button optional);</li>
 *   <li>tapping the button jumps to the bottom and turns it on.</li>
 * </ul>
 */
public final class AutoScrollController {

    private final RecyclerView recycler;
    private final LogAdapter adapter;
    @Nullable private final ExtendedFloatingActionButton fab;
    private boolean autoScroll = true;

    public AutoScrollController(@NonNull RecyclerView recycler, @NonNull LogAdapter adapter,
                                @Nullable ExtendedFloatingActionButton fab) {
        this.recycler = recycler;
        this.adapter = adapter;
        this.fab = fab;

        recycler.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView rv, int dx, int dy) {
                // Programmatic jumps happen while idle; only user drags/flings count.
                if (rv.getScrollState() == RecyclerView.SCROLL_STATE_IDLE) return;
                if (dy < 0) {
                    setAutoScroll(false);
                } else if (dy > 0 && !rv.canScrollVertically(1)) {
                    setAutoScroll(true);
                }
            }

            @Override
            public void onScrollStateChanged(@NonNull RecyclerView rv, int newState) {
                if (newState == RecyclerView.SCROLL_STATE_IDLE && !autoScroll && !rv.canScrollVertically(1)) {
                    setAutoScroll(true);
                }
            }
        });

        if (fab != null) {
            fab.setOnClickListener(v -> jumpToBottom());
            fab.hide();
        }
    }

    /** Call after the adapter has been synced with new data. */
    public void onDataChanged(boolean listWasReset) {
        if (listWasReset) setAutoScroll(true);
        if (autoScroll) scrollToBottom();
    }

    public void jumpToBottom() {
        setAutoScroll(true);
        scrollToBottom();
    }

    private void scrollToBottom() {
        int last = adapter.getItemCount() - 1;
        if (last >= 0) recycler.scrollToPosition(last);
    }

    private void setAutoScroll(boolean enabled) {
        if (autoScroll == enabled) return;
        autoScroll = enabled;
        if (fab == null) return;
        if (enabled) fab.hide(); else fab.show();
    }
}
