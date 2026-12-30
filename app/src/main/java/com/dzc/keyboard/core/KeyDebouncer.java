package com.dzc.keyboard.core;

import java.util.HashMap;
import java.util.Map;

/**
 * Per-key leading-edge debounce for touch presses.
 *
 * The first press is accepted immediately. Further DOWN attempts for the same
 * key within the interval are ignored; other keys have independent timers.
 * Releases are never delayed or blocked here, so a key can never be held by
 * the debounce logic.
 */
public final class KeyDebouncer {
    /** 40 ms covers several touch-scan frames while staying imperceptible for typing. */
    public static final long DEFAULT_INTERVAL_MS = 40L;

    private final long intervalMs;
    private final Map<String, Long> lastAcceptedDownMs = new HashMap<>();

    public KeyDebouncer() {
        this(DEFAULT_INTERVAL_MS);
    }

    public KeyDebouncer(long intervalMs) {
        if (intervalMs < 0) {
            throw new IllegalArgumentException("intervalMs must be >= 0");
        }
        this.intervalMs = intervalMs;
    }

    /**
     * @param nowMs event time in milliseconds, e.g. MotionEvent.getEventTime()
     * @return true when this DOWN should be processed
     */
    public boolean allowDown(String keyId, long nowMs) {
        if (keyId == null) {
            return false;
        }
        Long last = lastAcceptedDownMs.get(keyId);
        if (last != null && nowMs >= last && nowMs - last < intervalMs) {
            return false;
        }
        lastAcceptedDownMs.put(keyId, nowMs);
        return true;
    }

    /** Clears all per-key timers, e.g. after losing window focus. */
    public void reset() {
        lastAcceptedDownMs.clear();
    }
}
