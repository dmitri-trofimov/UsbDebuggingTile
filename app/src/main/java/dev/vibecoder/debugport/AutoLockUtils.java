package dev.vibecoder.debugport;

import android.os.SystemClock;

import java.util.Locale;

/**
 * Common formatting and arithmetic utility methods for auto-lock timers.
 */
public final class AutoLockUtils {

    private AutoLockUtils() {
    }

    /**
     * Formats timeout minutes into readable text (e.g. "1 hour", "2 hours", "10 min").
     */
    public static String formatTimeout(int minutes) {
        if (minutes == 60) return "1 hour";
        if (minutes > 60 && minutes % 60 == 0) return (minutes / 60) + " hours";
        return minutes + " min";
    }

    /**
     * Formats timeout minutes into compact short badge text (e.g. "1h", "2h", "10m").
     */
    public static String formatTimeoutShort(int minutes) {
        if (minutes >= 60 && minutes % 60 == 0) return (minutes / 60) + "h";
        return minutes + "m";
    }

    /**
     * Formats countdown seconds into hh:mm:ss or mm:ss format.
     */
    public static String formatRemainingTime(int remainingSeconds) {
        if (remainingSeconds < 0) return "0:00";
        int hours = remainingSeconds / 3600;
        int minutes = (remainingSeconds % 3600) / 60;
        int seconds = remainingSeconds % 60;
        return hours > 0
                ? String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
                : String.format(Locale.US, "%d:%02d", minutes, seconds);
    }

    /**
     * Maps a slider index to timeout minutes with boundary clamping.
     */
    public static int getTimeoutForIndex(int[] options, int index) {
        if (options == null || options.length == 0) return 0;
        if (index < 0) return options[0];
        if (index >= options.length) return options[options.length - 1];
        return options[index];
    }

    /**
     * Looks up the slider index corresponding to a timeout duration with fallback.
     */
    public static int getIndexForTimeout(int[] options, int minutes, int defaultIndex) {
        if (options == null) return defaultIndex;
        for (int i = 0; i < options.length; i++) {
            if (options[i] == minutes) return i;
        }
        return defaultIndex;
    }

    /**
     * Calculates remaining milliseconds from an elapsed realtime deadline.
     * Returns:
     *   > 0 : active countdown milliseconds
     *   == 0: countdown has expired
     *   < 0 : invalid or clock jump exceeded
     */
    public static long calculateRemainingMillis(long triggerElapsedRealtime, long maxValidMillis) {
        return calculateRemainingMillis(triggerElapsedRealtime, SystemClock.elapsedRealtime(), maxValidMillis);
    }

    /**
     * Calculates remaining milliseconds from an explicit elapsed realtime deadline and current time.
     */
    public static long calculateRemainingMillis(long triggerElapsedRealtime, long nowElapsedRealtime, long maxValidMillis) {
        if (triggerElapsedRealtime <= 0) return -1L;
        long diff = triggerElapsedRealtime - nowElapsedRealtime;
        if (diff > maxValidMillis) {
            return -1L;
        }
        return Math.max(0L, diff);
    }

    /**
     * Converts remaining milliseconds to ceiling seconds while preserving negative/zero sentinels.
     */
    public static int millisToCeilSeconds(long remainingMillis) {
        if (remainingMillis < 0L) return -1;
        if (remainingMillis == 0L) return 0;
        return (int) ((remainingMillis + 999L) / 1000L);
    }

    /**
     * Calculates remaining seconds from an elapsed realtime deadline with ceiling division.
     * Returns:
     *   > 0 : active countdown seconds
     *   == 0: countdown has expired
     *   < 0 : invalid or clock jump exceeded
     */
    public static int calculateRemainingSeconds(long triggerElapsedRealtime, long maxValidMillis) {
        return calculateRemainingSeconds(triggerElapsedRealtime, SystemClock.elapsedRealtime(), maxValidMillis);
    }

    /**
     * Calculates remaining seconds from an explicit elapsed realtime deadline and current time.
     */
    public static int calculateRemainingSeconds(long triggerElapsedRealtime, long nowElapsedRealtime, long maxValidMillis) {
        return millisToCeilSeconds(calculateRemainingMillis(triggerElapsedRealtime, nowElapsedRealtime, maxValidMillis));
    }

    /**
     * Formats an IPv4 or IPv6 host address for ADB connections, stripping interface scope IDs
     * (e.g. %wlan0) and enclosing IPv6 addresses in square brackets.
     */
    public static String formatHostAddress(String ip) {
        if (ip == null || ip.isEmpty()) return ip;
        String formatted = ip.trim();
        if (formatted.contains(":")) {
            int scopeIdx = formatted.indexOf('%');
            if (scopeIdx > 0) {
                if (formatted.startsWith("[") && formatted.endsWith("]")) {
                    formatted = formatted.substring(0, scopeIdx) + "]";
                } else if (!formatted.startsWith("[")) {
                    formatted = formatted.substring(0, scopeIdx);
                }
            }
            if (!formatted.startsWith("[")) {
                formatted = "[" + formatted + "]";
            }
        }
        return formatted;
    }
}
