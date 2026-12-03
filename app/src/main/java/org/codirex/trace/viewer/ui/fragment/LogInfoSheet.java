package org.codirex.trace.viewer.ui.fragment;

import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.ViewCompat;
import androidx.fragment.app.FragmentManager;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;

import org.codirex.trace.sdk.model.LogEntry;
import org.codirex.trace.viewer.R;
import org.codirex.trace.viewer.data.LogItem;
import org.codirex.trace.viewer.databinding.SheetLogInfoBinding;
import org.codirex.trace.viewer.store.FieldsJson;
import org.codirex.trace.viewer.ui.util.LevelStyle;
import org.codirex.trace.viewer.ui.util.MonoFont;
import org.codirex.trace.viewer.vm.LogsViewModel;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.Map;

/** Details of one log line. Carries its own copy of the data so it survives trimming/filtering. */
public class LogInfoSheet extends BottomSheetDialogFragment {

    private static final String TAG = "log_info";
    private static final String ARG_TS = "ts", ARG_PID = "pid", ARG_TID = "tid", ARG_LEVEL = "level",
            ARG_TAG = "tag", ARG_MSG = "msg", ARG_PKG = "pkg", ARG_FIELDS = "fields";

    private SheetLogInfoBinding vb;

    public static void show(@NonNull FragmentManager fm, @NonNull LogItem item) {
        if (fm.findFragmentByTag(TAG) != null) return;
        LogEntry e = item.entry;
        Bundle args = new Bundle();
        args.putLong(ARG_TS, e.timestampMillis());
        args.putInt(ARG_PID, e.pid());
        args.putInt(ARG_TID, e.tid());
        args.putInt(ARG_LEVEL, e.level());
        args.putString(ARG_TAG, e.tag());
        args.putString(ARG_MSG, e.message());
        args.putString(ARG_PKG, item.packageName);
        args.putString(ARG_FIELDS, FieldsJson.encode(e.fields()));
        LogInfoSheet sheet = new LogInfoSheet();
        sheet.setArguments(args);
        sheet.show(fm, TAG);
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        vb = SheetLogInfoBinding.inflate(inflater, container, false);
        return vb.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle state) {
        Bundle a = requireArguments();
        int level = a.getInt(ARG_LEVEL);
        String tag = a.getString(ARG_TAG, "");
        String message = a.getString(ARG_MSG, "");
        String pkg = a.getString(ARG_PKG, "");
        long ts = a.getLong(ARG_TS);
        int pid = a.getInt(ARG_PID);
        int tid = a.getInt(ARG_TID);
        Map<String, String> fields = FieldsJson.decode(a.getString(ARG_FIELDS));

        String time = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).format(new Date(ts));
        char letter = new LogEntry(ts, pid, tid, level, tag, message).levelLetter();

        vb.tvLevel.setText(String.valueOf(letter));
        vb.tvLevel.setTextColor(LevelStyle.fg(requireContext(), level));
        ViewCompat.setBackgroundTintList(vb.vLevelBg, LevelStyle.softTint(requireContext(), level));
        vb.tvTag.setText(tag);
        vb.tvLevelName.setText(LevelStyle.name(level));
        vb.tvTime.setText(time);
        vb.tvProcess.setText(getString(R.string.info_process_value, pid, tid));
        vb.tvApp.setText(pkg);
        vb.tvMessage.setTypeface(MonoFont.get());
        vb.tvMessage.setText(message);

        // Structured fields, one "key: value" per line.
        String fieldsInline = "";
        if (!fields.isEmpty()) {
            StringBuilder block = new StringBuilder();
            StringBuilder inline = new StringBuilder();
            for (Map.Entry<String, String> f : fields.entrySet()) {
                if (block.length() > 0) {
                    block.append('\n');
                    inline.append(", ");
                }
                block.append(f.getKey()).append(": ").append(f.getValue());
                inline.append(f.getKey()).append('=').append(f.getValue());
            }
            fieldsInline = "  {" + inline + "}";
            vb.llFields.setVisibility(View.VISIBLE);
            vb.tvFields.setTypeface(MonoFont.get());
            vb.tvFields.setText(block);
        }

        final String fieldsSuffix = fieldsInline;
        vb.btnCopyMessage.setOnClickListener(v -> copy(getString(R.string.info_message), message));
        vb.btnCopyAll.setOnClickListener(v -> copy(getString(R.string.info_log),
                String.format(Locale.US, "%s %d-%d %c/%s: %s%s", time, pid, tid, letter, tag, message, fieldsSuffix)));

        // Shortcuts into the filter: this tag only, or never this tag again.
        final LogsViewModel vm = new ViewModelProvider(requireActivity()).get(LogsViewModel.class);
        boolean hasTag = !tag.isEmpty();
        vb.btnOnlyTag.setEnabled(hasTag);
        vb.btnHideTag.setEnabled(hasTag);
        vb.btnOnlyTag.setOnClickListener(v -> {
            vm.showOnlyTag(tag);
            dismiss();
        });
        vb.btnHideTag.setOnClickListener(v -> {
            vm.setHiddenTag(tag, true);
            dismiss();
        });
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

    private void copy(String label, String text) {
        ClipboardManager cm = (ClipboardManager) requireContext().getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm == null) return;
        cm.setPrimaryClip(ClipData.newPlainText(label, text));
        Toast.makeText(requireContext(), R.string.copied, Toast.LENGTH_SHORT).show();
    }
}
