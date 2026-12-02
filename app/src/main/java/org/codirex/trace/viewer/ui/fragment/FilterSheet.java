package org.codirex.trace.viewer.ui.fragment;

import android.content.Context;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.FragmentManager;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.google.android.material.chip.Chip;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import org.codirex.trace.sdk.model.LogEntry;
import org.codirex.trace.viewer.R;
import org.codirex.trace.viewer.data.LogFilter;
import org.codirex.trace.viewer.databinding.SheetFilterBinding;
import org.codirex.trace.viewer.store.FilterPrefs;
import org.codirex.trace.viewer.ui.util.LevelStyle;
import org.codirex.trace.viewer.vm.LogsViewModel;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Filter chips that act immediately: every tap updates the shared {@link LogsViewModel}. Besides
 * levels and apps it handles tags (only these / never these) and named, saved filters.
 */
public class FilterSheet extends BottomSheetDialogFragment {

    private static final String TAG = "filters";

    private SheetFilterBinding vb;
    private LogsViewModel vm;
    private final Map<Integer, Chip> levelChips = new LinkedHashMap<>();
    private final Map<String, Chip> packageChips = new LinkedHashMap<>();
    private final Map<String, Chip> tagChips = new LinkedHashMap<>();
    private List<String> topTags = Collections.emptyList();
    private Set<String> shownHidden = Collections.emptySet();

    public static void show(@NonNull FragmentManager fm) {
        if (fm.findFragmentByTag(TAG) == null) new FilterSheet().show(fm, TAG);
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        vb = SheetFilterBinding.inflate(inflater, container, false);
        return vb.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle state) {
        vm = new ViewModelProvider(requireActivity()).get(LogsViewModel.class);

        for (int level = LogEntry.VERBOSE; level <= LogEntry.ASSERT; level++) {
            final int lvl = level;
            Chip chip = newChip(vb.chipsLevel);
            chip.setText(LevelStyle.name(level));
            LevelStyle.styleChip(chip, level);
            chip.setOnClickListener(v -> vm.setLevel(lvl, chip.isChecked()));
            vb.chipsLevel.addView(chip);
            levelChips.put(level, chip);
        }

        vb.btnReset.setOnClickListener(v -> vm.resetSheetFilters());
        vb.btnSaveFilter.setOnClickListener(v -> promptSaveFilter());
        rebuildSaved();
        vm.getPackages().observe(getViewLifecycleOwner(), this::rebuildPackageChips);
        vm.getTags().observe(getViewLifecycleOwner(), tags -> {
            topTags = tags;
            syncTagChips(vm.getFilterValue());
        });
        vm.getFilter().observe(getViewLifecycleOwner(), this::bindFilter);
    }

    private Chip newChip(ViewGroup parent) {
        return (Chip) getLayoutInflater().inflate(R.layout.chip_filter, parent, false);
    }

    private void rebuildPackageChips(List<String> packages) {
        vb.chipsApps.removeAllViews();
        packageChips.clear();
        for (String pkg : packages) {
            Chip chip = newChip(vb.chipsApps);
            chip.setText(pkg);
            chip.setOnClickListener(v -> vm.setPackage(pkg, chip.isChecked()));
            vb.chipsApps.addView(chip);
            packageChips.put(pkg, chip);
        }
        vb.tvNoApps.setVisibility(packages.isEmpty() ? View.VISIBLE : View.GONE);
        bindFilter(vm.getFilterValue());
    }

    private void bindFilter(LogFilter filter) {
        for (Map.Entry<Integer, Chip> e : levelChips.entrySet()) {
            e.getValue().setChecked(filter.isLevelSelected(e.getKey()));
        }
        for (Map.Entry<String, Chip> e : packageChips.entrySet()) {
            e.getValue().setChecked(filter.packages.contains(e.getKey()));
        }
        syncTagChips(filter);
        syncHiddenChips(filter);
        vb.btnReset.setEnabled(filter.hasSheetFilters());
        vb.btnSaveFilter.setEnabled(filter.isActive());
    }

