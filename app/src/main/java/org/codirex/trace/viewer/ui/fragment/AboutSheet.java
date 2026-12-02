package org.codirex.trace.viewer.ui.fragment;

import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.pm.PackageInfoCompat;
import androidx.fragment.app.FragmentManager;

import com.google.android.material.bottomsheet.BottomSheetDialogFragment;

import org.codirex.trace.sdk.Trace;
import org.codirex.trace.sdk.protocol.Protocol;
import org.codirex.trace.viewer.R;
import org.codirex.trace.viewer.databinding.SheetAboutBinding;

import java.util.Locale;

/** Version of the app and the SDK it speaks, with a one-tap copy for bug reports. */
public class AboutSheet extends BottomSheetDialogFragment {

    private static final String TAG = "about";
    private static final String REPO_URL = "https://github.com/codirex/codirex-trace";

    private SheetAboutBinding vb;

    public static void show(@NonNull FragmentManager fm) {
        if (fm.findFragmentByTag(TAG) == null) new AboutSheet().show(fm, TAG);
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        vb = SheetAboutBinding.inflate(inflater, container, false);
        return vb.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle state) {
        String version = "?";
        long code = 0;
        try {
            Context c = requireContext();
            PackageInfo info = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            if (info.versionName != null) version = info.versionName;
            code = PackageInfoCompat.getLongVersionCode(info);
        } catch (PackageManager.NameNotFoundException ignored) {
            // can't happen for our own package
        }

        vb.tvVersion.setText(getString(R.string.about_version, version, code));
        vb.tvSdk.setText(getString(R.string.about_sdk, Trace.SDK_VERSION));
        vb.tvPort.setText(getString(R.string.about_port, Protocol.PORT));

        final String info = String.format(Locale.US,
                "Codirex Trace %s (%d)\nSDK %s\nAndroid %s (API %d)\n%s %s",
                version, code, Trace.SDK_VERSION, Build.VERSION.RELEASE, Build.VERSION.SDK_INT,
                Build.MANUFACTURER, Build.MODEL);

        vb.btnGithub.setOnClickListener(v -> {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(REPO_URL)));
            } catch (ActivityNotFoundException ignored) {
                // no browser installed
            }
        });
        vb.btnCopyInfo.setOnClickListener(v -> {
            ClipboardManager cm = (ClipboardManager) requireContext().getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm == null) return;
            cm.setPrimaryClip(ClipData.newPlainText(getString(R.string.about_title), info));
            Toast.makeText(requireContext(), R.string.copied, Toast.LENGTH_SHORT).show();
        });
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        vb = null;
    }
}
