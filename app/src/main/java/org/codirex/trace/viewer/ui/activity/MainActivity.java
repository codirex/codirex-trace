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
import android.view.MenuItem;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.MenuItemCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.color.MaterialColors;
import com.google.android.material.search.SearchView;

import org.codirex.trace.viewer.R;
import org.codirex.trace.viewer.data.LogFilter;
import org.codirex.trace.viewer.data.LogItem;
import org.codirex.trace.viewer.databinding.ActivityMainBinding;
import org.codirex.trace.viewer.export.LogExporter;
import org.codirex.trace.viewer.service.TraceService;
import org.codirex.trace.viewer.ui.adapter.LogAdapter;
import org.codirex.trace.viewer.ui.fragment.FilterSheet;
import org.codirex.trace.viewer.ui.fragment.LogInfoSheet;
import org.codirex.trace.viewer.ui.util.AutoScrollController;
import org.codirex.trace.viewer.vm.LogsViewModel;
import org.codirex.trace.viewer.vm.MainViewModel;

import java.util.ArrayList;

public class MainActivity extends AppCompatActivity implements LogAdapter.OnLogClickListener {

    private ActivityMainBinding vb;
    private LogsViewModel logsVm;
    private MainViewModel mainVm;

    private LogAdapter mainAdapter;
    private LogAdapter searchAdapter;
    private AutoScrollController mainScroll;
    private AutoScrollController searchScroll;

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

        applyInsets();
        setUpLists();
        setUpSearch();
        observeState();
        startListener();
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
                    vb.recycler.setPadding(bars.left, 0, bars.right, bars.bottom);
                    vb.searchRecycler.setPadding(bars.left, 0, bars.right, bars.bottom);
                    ViewGroup.MarginLayoutParams lp =
                            (ViewGroup.MarginLayoutParams) vb.fabScrollDown.getLayoutParams();
                    lp.bottomMargin = margin + bars.bottom;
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
        vb.searchBar.inflateMenu(R.menu.search_bar);
        vb.searchBar.setOnMenuItemClickListener(this::onBarMenuItem);

        vb.searchView.setupWithSearchBar(vb.searchBar);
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
                });

        String query = logsVm.getFilterValue().query; // restore after rotation
        if (!query.isEmpty()) {
            vb.searchView.setText(query);
            vb.searchBar.setText(query);
        }
    }

    private boolean onBarMenuItem(MenuItem item) {
        int id = item.getItemId();
        if (id == R.id.action_filter) {
            FilterSheet.show(getSupportFragmentManager());
            return true;
        }
        if (id == R.id.action_export) {
            exportLogs();
            return true;
        }
        if (id == R.id.action_clear) {
            mainVm.clearLogs();
            return true;
        }
        return false;
    }

    /**
     * Exports what's currently listed (so active filters and search apply) and opens the share
     * sheet.
     */
    private void exportLogs() {
        if (logsVm.getVisible().isEmpty()) {
            Toast.makeText(this, R.string.export_empty, Toast.LENGTH_SHORT).show();
            return;
        }
        LogExporter.export(
                this,
                new ArrayList<>(logsVm.getVisible()),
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
                            tintFilterIcon(filter);
                            updateEmptyState();
                        });
        mainVm.getConnectedCount().observe(this, n -> updateEmptyState());
        mainVm.getServerError().observe(this, e -> updateEmptyState());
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

    private void tintFilterIcon(@NonNull LogFilter filter) {
        MenuItem item = vb.searchBar.getMenu().findItem(R.id.action_filter);
        if (item == null) return;
        int attr =
                filter.hasSheetFilters()
                        ? androidx.appcompat.R.attr.colorPrimary
                        : com.google.android.material.R.attr.colorOnSurfaceVariant;
        MenuItemCompat.setIconTintList(
                item, ColorStateList.valueOf(MaterialColors.getColor(vb.searchBar, attr)));
    }

    private void updateEmptyState() {
        boolean empty = logsVm.getVisible().isEmpty();
        vb.emptyState.setVisibility(empty ? android.view.View.VISIBLE : android.view.View.GONE);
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
        }
    }

    @Override
    public void onLogClick(@NonNull LogItem item) {
        LogInfoSheet.show(getSupportFragmentManager(), item);
    }
}