    /** Selected tags first, then the most frequent ones; rebuilt only when that list changes. */
    private void syncTagChips(LogFilter filter) {
        if (vb == null) return;
        List<String> wanted = new ArrayList<>(new TreeSet<>(filter.tags));
        for (String tag : topTags) {
            if (!filter.tags.contains(tag) && !filter.hiddenTags.contains(tag)) wanted.add(tag);
        }
        if (!wanted.equals(new ArrayList<>(tagChips.keySet()))) {
            vb.chipsTags.removeAllViews();
            tagChips.clear();
            for (String tag : wanted) {
                Chip chip = newChip(vb.chipsTags);
                chip.setText(tag);
                chip.setOnClickListener(v -> vm.setTag(tag, chip.isChecked()));
                vb.chipsTags.addView(chip);
                tagChips.put(tag, chip);
            }
        }
        for (Map.Entry<String, Chip> e : tagChips.entrySet()) {
            e.getValue().setChecked(filter.tags.contains(e.getKey()));
        }
        vb.tvNoTags.setVisibility(wanted.isEmpty() ? View.VISIBLE : View.GONE);
    }

    /** Hidden tags as removable chips: tapping one (or its x) shows the tag again. */
    private void syncHiddenChips(LogFilter filter) {
        if (vb == null || shownHidden.equals(filter.hiddenTags)) return;
        shownHidden = filter.hiddenTags;
        vb.chipsHidden.removeAllViews();
        for (String tag : new TreeSet<>(filter.hiddenTags)) {
            Chip chip = newChip(vb.chipsHidden);
            chip.setText(tag);
            chip.setCheckable(false);
            chip.setCloseIconVisible(true);
            chip.setOnClickListener(v -> vm.setHiddenTag(tag, false));
            chip.setOnCloseIconClickListener(v -> vm.setHiddenTag(tag, false));
            vb.chipsHidden.addView(chip);
        }
        vb.tvNoHidden.setVisibility(filter.hiddenTags.isEmpty() ? View.VISIBLE : View.GONE);
    }

    // ---- saved filters ----

    private void rebuildSaved() {
        FilterPrefs prefs = FilterPrefs.get();
        List<FilterPrefs.SavedFilter> saved = prefs == null ? Collections.emptyList() : prefs.savedFilters();
        vb.chipsSaved.removeAllViews();
        for (FilterPrefs.SavedFilter s : saved) {
            Chip chip = newChip(vb.chipsSaved);
            chip.setText(s.name);
            chip.setCheckable(false);
            chip.setCloseIconVisible(true);
            chip.setOnClickListener(v -> vm.applyFilter(s.filter));
            chip.setOnCloseIconClickListener(v -> {
                prefs.deleteFilter(s.name);
                rebuildSaved();
            });
            vb.chipsSaved.addView(chip);
        }
        vb.tvNoSaved.setVisibility(saved.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void promptSaveFilter() {
        final FilterPrefs prefs = FilterPrefs.get();
        if (prefs == null) return;
        Context context = requireContext();
        final EditText input = new EditText(context);
        input.setHint(R.string.save_filter_hint);
        input.setSingleLine(true);
        FrameLayout holder = new FrameLayout(context);
        int pad = (int) (24 * getResources().getDisplayMetrics().density);
        holder.setPadding(pad, pad / 2, pad, 0);
        holder.addView(input);

        new MaterialAlertDialogBuilder(context)
                .setTitle(R.string.save_filter_title)
                .setView(holder)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.save_filter_confirm, (dialog, which) -> {
                    String name = input.getText().toString().trim();
                    if (name.isEmpty()) return;
                    prefs.saveFilter(name, vm.getFilterValue());
                    rebuildSaved();
                })
                .show();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        levelChips.clear();
        packageChips.clear();
        tagChips.clear();
        shownHidden = Collections.emptySet();
        vb = null;
    }
}
