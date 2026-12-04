package org.codirex.trace.viewer.ui.activity;

import android.Manifest;
import android.content.ClipData;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.widget.ImageViewCompat;
import androidx.core.widget.TextViewCompat;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.chip.Chip;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.search.SearchView;

import org.codirex.trace.sdk.Trace;
import org.codirex.trace.sdk.model.LogEntry;
import org.codirex.trace.sdk.protocol.Protocol;
import org.codirex.trace.viewer.R;
import org.codirex.trace.viewer.data.LogFilter;
import org.codirex.trace.viewer.data.LogItem;
import org.codirex.trace.viewer.data.LogRepository;
import org.codirex.trace.viewer.databinding.ActivityMainBinding;
import org.codirex.trace.viewer.databinding.SearchOptionsBinding;
import org.codirex.trace.viewer.export.LogExporter;
import org.codirex.trace.viewer.service.TraceService;
import org.codirex.trace.viewer.store.LogStore;
import org.codirex.trace.viewer.ui.adapter.LogAdapter;
import org.codirex.trace.viewer.ui.fragment.AboutSheet;
import org.codirex.trace.viewer.ui.fragment.FilterSheet;
import org.codirex.trace.viewer.ui.fragment.HistorySheet;
import org.codirex.trace.viewer.ui.fragment.LogInfoSheet;
import org.codirex.trace.viewer.ui.util.AutoScrollController;
import org.codirex.trace.viewer.ui.util.LevelStyle;
import org.codirex.trace.viewer.ui.util.MonoFont;
import org.codirex.trace.viewer.vm.LogsViewModel;
import org.codirex.trace.viewer.vm.MainViewModel;

