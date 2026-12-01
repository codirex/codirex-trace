package org.codirex.trace.viewer.ui.util;

import android.content.Context;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.res.ResourcesCompat;

import org.codirex.trace.viewer.R;

/**
 * The monospace face for log text: JetBrains Mono through the Google Fonts provider when it is
 * available, the system monospace otherwise (no Play services, offline on first run, ...).
 * {@link #get()} always returns something usable; the listener is told when the real font arrives
 * so lists can rebind.
 */
public final class MonoFont {

    private static volatile Typeface typeface = Typeface.MONOSPACE;
    private static Runnable listener;
    private static boolean requested;

    private MonoFont() {}

    @NonNull
    public static Typeface get() {
        return typeface;
    }

    /** Starts the font request once; {@code onReady} runs on the main thread when the font has loaded. */
    public static void load(@NonNull Context context, @Nullable Runnable onReady) {
        listener = onReady;
        if (requested) return;
        requested = true;
        try {
            ResourcesCompat.getFont(
                    context.getApplicationContext(),
                    R.font.jetbrains_mono,
                    new ResourcesCompat.FontCallback() {
                        @Override
                        public void onFontRetrieved(@NonNull Typeface t) {
                            typeface = t;
                            if (listener != null) listener.run();
                        }

                        @Override
                        public void onFontRetrievalFailed(int reason) {
                            // keep the system monospace
                        }
                    },
                    new Handler(Looper.getMainLooper()));
        } catch (RuntimeException ignored) {
            // keep the system monospace
        }
    }

    /** Stop notifying a screen that is going away. */
    public static void clearListener() {
        listener = null;
    }
}
