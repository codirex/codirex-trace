package org.codirex.trace.viewer.ui.adapter;

import android.content.Context;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;
import androidx.core.view.ViewCompat;
import androidx.recyclerview.widget.RecyclerView;

import org.codirex.trace.sdk.model.LogEntry;
import org.codirex.trace.viewer.R;
import org.codirex.trace.viewer.data.LogItem;
import org.codirex.trace.viewer.databinding.ItemLogBinding;
import org.codirex.trace.viewer.ui.util.LevelStyle;
import org.codirex.trace.viewer.ui.util.MonoFont;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Reads straight from the ViewModel's list (no copies). It only ever reports what {@link #sync}
 * has told RecyclerView about, so mutating the list never desynchronises the view.
 */
public class LogAdapter extends RecyclerView.Adapter<LogAdapter.LogViewHolder> {

    public interface OnLogClickListener {
        void onLogClick(@NonNull LogItem item);
    }

    private static final SimpleDateFormat TIME = new SimpleDateFormat("HH:mm:ss.SSS", Locale.US); // main thread only

    private final List<LogItem> items;
    private final OnLogClickListener listener;
    private int shownCount;
    private int seenResetVersion = -1;

    public LogAdapter(@NonNull List<LogItem> items, @NonNull OnLogClickListener listener) {
        this.items = items;
        this.listener = listener;
        setHasStableIds(true);
    }

    /** @return true when the list was replaced (filter changed, cleared, trimmed) rather than appended to. */
    public boolean sync(int resetVersion) {
        int size = items.size();
        if (resetVersion != seenResetVersion || size < shownCount) {
            seenResetVersion = resetVersion;
            shownCount = size;
            notifyDataSetChanged();
            return true;
        }
        if (size > shownCount) {
            int start = shownCount;
            shownCount = size;
            notifyItemRangeInserted(start, size - start);
        }
        return false;
    }

    @NonNull
    @Override
    public LogViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ItemLogBinding vb = ItemLogBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false);
        return new LogViewHolder(vb, items, listener);
    }

    @Override
    public void onBindViewHolder(@NonNull LogViewHolder holder, int position) {
        holder.bind(items.get(position));
    }

    @Override
    public int getItemCount() {
        return Math.min(shownCount, items.size());
    }

    @Override
    public long getItemId(int position) {
        return items.get(position).id;
    }

    public static class LogViewHolder extends RecyclerView.ViewHolder {

        private final ItemLogBinding vb;

        public LogViewHolder(ItemLogBinding vb, List<LogItem> items, OnLogClickListener listener) {
            super(vb.getRoot());
            this.vb = vb;
            vb.getRoot().setOnClickListener(v -> {
                int pos = getBindingAdapterPosition();
                if (pos != RecyclerView.NO_POSITION && pos < items.size()) listener.onLogClick(items.get(pos));
            });
        }

        void bind(LogItem item) {
            LogEntry e = item.entry;
            Context ctx = vb.getRoot().getContext();
            int level = e.level();
            String time = TIME.format(new Date(e.timestampMillis()));
            vb.tvLevel.setText(String.valueOf(e.levelLetter()));
            vb.tvLevel.setTextColor(LevelStyle.fg(ctx, level));
            ViewCompat.setBackgroundTintList(vb.vLevelBg, LevelStyle.softTint(ctx, level));

            if (item.event != LogItem.EVENT_NONE) {
                // Crash and ANR lines get a stronger wash and a bar on the left edge.
                int accent = LevelStyle.fg(ctx, item.event == LogItem.EVENT_CRASH ? LogEntry.ERROR : LogEntry.WARN);
                vb.vEventBar.setBackgroundColor(accent);
                vb.vEventBar.setVisibility(View.VISIBLE);
                vb.getRoot().setBackgroundColor(ColorUtils.setAlphaComponent(accent, 0x1F));
            } else {
                vb.vEventBar.setVisibility(View.GONE);
                vb.getRoot().setBackgroundColor(LevelStyle.rowBackground(ctx, level));
            }

            vb.tvMessage.setTypeface(MonoFont.get());
            vb.tvMessage.setText(messageWithFields(item));
            vb.tvInfo.setText(String.format(Locale.US, "%s \u00B7 %s \u00B7 %s", time, e.tag(), item.packageName));
            vb.getRoot().setContentDescription(describe(ctx, item, time));
        }

        /**
         * What a screen reader says for the row: the level by name (not just a letter), whether it is
         * part of a crash or an ANR (the bar and the wash are only colors), then the line itself.
         */
        private static String describe(Context ctx, LogItem item, String time) {
            LogEntry e = item.entry;
            StringBuilder text = new StringBuilder();
            if (item.event == LogItem.EVENT_CRASH) text.append(ctx.getString(R.string.a11y_crash)).append(". ");
            else if (item.event == LogItem.EVENT_ANR) text.append(ctx.getString(R.string.a11y_anr)).append(". ");
            text.append(LevelStyle.name(e.level())).append(". ").append(e.message());
            if (!e.fields().isEmpty()) text.append(". ").append(item.fieldsText());
            text.append(". ").append(time).append(", ").append(e.tag()).append(", ").append(item.packageName);
            return text.toString();
        }

        /** The message, followed by its structured fields in a muted color (when it has any). */
        private CharSequence messageWithFields(LogItem item) {
            String message = item.entry.message();
            if (item.entry.fields().isEmpty()) return message;
            SpannableStringBuilder text = new SpannableStringBuilder(message).append("  ");
            int start = text.length();
            text.append('{').append(item.fieldsText()).append('}');
            text.setSpan(new ForegroundColorSpan(vb.tvInfo.getCurrentTextColor()), start, text.length(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            return text;
        }
    }
}
