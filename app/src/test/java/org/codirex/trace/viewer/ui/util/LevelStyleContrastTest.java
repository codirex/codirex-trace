package org.codirex.trace.viewer.ui.util;

import static org.junit.Assert.assertTrue;

import org.codirex.trace.sdk.model.LogEntry;
import org.junit.Test;

/**
 * Level colors are text on a tinted background, so they must stay readable: WCAG AA asks for 4.5:1.
 * The backgrounds below mirror values/colors_trace.xml and values-night/colors_trace.xml; if you
 * change one, change it here too.
 */
public class LevelStyleContrastTest {

    private static final double AA = 4.5;
    private static final double TINT = 0x29 / 255.0;    // the 16% badge and chip fill
    private static final double WASH = 0x14 / 255.0;    // the 8% wash of error rows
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

    private static int mix(int top, int base, double alpha) {
        int rgb = 0;
        for (int shift = 16; shift >= 0; shift -= 8) {
            int t = (top >> shift) & 0xFF, b = (base >> shift) & 0xFF;
            rgb |= (int) Math.round(t * alpha + b * (1 - alpha)) << shift;
        }
        return rgb;
    }

    private static void check(boolean night, int[] backgrounds) {
        for (int level : LEVELS) {
            int fg = LevelStyle.fg(night, level) & 0xFFFFFF;
            for (int bg : backgrounds) {
                String where = (night ? "dark " : "light ") + LevelStyle.name(level) + " on #" + Integer.toHexString(bg);

                assertTrue(where + " badge or chip", contrast(fg, mix(fg, bg, TINT)) >= AA);
                assertTrue(where + " status pill", contrast(fg, mix(fg, bg, PILL)) >= AA);
                // the letter badge also sits on the wash of its row
                assertTrue(where + " in a wash", contrast(fg, mix(fg, mix(fg, bg, WASH), TINT)) >= AA);
                assertTrue(where + " in an event row", contrast(fg, mix(fg, mix(fg, bg, EVENT), TINT)) >= AA);
            }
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
