package com.dzc.keyboard.core;

/**
 * Pure geometry rules for the laptop-style touchpad gesture model.
 */
public final class TouchpadGestures {
    /** One-finger travel in dp beyond which a pending tap becomes pointer drag. */
    public static final float TAP_SLOP_DP = 10f;
    /** Maximum duration for a one/two-finger tap. */
    public static final long TAP_TIMEOUT_MS = 450L;
    /** Two-finger vertical travel in dp that produces one wheel notch. */
    public static final float WHEEL_STEP_DP = 20f;
    /** Maximum wheel notches in one CH9329 relative mouse frame. */
    public static final int MAX_WHEEL_DELTA = 8;
    /** Maximum screen distance in dp between two taps that form a double-tap-and-drag. */
    public static final float DOUBLE_TAP_DISTANCE_DP = 36f;
    /** Maximum delay in ms between the first lift and second down for double-tap-and-drag. */
    public static final long DOUBLE_TAP_TIMEOUT_MS = 200L;
    /** Second finger movement in dp that turns a pending nearby second tap into a drag. */
    public static final float DRAG_START_SLOP_DP = 6f;

    private TouchpadGestures() {
    }

    /**
     * Converts finger travel into wheel notches using natural touchpad
     * direction: fingers moving down scroll toward earlier content (CH9329
     * positive wheel), fingers moving up scroll toward later content.
     */
    public static int wheelDeltaForFingerMovement(float dyPixels, float wheelStepPx) {
        if (wheelStepPx <= 0f || dyPixels == 0f) {
            return 0;
        }
        return clampWheel(Math.round(dyPixels / wheelStepPx));
    }

    public static int clampWheel(int delta) {
        return Math.max(-MAX_WHEEL_DELTA, Math.min(MAX_WHEEL_DELTA, delta));
    }

    /** Whether a second tap-down is close enough in space and time to the previous tap. */
    public static boolean isDoubleTapCandidate(float firstX, float firstY, long firstLiftTime,
                                                float secondX, float secondY, long secondDownTime,
                                                float distancePx, long timeoutMs) {
        if (secondDownTime < firstLiftTime) {
            return false;
        }
        long gap = secondDownTime - firstLiftTime;
        if (gap > timeoutMs) {
            return false;
        }
        float dx = secondX - firstX;
        float dy = secondY - firstY;
        return dx * dx + dy * dy <= distancePx * distancePx;
    }

    /** True once the second touch has moved far enough to count as a drag. */
    public static boolean exceedsDragStartSlop(float totalDx, float totalDy, float slopPx) {
        return Math.abs(totalDx) > slopPx || Math.abs(totalDy) > slopPx;
    }

    /** Arranges a two-character Chinese button label vertically, one character per line. */
    public static String verticalLabel(String label) {
        if (label == null || label.length() <= 1) {
            return label == null ? "" : label;
        }
        StringBuilder out = new StringBuilder(label.length() * 2 - 1);
        for (int i = 0; i < label.length(); i++) {
            if (i > 0) {
                out.append('\n');
            }
            out.append(label.charAt(i));
        }
        return out.toString();
    }
}
