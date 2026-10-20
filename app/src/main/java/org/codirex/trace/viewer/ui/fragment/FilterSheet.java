package org.codirex.trace.viewer.ui.fragment;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.FragmentManager;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.google.android.material.chip.Chip;

import org.codirex.trace.sdk.model.LogEntry;
import org.codirex.trace.viewer.R;
import org.codirex.trace.viewer.data.LogFilter;
import org.codirex.trace.viewer.databinding.SheetFilterBinding;
import org.codirex.trace.viewer.ui.util.LevelStyle;
import org.codirex.trace.viewer.vm.LogsViewModel;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Filter chips that act immediately: every tap updates the shared {@link LogsViewModel}. */
public class FilterSheet extends BottomSheetDialogFragment {

    private static final String TAG = "filters";

    private SheetFilterBinding vb;
    private LogsViewModel vm;
    private final Map<Integer, Chip> levelChips = new LinkedHashMap<>();
    private final Map<String, Chip> packageChips = new LinkedHashMap<>();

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
        vm.getPackages().observe(getViewLifecycleOwner(), this::rebuildPackageChips);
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
        vb.btnReset.setEnabled(filter.hasSheetFilters());
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        levelChips.clear();
        packageChips.clear();
        vb = null;
    }
}
