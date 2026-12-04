package org.codirex.trace.viewer.ui.util;

import static org.junit.Assert.assertTrue;

import org.codirex.trace.sdk.model.LogEntry;
import org.junit.Test;

/**
 * Level colors are text on a tinted background, so they must stay readable: WCAG AA asks for 4.5:1.
 * The backgrounds below mirror values/colors_trace.xml and values-night/colors_trace.xml; if you
 * change one, change it here too.
 *
 * <p>It checks the combinations the screen really produces: the letter badge and chip on their own
 * tint, the status pill, error and assert rows (their own color as a wash behind the badge), and the
 * badge of a crash or an ANR row (a wash of the error or the warn color behind an error badge).
 */
public class LevelStyleContrastTest {

    private static final double AA = 4.5;
    private static final double TINT = 0x29 / 255.0;    // the 16% badge and chip fill
    private static final double WASH = 0x14 / 255.0;    // the 8% wash of error and assert rows
    private static final double EVENT = 0x1F / 255.0;   // the stronger wash of crash and ANR rows
    private static final double PILL = 0x24 / 255.0;    // the status pill fill

    private static final int[] LIGHT_BACKGROUNDS = {0xF4F6F9, 0xFFFFFF}; // background, surface
    private static final int[] DARK_BACKGROUNDS = {0x0E1116, 0x161B22};

    private static final int[] LEVELS = {LogEntry.VERBOSE, LogEntry.DEBUG, LogEntry.INFO,
            LogEntry.WARN, LogEntry.ERROR, LogEntry.ASSERT};

    private static double channel(int c) {
        double s = c / 255.0;
        return s <= 0.04045 ? s / 12.92 : Math.pow((s + 0.055) / 1.055, 2.4);
    }

    private static double luminance(int rgb) {
        return 0.2126 * channel((rgb >> 16) & 0xFF) + 0.7152 * channel((rgb >> 8) & 0xFF) + 0.0722 * channel(rgb & 0xFF);
    }

    private static double contrast(int a, int b) {
        double la = luminance(a), lb = luminance(b);
        return (Math.max(la, lb) + 0.05) / (Math.min(la, lb) + 0.05);
    }

    /** {@code top} drawn over {@code base} at the given opacity. */
    private static int mix(int top, int base, double alpha) {
        int rgb = 0;
        for (int shift = 16; shift >= 0; shift -= 8) {
            int t = (top >> shift) & 0xFF, b = (base >> shift) & 0xFF;
            rgb |= (int) Math.round(t * alpha + b * (1 - alpha)) << shift;
        }
        return rgb;
    }

    private static void atLeastAa(String what, int text, int background) {
        assertTrue(what + ": " + contrast(text, background), contrast(text, background) >= AA);
    }

    private static void check(boolean night, int[] backgrounds) {
        String mode = night ? "dark " : "light ";
        int error = LevelStyle.fg(night, LogEntry.ERROR) & 0xFFFFFF;
        int warn = LevelStyle.fg(night, LogEntry.WARN) & 0xFFFFFF;

        for (int bg : backgrounds) {
            String on = " on #" + Integer.toHexString(bg);
            for (int level : LEVELS) {
                int fg = LevelStyle.fg(night, level) & 0xFFFFFF;
                String where = mode + LevelStyle.name(level) + on;

                atLeastAa(where + " badge or chip", fg, mix(fg, bg, TINT));
                atLeastAa(where + " status pill", fg, mix(fg, bg, PILL));
                if (level == LogEntry.ERROR || level == LogEntry.ASSERT) {
                    atLeastAa(where + " in its own row wash", fg, mix(fg, mix(fg, bg, WASH), TINT));
                }
            }
            // Crash rows wash the row with the error color, ANR rows with the warn color; either way the
            // letter on the badge is an error's.
            atLeastAa(mode + "error badge in a crash row" + on, error, mix(error, mix(error, bg, EVENT), TINT));
            atLeastAa(mode + "error badge in an ANR row" + on, error, mix(error, mix(warn, bg, EVENT), TINT));
        }
    }

    @Test
    public void lightLevelColorsAreReadable() {
        check(false, LIGHT_BACKGROUNDS);
    }

    @Test
    public void darkLevelColorsAreReadable() {
        check(true, DARK_BACKGROUNDS);
    }
}