import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class MainActivity extends AppCompatActivity
        implements LogAdapter.OnLogClickListener, HistorySheet.Host {

    private ActivityMainBinding vb;
    private SearchOptionsBinding searchOptions;
    private ColorStateList regexTextDefault;
    private LogsViewModel logsVm;
    private MainViewModel mainVm;

    private LogAdapter mainAdapter;
    private LogAdapter searchAdapter;
    private AutoScrollController mainScroll;
    private AutoScrollController searchScroll;

    private Chip allChip;
    private Chip eventsChip;
    private final Map<Integer, Chip> quickChips = new LinkedHashMap<>();
    private final Map<String, Chip> appChips = new LinkedHashMap<>();
    private final NumberFormat numberFormat = NumberFormat.getIntegerInstance();

    /** While a saved session is on screen, Back returns to the live logs instead of leaving the app. */
    private final OnBackPressedCallback leaveArchive =
            new OnBackPressedCallback(false) {
                @Override
                public void handleOnBackPressed() {
                    mainVm.exitArchive();
                }
            };

    private final ActivityResultLauncher<String> notificationPermission =
            registerForActivityResult(
                    new ActivityResultContracts.RequestPermission(), granted -> {});

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        EdgeToEdge.enable(this);
        super.onCreate(savedInstanceState);
        vb = ActivityMainBinding.inflate(getLayoutInflater());
        setContentView(vb.getRoot());

        logsVm = new ViewModelProvider(this).get(LogsViewModel.class);
        mainVm = new ViewModelProvider(this).get(MainViewModel.class);

        getOnBackPressedDispatcher().addCallback(this, leaveArchive);

        applyInsets();
        setUpLists();
        setUpSearch();
        setUpActions();
        setUpQuickChips();
        setUpSetupSnippet();
        observeState();
        startListener();
    }

    @Override
    protected void onDestroy() {
        MonoFont.clearListener();
        super.onDestroy();
    }

    // ---- setup ----

    private void applyInsets() {
        final int margin = (int) (16 * getResources().getDisplayMetrics().density);
        // Listener on a plain wrapper so CoordinatorLayout/AppBarLayout still receive the insets.
        ViewCompat.setOnApplyWindowInsetsListener(
                vb.root,
                (v, insets) -> {
                    Insets bars =
                            insets.getInsets(
                                    WindowInsetsCompat.Type.systemBars()
                                            | WindowInsetsCompat.Type.displayCutout());
                    // The bottom bar sits under the list and takes the bottom inset itself; the
                    // search results have no bar below them, so they keep it.
                    vb.recycler.setPadding(bars.left, 0, bars.right, 0);
                    vb.searchRecycler.setPadding(bars.left, 0, bars.right, bars.bottom);
                    vb.bottomBar.setPadding(bars.left, 0, bars.right, bars.bottom);
                    ViewGroup.MarginLayoutParams lp =
                            (ViewGroup.MarginLayoutParams) vb.fabScrollDown.getLayoutParams();
                    lp.bottomMargin = margin;
                    lp.setMarginEnd(margin + bars.right);
                    vb.fabScrollDown.setLayoutParams(lp);
                    return insets;
                });
    }

    private void setUpLists() {
        mainAdapter = new LogAdapter(logsVm.getVisible(), this);
        searchAdapter = new LogAdapter(logsVm.getVisible(), this);
        setUpRecycler(vb.recycler, mainAdapter);
        setUpRecycler(vb.searchRecycler, searchAdapter);
        mainScroll = new AutoScrollController(vb.recycler, mainAdapter, vb.fabScrollDown);
        searchScroll = new AutoScrollController(vb.searchRecycler, searchAdapter, null);
    }

    private void setUpRecycler(RecyclerView rv, LogAdapter adapter) {
        rv.setLayoutManager(new LinearLayoutManager(this));
        rv.setAdapter(adapter);
        rv.setItemAnimator(null); // inserts arrive in bursts; animating them just looks jittery
        rv.setHasFixedSize(true);
    }

    private void setUpSearch() {
        vb.searchView.setupWithSearchBar(vb.searchBar);

        // How the text is read: plain, or as a regular expression.
        searchOptions = SearchOptionsBinding.inflate(getLayoutInflater());
        regexTextDefault = searchOptions.chipRegex.getTextColors();
        searchOptions.chipRegex.setOnClickListener(
                v -> logsVm.setRegex(searchOptions.chipRegex.isChecked()));
        vb.searchView.addHeaderView(searchOptions.getRoot());

        vb.searchView
                .getEditText()
                .addTextChangedListener(
                        new TextWatcher() {
                            @Override
                            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}

                            @Override
                            public void onTextChanged(CharSequence s, int a, int b, int c) {}

                            @Override
                            public void afterTextChanged(Editable s) {
                                logsVm.setQuery(s.toString());
                            }
                        });
        vb.searchView
                .getEditText()
                .setOnEditorActionListener(
                        (v, actionId, event) -> {
                            vb.searchBar.setText(vb.searchView.getText());
                            vb.searchView.hide();
                            return false;
                        });
        vb.searchView.addTransitionListener(
                (view, previous, current) -> {
                    if (current == SearchView.TransitionState.HIDDEN) {
                        vb.searchBar.setText(
                                vb.searchView
                                        .getText()); // keep the active query visible on the bar
                    } else if (current == SearchView.TransitionState.SHOWN) {
                        searchScroll.jumpToBottom();
                    }
                    // The search results take the whole screen, so the action bar steps aside.
                    if (current == SearchView.TransitionState.SHOWN) {
                        vb.bottomBar.setVisibility(View.GONE);
                    } else if (current == SearchView.TransitionState.HIDING
                            || current == SearchView.TransitionState.HIDDEN) {
                        vb.bottomBar.setVisibility(View.VISIBLE);
                    }
                });
    }

    private void setUpActions() {
        vb.actionFilters.setOnClickListener(v -> FilterSheet.show(getSupportFragmentManager()));
        vb.actionPause.setOnClickListener(v -> logsVm.setPaused(!logsVm.isPaused()));
        vb.actionExport.setOnClickListener(v -> exportItems(new ArrayList<>(logsVm.getVisible())));
        vb.actionHistory.setOnClickListener(v -> HistorySheet.show(getSupportFragmentManager()));
        vb.actionClear.setOnClickListener(v -> mainVm.clearLogs());
        vb.btnAbout.setOnClickListener(v -> AboutSheet.show(getSupportFragmentManager()));
        vb.btnBackToLive.setOnClickListener(v -> mainVm.exitArchive());

        // Screen readers and voice control use the name on screen: the label under the icon.
        vb.actionFilters.setContentDescription(getString(R.string.action_filters));
        vb.actionHistory.setContentDescription(getString(R.string.action_history_short));
        // Announce it when a saved session replaces the live logs.
        ViewCompat.setAccessibilityLiveRegion(
                vb.tvArchiveTitle, ViewCompat.ACCESSIBILITY_LIVE_REGION_POLITE);
    }

    /** Level, crash/ANR and app chips under the search bar; they edit the same filter as the filter sheet. */
    private void setUpQuickChips() {
        allChip = newQuickChip(getString(R.string.chip_all));
        allChip.setOnClickListener(
                v -> {
                    LogFilter f = logsVm.getFilterValue();
                    if (f.levelMask != 0 || f.eventsOnly) logsVm.clearLevels();
                    else allChip.setChecked(true); // already showing everything
                });
        vb.chipsQuick.addView(allChip);

        int[] levels = {LogEntry.DEBUG, LogEntry.INFO, LogEntry.WARN, LogEntry.ERROR};
        for (int level : levels) {
            Chip chip = newQuickChip(LevelStyle.name(level));
            styleDotChip(chip, level);
            chip.setOnClickListener(v -> logsVm.setLevel(level, chip.isChecked()));
            vb.chipsQuick.addView(chip);
            quickChips.put(level, chip);
        }

        // Crashes and ANRs, whatever their level.
        eventsChip = newQuickChip(getString(R.string.chip_events));
        styleDotChip(eventsChip, LogEntry.ERROR);
        eventsChip.setOnClickListener(v -> logsVm.setEventsOnly(eventsChip.isChecked()));
        vb.chipsQuick.addView(eventsChip);

        bindQuickChips(logsVm.getFilterValue());
    }

    private void styleDotChip(Chip chip, int level) {
        LevelStyle.styleChip(chip, level);
        chip.setCheckedIconVisible(false);
        chip.setChipIconResource(R.drawable.dot);
        chip.setChipIconSize(8 * getResources().getDisplayMetrics().density);
        chip.setChipIconTint(ColorStateList.valueOf(LevelStyle.fg(this, level)));
        chip.setChipIconVisible(true);
    }

    private Chip newQuickChip(CharSequence text) {
        Chip chip = (Chip) getLayoutInflater().inflate(R.layout.chip_filter, vb.chipsQuick, false);
        chip.setText(text);
        return chip;
    }

    /** One chip per app that has connected, after the level chips; rebuilt when the list of apps changes. */
    private void rebuildAppChips(@NonNull List<String> packages) {
        for (Chip chip : appChips.values()) vb.chipsQuick.removeView(chip);
        appChips.clear();
        LogFilter filter = logsVm.getFilterValue();
        for (Map.Entry<String, String> e : shortNames(packages).entrySet()) {
            final String pkg = e.getKey();
            Chip chip = newQuickChip(e.getValue());
            chip.setContentDescription(pkg); // the full package name, even where the chip shows a short one
            chip.setChecked(filter.packages.contains(pkg));
            chip.setOnClickListener(v -> logsVm.setPackage(pkg, chip.isChecked()));
            vb.chipsQuick.addView(chip);
            appChips.put(pkg, chip);
        }
    }

    /** The last part of each package name ("shop" for com.example.shop), or the full name where that is ambiguous. */
    private static Map<String, String> shortNames(List<String> packages) {
        Map<String, Integer> uses = new HashMap<>();
        for (String p : packages) {
            String last = lastSegment(p);
            Integer n = uses.get(last);
            uses.put(last, n == null ? 1 : n + 1);
        }
        Map<String, String> out = new LinkedHashMap<>();
        for (String p : packages) {
            String last = lastSegment(p);
            out.put(p, uses.get(last) > 1 ? p : last);
        }
        return out;
    }

    private static String lastSegment(String packageName) {
        int dot = packageName.lastIndexOf('.');
        return dot >= 0 && dot < packageName.length() - 1 ? packageName.substring(dot + 1) : packageName;
    }

    /** The Gradle snippet shows the SDK version this viewer ships with, in the log font. */
    private void setUpSetupSnippet() {
        vb.tvSetupSnippet.setText(getString(R.string.setup_snippet, Trace.SDK_VERSION));
        vb.tvSetupSnippet.setTypeface(MonoFont.get());
        MonoFont.load(this, this::onMonoFontReady);
    }

    private void onMonoFontReady() {
        vb.tvSetupSnippet.setTypeface(MonoFont.get());
        mainAdapter.notifyDataSetChanged();
        searchAdapter.notifyDataSetChanged();
    }

    // ---- history (HistorySheet.Host) ----

    @Override
    public void onOpenSession(long id, @NonNull String title, int lineCount) {
        LogStore.get()
                .loadSession(
                        id,
                        items -> {
                            String label =
                                    lineCount > LogStore.MAX_OPEN
                                            ? getString(
                                                    R.string.archive_title_truncated,
                                                    title,
                                                    LogStore.MAX_OPEN)
                                            : getString(R.string.archive_title, title);
                            LogRepository.get().loadArchive(label, items);
                        });
    }

    @Override
    public void onExportSession(long id) {
        LogStore.get().loadSession(id, this::exportItems);
    }

    /**
     * Exports the given lines (what's currently listed, or a saved session) and opens the share
     * sheet.
     */
    private void exportItems(@NonNull List<LogItem> items) {
        if (items.isEmpty()) {
            Toast.makeText(this, R.string.export_empty, Toast.LENGTH_SHORT).show();
            return;
        }
        LogExporter.export(
                this,
                items,
                new LogExporter.Callback() {
                    @Override
                    public void onExported(@NonNull Uri uri, int count) {
                        shareFile(uri);
                    }

                    @Override
                    public void onFailed(@NonNull Exception error) {
                        Toast.makeText(MainActivity.this, R.string.export_failed, Toast.LENGTH_LONG)
                                .show();
                    }
                });
    }

    private void shareFile(Uri uri) {
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("text/plain");
        send.putExtra(Intent.EXTRA_STREAM, uri);
        send.putExtra(Intent.EXTRA_SUBJECT, getString(R.string.export_subject));
        send.setClipData(ClipData.newRawUri("", uri));
        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(Intent.createChooser(send, getString(R.string.export_share_title)));
    }

    private void observeState() {
        logsVm.getChanges().observe(this, tick -> onLogsChanged());
        logsVm.getFilter()
                .observe(
                        this,
                        filter -> {
                            updateFilterAction(filter);
                            bindQuickChips(filter);
                            syncSearch(filter);
                            updateEmptyState();
                        });
        logsVm.getPackages().observe(this, this::rebuildAppChips);
        logsVm.getPaused()
                .observe(
                        this,
                        paused -> {
                            updatePauseAction();
                            updateStatus();
                        });
        logsVm.getPending().observe(this, n -> updateStatus());
        mainVm.getLevelCounts().observe(this, this::bindCounts);
        mainVm.getArchiveInfo().observe(this, this::onArchiveChanged);
        mainVm.getConnectedCount()
                .observe(
                        this,
                        n -> {
                            updateStatus();
                            updateEmptyState();
                        });
        mainVm.getServerError()
                .observe(
                        this,
                        e -> {
                            updateStatus();
                            updateEmptyState();
                        });
    }

    private void startListener() {
        if (Build.VERSION.SDK_INT >= 33
                && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                        != PackageManager.PERMISSION_GRANTED) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS);
        }
        try {
            ContextCompat.startForegroundService(this, new Intent(this, TraceService.class));
        } catch (RuntimeException ignored) {
            // Already running, or the system refused; the SDK will retry starting it.
        }
    }

    // ---- updates ----

    private void onLogsChanged() {
        int version = logsVm.getResetVersion();
        boolean mainReset = mainAdapter.sync(version);
        boolean searchReset = searchAdapter.sync(version);
        mainScroll.onDataChanged(mainReset);
        if (vb.searchView.isShowing()) searchScroll.onDataChanged(searchReset);
        updateEmptyState();
    }

    /** A saved session is on screen (info is its title) or we are back to live logs (null). */
    private void onArchiveChanged(String info) {
        boolean archive = info != null;
        vb.archiveBar.setVisibility(archive ? View.VISIBLE : View.GONE);
        if (archive) vb.tvArchiveTitle.setText(info);
        leaveArchive.setEnabled(archive);
        // Pausing and clearing are about the live logs, which are not what is on screen.
        setActionEnabled(vb.actionPause, !archive);
        setActionEnabled(vb.actionClear, !archive);
        updateStatus();
        updateEmptyState();
    }

    private static void setActionEnabled(View action, boolean enabled) {
        action.setEnabled(enabled);
        action.setAlpha(enabled ? 1f : 0.4f);
    }

    /** Highlights the Filters action while level, app or tag filters from the sheet are active. */
    private void updateFilterAction(@NonNull LogFilter filter) {
        boolean active = filter.hasSheetFilters();
        vb.actionFiltersPill.setActivated(active);
        // The highlight is only a color; this is what a screen reader says.
        ViewCompat.setStateDescription(vb.actionFilters, active ? getString(R.string.state_active) : null);
        int attr =
                active
                        ? com.google.android.material.R.attr.colorOnSecondaryContainer
                        : com.google.android.material.R.attr.colorOnSurface;
        ImageViewCompat.setImageTintList(
                vb.actionFiltersIcon,
                ColorStateList.valueOf(MaterialColors.getColor(vb.actionFiltersIcon, attr)));
    }

    /** Pause turns into Resume (and lights up) while the list is frozen. */
    private void updatePauseAction() {
        boolean paused = logsVm.isPaused();
        vb.actionPausePill.setActivated(paused);
        vb.actionPauseIcon.setImageResource(paused ? R.drawable.ic_play : R.drawable.ic_pause);
        vb.actionPauseLabel.setText(
                paused ? R.string.action_resume_short : R.string.action_pause_short);
        vb.actionPause.setContentDescription(
                getString(paused ? R.string.action_resume : R.string.action_pause));
        ViewCompat.setStateDescription(vb.actionPause, paused ? getString(R.string.state_paused) : null);
        int attr =
                paused
                        ? com.google.android.material.R.attr.colorOnSecondaryContainer
                        : com.google.android.material.R.attr.colorOnSurface;
        ImageViewCompat.setImageTintList(
                vb.actionPauseIcon,
                ColorStateList.valueOf(MaterialColors.getColor(vb.actionPauseIcon, attr)));
    }

    private void bindQuickChips(@NonNull LogFilter filter) {
        if (allChip == null) return;
        allChip.setChecked(filter.levelMask == 0 && !filter.eventsOnly);
        for (Map.Entry<Integer, Chip> e : quickChips.entrySet()) {
            e.getValue().setChecked(filter.isLevelSelected(e.getKey()));
        }
        eventsChip.setChecked(filter.eventsOnly);
        for (Map.Entry<String, Chip> e : appChips.entrySet()) {
            e.getValue().setChecked(filter.packages.contains(e.getKey()));
        }
    }

    /**
     * Keeps the search UI in line with the filter: the regex chip shows the mode (and an invalid
     * pattern), and the search text follows when the filter was replaced (a saved filter).
     */
    private void syncSearch(@NonNull LogFilter filter) {
        if (searchOptions == null) return;
        Chip regex = searchOptions.chipRegex;
        regex.setChecked(filter.regex);
        regex.setText(filter.regexInvalid ? R.string.regex_invalid : R.string.regex);
        if (filter.regexInvalid) {
            regex.setTextColor(MaterialColors.getColor(vb.root, androidx.appcompat.R.attr.colorError));
        } else {
            regex.setTextColor(regexTextDefault);
        }

        CharSequence typed = vb.searchView.getText();
        String shown = typed == null ? "" : typed.toString().trim();
        if (!shown.equals(filter.query)) {
            vb.searchView.setText(filter.query);
            vb.searchBar.setText(filter.query);
        }
    }

    /** Shows how many logs there are per level, in total and for crashes/ANRs on the quick chips. */
    private void bindCounts(@NonNull int[] counts) {
        if (allChip == null || counts.length <= LogRepository.COUNT_TOTAL) return;
        allChip.setText(
                getString(R.string.chip_all)
                        + "  "
                        + numberFormat.format(counts[LogRepository.COUNT_TOTAL]));
        for (Map.Entry<Integer, Chip> e : quickChips.entrySet()) {
            int level = e.getKey();
            e.getValue().setText(LevelStyle.name(level) + "  " + numberFormat.format(counts[level]));
        }
        eventsChip.setText(
                getString(R.string.chip_events)
                        + "  "
                        + numberFormat.format(counts[LogRepository.COUNT_EVENTS]));
    }

    /** The pill next to the title: error, saved session, paused, live (apps connected) or listening. */
    private void updateStatus() {
        String error = mainVm.getServerError().getValue();
        Integer connected = mainVm.getConnectedCount().getValue();
        int count = connected == null ? 0 : connected;

        String text;
        int color;
        if (error != null) {
            text = getString(R.string.status_error);
            color = MaterialColors.getColor(vb.tvStatus, androidx.appcompat.R.attr.colorError);
        } else if (mainVm.isArchive()) {
            text = getString(R.string.status_archive);
            color =
                    MaterialColors.getColor(
                            vb.tvStatus, com.google.android.material.R.attr.colorOnSurfaceVariant);
        } else if (logsVm.isPaused()) {
            Integer pending = logsVm.getPending().getValue();
            text = getString(R.string.status_paused, pending == null ? 0 : pending);
            color = LevelStyle.fg(this, LogEntry.WARN);
        } else if (count > 0) {
            text = getResources().getQuantityString(R.plurals.status_live, count, count);
            color = ContextCompat.getColor(this, R.color.trace_live);
        } else {
            text = getString(R.string.status_listening, Protocol.PORT);
            color =
                    MaterialColors.getColor(
                            vb.tvStatus, com.google.android.material.R.attr.colorOnSurfaceVariant);
        }
        vb.tvStatus.setText(text);
        vb.tvStatus.setTextColor(color);
        TextViewCompat.setCompoundDrawableTintList(vb.tvStatus, ColorStateList.valueOf(color));
        ViewCompat.setBackgroundTintList(
                vb.tvStatus, ColorStateList.valueOf(ColorUtils.setAlphaComponent(color, 0x24)));
    }

    private void updateEmptyState() {
        boolean empty = logsVm.getVisible().isEmpty();
        vb.emptyState.setVisibility(empty ? View.VISIBLE : View.GONE);
        vb.cardSetup.setVisibility(View.GONE);
        if (!empty) return;

        LogFilter filter = logsVm.getFilterValue();
        if (filter.isActive() && logsVm.getTotalCount() > 0) {
            vb.tvEmptyTitle.setText(R.string.empty_filtered_title);
            vb.tvEmptyBody.setText(R.string.empty_filtered_body);
            return;
        }
        vb.tvEmptyTitle.setText(R.string.empty_waiting_title);
        String error = mainVm.getServerError().getValue();
        Integer connected = mainVm.getConnectedCount().getValue();
        if (error != null) {
            vb.tvEmptyBody.setText(error);
        } else if (connected != null && connected > 0) {
            vb.tvEmptyBody.setText(getString(R.string.empty_connected_body, connected));
        } else {
            vb.tvEmptyBody.setText(R.string.empty_waiting_body);
            vb.cardSetup.setVisibility(View.VISIBLE); // nothing connected yet: show how to hook up
        }
    }

    @Override
    public void onLogClick(@NonNull LogItem item) {
        LogInfoSheet.show(getSupportFragmentManager(), item);
    }
}
