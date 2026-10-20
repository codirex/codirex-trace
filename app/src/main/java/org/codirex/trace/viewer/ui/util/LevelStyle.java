package org.codirex.trace.viewer.ui.util;

import android.content.res.ColorStateList;
import android.graphics.Color;

import com.google.android.material.chip.Chip;
import com.google.android.material.color.MaterialColors;

import org.codirex.trace.sdk.model.LogEntry;

/** Colors and names for the six log levels (indexed by android.util.Log priority, 2..7). */
public final class LevelStyle {

    private static final int[] COLORS = new int[8];
    private static final ColorStateList[] TINTS = new ColorStateList[8];

    static {
        COLORS[LogEntry.VERBOSE] = 0xFF78909C;
        COLORS[LogEntry.DEBUG] = 0xFF1E88E5;
        COLORS[LogEntry.INFO] = 0xFF43A047;
        COLORS[LogEntry.WARN] = 0xFFF9A825;
        COLORS[LogEntry.ERROR] = 0xFFE53935;
        COLORS[LogEntry.ASSERT] = 0xFF8E24AA;
        for (int i = LogEntry.VERBOSE; i <= LogEntry.ASSERT; i++) TINTS[i] = ColorStateList.valueOf(COLORS[i]);
    }

    private LevelStyle() {}

    private static int clamp(int level) {
        return level >= LogEntry.VERBOSE && level <= LogEntry.ASSERT ? level : LogEntry.INFO;
    }

    public static int color(int level) { return COLORS[clamp(level)]; }

    public static ColorStateList tint(int level) { return TINTS[clamp(level)]; }

    /** Text/icon color that stays readable on top of {@link #color}. */
    public static int onColor(int level) {
        return level == LogEntry.WARN ? 0xDE000000 : Color.WHITE;
    }

    public static String name(int level) {
        switch (level) {
            case LogEntry.VERBOSE: return "Verbose";
            case LogEntry.DEBUG: return "Debug";
            case LogEntry.INFO: return "Info";
            case LogEntry.WARN: return "Warn";
            case LogEntry.ERROR: return "Error";
            case LogEntry.ASSERT: return "Assert";
            default: return "Unknown";
        }
    }

    /** Filled with the level color when checked, plain outline when not. */
    public static void styleChip(Chip chip, int level) {
        int on = onColor(level);
        int onSurface = MaterialColors.getColor(chip, com.google.android.material.R.attr.colorOnSurface);
        int[][] states = {{android.R.attr.state_checked}, {}};
        chip.setChipBackgroundColor(new ColorStateList(states, new int[]{color(level), Color.TRANSPARENT}));
        chip.setTextColor(new ColorStateList(states, new int[]{on, onSurface}));
        chip.setCheckedIconTint(ColorStateList.valueOf(on));
    }
}
