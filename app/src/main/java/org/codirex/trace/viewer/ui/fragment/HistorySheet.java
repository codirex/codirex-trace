package org.codirex.trace.viewer.ui.fragment;

import android.app.Dialog;
import android.content.Context;
import android.os.Bundle;
import android.text.format.DateUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.fragment.app.FragmentManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import org.codirex.trace.viewer.R;
import org.codirex.trace.viewer.databinding.ItemSessionBinding;
import org.codirex.trace.viewer.databinding.SheetHistoryBinding;
import org.codirex.trace.viewer.store.LogStore;

import java.util.Collections;
import java.util.List;

/** Saved sessions: open one in the viewer, export it, delete it, or turn saving off. */
public class HistorySheet extends BottomSheetDialogFragment {

    /** Implemented by the hosting activity. */
    public interface Host {
        void onOpenSession(long id, @NonNull String title, int lineCount);

        void onExportSession(long id);
    }

    private static final String TAG = "history";

    private SheetHistoryBinding vb;
    private final SessionAdapter adapter = new SessionAdapter();

    public static void show(@NonNull FragmentManager fm) {
        if (fm.findFragmentByTag(TAG) == null) new HistorySheet().show(fm, TAG);
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        vb = SheetHistoryBinding.inflate(inflater, container, false);
        return vb.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle state) {
        final LogStore store = LogStore.get();
        vb.list.setLayoutManager(new LinearLayoutManager(requireContext()));
        vb.list.setAdapter(adapter);

        vb.switchSave.setChecked(store.isEnabled());
        vb.switchSave.setOnCheckedChangeListener((button, on) -> store.setEnabled(on));
        vb.btnClearAll.setOnClickListener(v -> confirm(
                R.string.history_clear_confirm, R.string.history_clear_all,
                () -> store.clearHistory(this::reload)));
        reload();
    }

    @Override
    public void onStart() {
        super.onStart();
        Dialog d = getDialog();
        if (d instanceof BottomSheetDialog) {
            BottomSheetBehavior<?> b = ((BottomSheetDialog) d).getBehavior();
            b.setSkipCollapsed(true);
            b.setState(BottomSheetBehavior.STATE_EXPANDED);
        }
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        vb = null;
    }

    private void reload() {
        LogStore.get().loadSessions(sessions -> {
            if (vb == null) return; // sheet closed meanwhile
            adapter.submit(sessions);
            boolean empty = sessions.isEmpty();
            vb.tvEmpty.setVisibility(empty ? View.VISIBLE : View.GONE);
            vb.btnClearAll.setEnabled(!empty);
        });
    }

    private void confirm(@StringRes int message, @StringRes int action, @NonNull Runnable onConfirm) {
        new MaterialAlertDialogBuilder(requireContext())
                .setMessage(message)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(action, (dialog, which) -> onConfirm.run())
                .show();
    }

    @Nullable
    private Host host() {
        return getActivity() instanceof Host ? (Host) getActivity() : null;
    }

    private static final class Holder extends RecyclerView.ViewHolder {
        final ItemSessionBinding vb;

        Holder(ItemSessionBinding vb) {
            super(vb.getRoot());
            this.vb = vb;
        }
    }

    private final class SessionAdapter extends RecyclerView.Adapter<Holder> {

        private List<LogStore.SessionInfo> items = Collections.emptyList();

        void submit(List<LogStore.SessionInfo> sessions) {
            items = sessions;
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new Holder(ItemSessionBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull Holder holder, int position) {
            final LogStore.SessionInfo s = items.get(position);
            Context c = holder.itemView.getContext();
            final String title = DateUtils.formatDateRange(c, s.startedAt, s.endedAt,
                    DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_SHOW_TIME | DateUtils.FORMAT_ABBREV_MONTH);
            String lines = getResources().getQuantityString(R.plurals.history_lines, s.lineCount, s.lineCount);

            holder.vb.tvTitle.setText(title);
            holder.vb.tvSubtitle.setText(s.packages.isEmpty() ? lines : lines + " \u00B7 " + s.packages);

            holder.itemView.setOnClickListener(v -> {
                Host host = host();
                if (host != null) host.onOpenSession(s.id, title, s.lineCount);
                dismiss();
            });
            holder.vb.btnExport.setOnClickListener(v -> {
                Host host = host();
                if (host != null) host.onExportSession(s.id);
                dismiss();
            });
            holder.vb.btnDelete.setOnClickListener(v -> confirm(
                    R.string.history_delete_confirm, R.string.history_delete,
                    () -> LogStore.get().deleteSession(s.id, HistorySheet.this::reload)));
        }

        @Override
        public int getItemCount() {
            return items.size();
        }
    }
}
