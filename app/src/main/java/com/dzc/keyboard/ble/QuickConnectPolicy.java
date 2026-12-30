package com.dzc.keyboard.ble;

/**
 * Timing rules for quick reconnect. Kept as pure functions so the 90-second
 * window and LED-like flashing can be unit tested without Android.
 */
public final class QuickConnectPolicy {
    /** Total time budget for repeatedly trying to connect to the chosen device. */
    public static final long WINDOW_MS = 90_000L;
    /** Abort a hanging GATT connect / service discovery attempt and try again. */
    public static final long ATTEMPT_TIMEOUT_MS = 1_200L;
    /** Give a freshly established link a little longer to finish discovery and selection. */
    public static final long ESTABLISH_TIMEOUT_MS = 3_000L;
    /** Pause between a failed/timed-out attempt and the next connectGatt(). */
    public static final long RETRY_DELAY_MS = 160L;
    /** Half-period of the red/green toolbar flash. */
    public static final long FLASH_INTERVAL_MS = 180L;

    private QuickConnectPolicy() {
    }

    public static boolean isWithinWindow(long startedAtUptimeMs, long nowUptimeMs) {
        return startedAtUptimeMs > 0L && nowUptimeMs >= startedAtUptimeMs
                && nowUptimeMs - startedAtUptimeMs < WINDOW_MS;
    }

    public static long remainingMs(long startedAtUptimeMs, long nowUptimeMs) {
        if (startedAtUptimeMs <= 0L || nowUptimeMs < startedAtUptimeMs) {
            return WINDOW_MS;
        }
        return Math.max(0L, WINDOW_MS - (nowUptimeMs - startedAtUptimeMs));
    }

    /** True on the green half of each flash when starting from red. */
    public static boolean isGreenPhase(long startedAtUptimeMs, long nowUptimeMs) {
        if (nowUptimeMs <= startedAtUptimeMs) {
            return false;
        }
        long elapsed = nowUptimeMs - startedAtUptimeMs;
        return ((elapsed / FLASH_INTERVAL_MS) % 2L) == 1L;
    }
}
