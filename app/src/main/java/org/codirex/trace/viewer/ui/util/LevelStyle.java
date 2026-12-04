package org.codirex.trace.viewer.ui.util;

import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;

import androidx.core.graphics.ColorUtils;

import com.google.android.material.chip.Chip;
import com.google.android.material.color.MaterialColors;

import org.codirex.trace.sdk.model.LogEntry;

/** Colors and names for the six log levels (indexed by android.util.Log priority, 2..7). */
public final class LevelStyle {

    private static final int SOFT_ALPHA = 0x29; // 16% of the level color: badge and chip fills
    private static final int ROW_ALPHA = 0x14;  // 8%: background of error rows

    private static final int[] COLORS = new int[8];
    private static final ColorStateList[] TINTS = new ColorStateList[8];
    /**
     * Level colors for text and icons. Each one keeps at least 4.5:1 contrast on its own 16% tint over
     * the app's backgrounds, also inside the washes of error, crash and ANR rows (checked by
     * LevelStyleContrastTest), which is why the light ones are darker than the usual Material hues.
     */
    private static final int[] FG_LIGHT = new int[8];
    private static final int[] FG_DARK = new int[8];
    private static final ColorStateList[][] SOFT = new ColorStateList[2][8];

    static {
        COLORS[LogEntry.VERBOSE] = 0xFF78909C;
        COLORS[LogEntry.DEBUG] = 0xFF1E88E5;
        COLORS[LogEntry.INFO] = 0xFF43A047;
        COLORS[LogEntry.WARN] = 0xFFF9A825;
        COLORS[LogEntry.ERROR] = 0xFFE53935;
        COLORS[LogEntry.ASSERT] = 0xFF8E24AA;
        for (int i = LogEntry.VERBOSE; i <= LogEntry.ASSERT; i++) TINTS[i] = ColorStateList.valueOf(COLORS[i]);

        FG_LIGHT[LogEntry.VERBOSE] = 0xFF546175;
        FG_LIGHT[LogEntry.DEBUG] = 0xFF2157CF;
        FG_LIGHT[LogEntry.INFO] = 0xFF126E34;
        FG_LIGHT[LogEntry.WARN] = 0xFF9B4708;
        FG_LIGHT[LogEntry.ERROR] = 0xFF9E1B1B;
        FG_LIGHT[LogEntry.ASSERT] = 0xFF7620C2;

        FG_DARK[LogEntry.VERBOSE] = 0xFF94A3B8;
        FG_DARK[LogEntry.DEBUG] = 0xFF60A5FA;
        FG_DARK[LogEntry.INFO] = 0xFF4ADE80;
        FG_DARK[LogEntry.WARN] = 0xFFFBBF24;
        FG_DARK[LogEntry.ERROR] = 0xFFFA9A9A;
        FG_DARK[LogEntry.ASSERT] = 0xFFC58EFC;
    }

    private LevelStyle() {}

    private static int clamp(int level) {
        return level >= LogEntry.VERBOSE && level <= LogEntry.ASSERT ? level : LogEntry.INFO;
    }

    private static boolean isNight(Context c) {
        int mode = c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return mode == Configuration.UI_MODE_NIGHT_YES;
    }

    public static int color(int level) { return COLORS[clamp(level)]; }

    public static ColorStateList tint(int level) { return TINTS[clamp(level)]; }

    /** Level color for text and icons on the light or the dark surfaces. */
    public static int fg(boolean night, int level) {
        return (night ? FG_DARK : FG_LIGHT)[clamp(level)];
    }

    /** Level color for text and icons, matched to the current light/dark mode. */
    public static int fg(Context c, int level) {
        return fg(isNight(c), level);
    }

    /** Soft (16%) fill for the level badge. Cached per mode and level. */
    public static ColorStateList softTint(Context c, int level) {
        int mode = isNight(c) ? 1 : 0;
        int l = clamp(level);
        ColorStateList s = SOFT[mode][l];
        if (s == null) {
            s = ColorStateList.valueOf(ColorUtils.setAlphaComponent(fg(c, l), SOFT_ALPHA));
            SOFT[mode][l] = s;
        }
        return s;
    }

    /** Row background: a faint wash for errors and asserts, nothing otherwise. */
    public static int rowBackground(Context c, int level) {
        if (level == LogEntry.ERROR || level == LogEntry.ASSERT) {
            return ColorUtils.setAlphaComponent(fg(c, level), ROW_ALPHA);
        }
        return Color.TRANSPARENT;
    }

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

    /** Soft level-colored fill with a level-colored outline when checked, plain outline when not. */
    public static void styleChip(Chip chip, int level) {
        Context c = chip.getContext();
        int fg = fg(c, level);
        int onSurface = MaterialColors.getColor(chip, com.google.android.material.R.attr.colorOnSurface);
        int outline = MaterialColors.getColor(chip, com.google.android.material.R.attr.colorOutlineVariant);
        int[][] states = {{android.R.attr.state_checked}, {}};
        chip.setChipBackgroundColor(new ColorStateList(states,
                new int[]{ColorUtils.setAlphaComponent(fg, SOFT_ALPHA), Color.TRANSPARENT}));
        chip.setTextColor(new ColorStateList(states, new int[]{fg, onSurface}));
        chip.setChipStrokeColor(new ColorStateList(states, new int[]{fg, outline}));
        chip.setCheckedIconTint(ColorStateList.valueOf(fg));
    }
}
