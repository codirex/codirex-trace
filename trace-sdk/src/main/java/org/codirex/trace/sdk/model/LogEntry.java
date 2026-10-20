package org.codirex.trace.sdk.model;

/**
 * One logcat line.
 *
 * @param timestampMillis wall-clock time in epoch millis
 * @param level           one of {@link #VERBOSE}..{@link #ASSERT} (same values as android.util.Log)
 */
public record LogEntry(long timestampMillis, int pid, int tid, int level, String tag, String message) {

    public static final int VERBOSE = 2;
    public static final int DEBUG = 3;
    public static final int INFO = 4;
    public static final int WARN = 5;
    public static final int ERROR = 6;
    public static final int ASSERT = 7;

    /** Single-letter form used by logcat: V D I W E A. */
    public char levelLetter() {
        return switch (level) {
            case VERBOSE -> 'V';
            case DEBUG -> 'D';
            case INFO -> 'I';
            case WARN -> 'W';
            case ERROR -> 'E';
            case ASSERT -> 'A';
            default -> '?';
        };
    }

    public static int levelFromLetter(char c) {
        return switch (c) {
            case 'V' -> VERBOSE;
            case 'D' -> DEBUG;
            case 'I' -> INFO;
            case 'W' -> WARN;
            case 'E', 'F' -> ERROR;   // 'F' (fatal) is reported by some logcat builds
            case 'A' -> ASSERT;
            default -> INFO;
        };
    }
}
