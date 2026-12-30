package com.dzc.keyboard.ui;

import android.annotation.SuppressLint;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.MotionEvent;

import androidx.appcompat.widget.AppCompatTextView;

import com.dzc.keyboard.core.TouchpadGestures;
import com.dzc.keyboard.core.TouchpadClickCycle;

/**
 * Laptop-style touchpad gestures in a single control:
 *   - one-finger slide: move the pointer (raw pixel deltas go to the Activity);
 *   - one-finger tap: left click. The first tap press is held for the
 *     double-tap window before its release is sent;
 *   - two-finger tap: right click;
 *   - two-finger vertical slide: wheel up/down (natural touchpad direction);
 *   - one-finger second quick nearby touch-down: cancel the pending release
 *     and keep the already-held left button down while moving, then release
 *     only when the dragging finger lifts. No release is sent between the two
 *     touches, so the host sees one continuous press → moves → release.
 *
 * The touchpad itself never sends the left/right physical-button state; it
 * reports click-cycle callbacks to the Activity, which owns the wire frames.
 */
public final class MouseTouchpadView extends AppCompatTextView {
    public interface MoveListener {
        /** One-finger pointer movement. */
        void onTouchpadMove(float dxPixels, float dyPixels);

        /** A completed two-finger right tap (press then release). */
        void onTouchpadTap(boolean secondary);

        /** Two-finger vertical wheel gesture. Positive = wheel up / previous page. */
        void onTouchpadWheel(int wheelDelta);

        /**
         * A one-finger left tap lifted. The host must send a left-button press
         * now, but hold its release until either {@link #onTouchpadLeftTapRelease()}
         * (window expired / a far touch arrived) or a drag starts and ends.
         */
        void onTouchpadLeftTapHold();

        /** The double-tap window expired or another touch started: send the held release. */
        void onTouchpadLeftTapRelease();

        /** Second quick tap lifted without dragging: finish the first click and send a second click. */
        void onTouchpadDoubleTap();

        /**
         * The nearby second touch-down arrived inside the window. The first
         * press is already held on the host. Once the second finger moves past
         * the threshold, this promotes that held press into a drag and must NOT
         * send another press or a release.
         */
        void onTouchpadDragStart();

        /** Dragging finger lifted/cancelled: now (and only now) send the left release. */
        void onTouchpadDragEnd();
    }

    private static final int GESTURE_NONE = 0;
    private static final int GESTURE_ONE_PENDING = 1;
    private static final int GESTURE_ONE_DRAG = 2;
    private static final int GESTURE_TWO_PENDING = 3;
    private static final int GESTURE_TWO_SCROLL = 4;
    private static final int GESTURE_IGNORE = 5;
    private static final int GESTURE_SECOND_TAP_PENDING = 6;
    private static final int GESTURE_DRAGGING = 7;

    private MoveListener listener;
    private boolean inputEnabled = true;
    private int gesture = GESTURE_NONE;
    private int activePointerId = MotionEvent.INVALID_POINTER_ID;
    private float lastX;
    private float lastY;
    private float downX;
    private float downY;
    private long downTime;
    private float twoLastX;
    private float twoLastY;
    private float twoDownX;
    private float twoDownY;
    private boolean oneOfTwoLifted;
    private float liftedRemainderX;
    private float liftedRemainderY;
    private int liftedRemainderPointerId = MotionEvent.INVALID_POINTER_ID;
    private float wheelRemainder;
    private float secondDownX;
    private float secondDownY;

    /** Timing/action owner for the tap press → window → drag → release cycle. */
    private final TouchpadClickCycle clickCycle = new TouchpadClickCycle();
    private final Handler handler = new Handler(Looper.getMainLooper());
    /** Location/time of the first tap whose release is being withheld. */
    private float lastTapX;
    private float lastTapY;
    private long lastTapLiftTime;
    /** Looper time when the withheld first-tap release becomes an ordinary click. */
    private long leftTapWindowDeadlineMs;
    /** First-tap lift time on the uptime clock, used for the ongoing window check. */
    private long lastTapLiftUptimeMs;
    /** True if a second finger joined a drag while the left button was held. */
    private boolean dragButtonHeld;

    private final float tapSlopPx;
    private final float wheelStepPx;
    private final float doubleTapDistancePx;
    private final float dragStartSlopPx;
    private final Runnable leftTapWindowExpired = this::onLeftTapWindowExpired;

    public MouseTouchpadView(Context context) {
        super(context);
        setClickable(true);
        setFocusable(true);
        tapSlopPx = dp(TouchpadGestures.TAP_SLOP_DP);
        wheelStepPx = dp(TouchpadGestures.WHEEL_STEP_DP);
        doubleTapDistancePx = dp(TouchpadGestures.DOUBLE_TAP_DISTANCE_DP);
        dragStartSlopPx = dp(TouchpadGestures.DRAG_START_SLOP_DP);
    }

    public void setMoveListener(MoveListener listener) {
        this.listener = listener;
    }

    /** When disabled, touch events end any active drag without recording tap candidates. */
    public void setInputEnabled(boolean enabled) {
        if (enabled == inputEnabled) {
            return;
        }
        inputEnabled = enabled;
        if (!enabled) {
            cancelGesture();
        }
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }

    private void resetGesture() {
        gesture = GESTURE_NONE;
        activePointerId = MotionEvent.INVALID_POINTER_ID;
        wheelRemainder = 0f;
        oneOfTwoLifted = false;
        liftedRemainderPointerId = MotionEvent.INVALID_POINTER_ID;
        dragButtonHeld = false;
    }

    private void onLeftTapWindowExpired() {
        if (clickCycle.windowExpired() == TouchpadClickCycle.Action.LEFT_RELEASE
                && listener != null) {
            listener.onTouchpadLeftTapRelease();
        }
    }

    /** Ends local gestures without sending; the host clears its held mouse state separately. */
    public void cancelGesture() {
        handler.removeCallbacks(leftTapWindowExpired);
        clickCycle.cancel();
        resetGesture();
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (!inputEnabled) {
            return true;
        }
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                resetGesture();
                activePointerId = event.getPointerId(0);
                lastX = event.getX(0);
                lastY = event.getY(0);
                downX = lastX;
                downY = lastY;
                downTime = event.getEventTime();
                boolean waitingForSecondTap =
                        clickCycle.getState() == TouchpadClickCycle.State.FIRST_TAP_HELD;
                // Check the real elapsed time as well as the event timestamps.
                // The event clock can differ from uptime by a small offset on
                // some devices; once the window has elapsed it must never drag.
                long nowUptime = SystemClock.uptimeMillis();
                boolean secondTapWithinWindow = waitingForSecondTap
                        && nowUptime <= leftTapWindowDeadlineMs;
                boolean secondTapNearby = secondTapWithinWindow
                        && TouchpadGestures.isDoubleTapCandidate(
                                lastTapX, lastTapY, lastTapLiftUptimeMs,
                                downX, downY, nowUptime,
                                doubleTapDistancePx, TouchpadGestures.DOUBLE_TAP_TIMEOUT_MS);
                if (secondTapNearby) {
                    // The nearby second touch cancels the first tap's pending
                    // release, but do not drag yet: wait for movement past the
                    // drag threshold so an ordinary quick double-click still
                    // releases the first click and sends a fresh second pair.
                    handler.removeCallbacks(leftTapWindowExpired);
                    TouchpadClickCycle.Action action = clickCycle.secondTouchNearby();
                    lastTapX = 0f;
                    lastTapY = 0f;
                    lastTapLiftTime = 0L;
                    if (action == TouchpadClickCycle.Action.NONE) {
                        gesture = GESTURE_SECOND_TAP_PENDING;
                        secondDownX = downX;
                        secondDownY = downY;
                    }
                } else {
                    if (waitingForSecondTap) {
                        // This touch is too far away or arrived after the
                        // window: close the ordinary first click first.
                        handler.removeCallbacks(leftTapWindowExpired);
                        if (clickCycle.secondTouchFarAway()
                                == TouchpadClickCycle.Action.LEFT_RELEASE && listener != null) {
                            listener.onTouchpadLeftTapRelease();
                        }
                    }
                    gesture = GESTURE_ONE_PENDING;
                }
                if (getParent() != null) {
                    getParent().requestDisallowInterceptTouchEvent(true);
                }
                return true;
            }

            case MotionEvent.ACTION_POINTER_DOWN: {
                if (gesture == GESTURE_DRAGGING) {
                    // Another finger during a drag: stop only the pointer move
                    // but end the drag through the normal UP/CANCEL path, never
                    // leaving the left button stuck down.
                    gesture = GESTURE_IGNORE;
                    activePointerId = MotionEvent.INVALID_POINTER_ID;
                    dragButtonHeld = true;
                    return true;
                }
                if (gesture == GESTURE_SECOND_TAP_PENDING) {
                    // A second finger joined while the nearby retouch was still
                    // waiting to become a drag: give up the drag and close the
                    // held first click normally so the left button cannot stick.
                    gesture = GESTURE_IGNORE;
                    activePointerId = MotionEvent.INVALID_POINTER_ID;
                    if (clickCycle.secondTouchAborted()
                            == TouchpadClickCycle.Action.LEFT_RELEASE && listener != null) {
                        listener.onTouchpadLeftTapRelease();
                    }
                    return true;
                }
                if (gesture == GESTURE_ONE_PENDING && event.getPointerCount() == 2) {
                    // A second finger arrived before the first moved beyond
                    // tap slop: from here the gesture is right-tap or wheel only.
                    gesture = GESTURE_TWO_PENDING;
                    twoDownX = (event.getX(0) + event.getX(1)) * 0.5f;
                    twoDownY = (event.getY(0) + event.getY(1)) * 0.5f;
                    twoLastX = twoDownX;
                    twoLastY = twoDownY;
                    wheelRemainder = 0f;
                    oneOfTwoLifted = false;
                    activePointerId = MotionEvent.INVALID_POINTER_ID;
                } else {
                    // A third finger, or a second finger during a one-finger
                    // drag: ignore the rest of this gesture until all lift.
                    gesture = GESTURE_IGNORE;
                    activePointerId = MotionEvent.INVALID_POINTER_ID;
                }
                return true;
            }

            case MotionEvent.ACTION_MOVE: {
                if (gesture == GESTURE_DRAGGING) {
                    if (event.getPointerCount() != 1
                            || activePointerId == MotionEvent.INVALID_POINTER_ID) {
                        return true;
                    }
                    int index = event.findPointerIndex(activePointerId);
                    if (index < 0) {
                        return true;
                    }
                    float x = event.getX(index);
                    float y = event.getY(index);
                    float dx = x - lastX;
                    float dy = y - lastY;
                    lastX = x;
                    lastY = y;
                    if (listener != null && (dx != 0f || dy != 0f)) {
                        listener.onTouchpadMove(dx, dy);
                    }
                    return true;
                }
                if (gesture == GESTURE_SECOND_TAP_PENDING) {
                    if (event.getPointerCount() != 1
                            || activePointerId == MotionEvent.INVALID_POINTER_ID) {
                        return true;
                    }
                    int index = event.findPointerIndex(activePointerId);
                    if (index < 0) {
                        return true;
                    }
                    float x = event.getX(index);
                    float y = event.getY(index);
                    float totalDx = x - secondDownX;
                    float totalDy = y - secondDownY;
                    if (!TouchpadGestures.exceedsDragStartSlop(
                            totalDx, totalDy, dragStartSlopPx)) {
                        return true;
                    }
                    // Promote the still-held first press into a drag. No wire
                    // frame is sent for onTouchpadDragStart itself; the first
                    // movement frame carries the full travel from second-down.
                    if (clickCycle.startDragging() == TouchpadClickCycle.Action.DRAG_START) {
                        gesture = GESTURE_DRAGGING;
                        dragButtonHeld = true;
                        lastX = secondDownX;
                        lastY = secondDownY;
                        if (listener != null) {
                            listener.onTouchpadDragStart();
                        }
                    } else {
                        return true;
                    }
                }
                if (gesture == GESTURE_DRAGGING) {
                    // The movement event that crossed the drag threshold becomes
                    // the first pointer move; lastX/lastY were just reset to the
                    // second touch-down above.
                    int index = event.findPointerIndex(activePointerId);
                    if (index < 0) {
                        return true;
                    }
                    float x = event.getX(index);
                    float y = event.getY(index);
                    float dx = x - lastX;
                    float dy = y - lastY;
                    lastX = x;
                    lastY = y;
                    if (listener != null && (dx != 0f || dy != 0f)) {
                        listener.onTouchpadMove(dx, dy);
                    }
                    return true;
                }
                if (gesture == GESTURE_ONE_PENDING || gesture == GESTURE_ONE_DRAG) {
                    if (event.getPointerCount() != 1
                            || activePointerId == MotionEvent.INVALID_POINTER_ID) {
                        return true;
                    }
                    int index = event.findPointerIndex(activePointerId);
                    if (index < 0) {
                        return true;
                    }
                    float x = event.getX(index);
                    float y = event.getY(index);
                    if (gesture == GESTURE_ONE_PENDING) {
                        if (Math.abs(x - downX) <= tapSlopPx
                                && Math.abs(y - downY) <= tapSlopPx) {
                            return true;
                        }
                        gesture = GESTURE_ONE_DRAG;
                        lastX = downX;
                        lastY = downY;
                    }
                    float dx = x - lastX;
                    float dy = y - lastY;
                    lastX = x;
                    lastY = y;
                    if (listener != null && (dx != 0f || dy != 0f)) {
                        listener.onTouchpadMove(dx, dy);
                    }
                    return true;
                }
                if (gesture == GESTURE_TWO_PENDING || gesture == GESTURE_TWO_SCROLL) {
                    if (oneOfTwoLifted) {
                        // One of the two fingers lifted while a two-finger tap
                        // was still possible. Follow the remaining finger only
                        // long enough to detect drift beyond tap slop.
                        int index = liftedRemainderPointerId == MotionEvent.INVALID_POINTER_ID
                                ? -1 : event.findPointerIndex(liftedRemainderPointerId);
                        if (index < 0) {
                            return true;
                        }
                        float totalX = event.getX(index) - liftedRemainderX;
                        float totalY = event.getY(index) - liftedRemainderY;
                        if (Math.abs(totalX) > tapSlopPx || Math.abs(totalY) > tapSlopPx) {
                            gesture = GESTURE_IGNORE;
                        }
                        return true;
                    }
                    if (event.getPointerCount() < 2) {
                        return true;
                    }
                    float avgX = (event.getX(0) + event.getX(1)) * 0.5f;
                    float avgY = (event.getY(0) + event.getY(1)) * 0.5f;
                    float dx = avgX - twoLastX;
                    float dy = avgY - twoLastY;
                    twoLastX = avgX;
                    twoLastY = avgY;
                    if (gesture == GESTURE_TWO_PENDING) {
                        float totalDx = avgX - twoDownX;
                        float totalDy = avgY - twoDownY;
                        if (Math.abs(totalDx) <= tapSlopPx
                                && Math.abs(totalDy) <= tapSlopPx) {
                            return true;
                        }
                        if (Math.abs(totalDy) <= Math.abs(totalDx)) {
                            // Mostly horizontal: not a vertical wheel gesture.
                            gesture = GESTURE_IGNORE;
                            return true;
                        }
                        gesture = GESTURE_TWO_SCROLL;
                        // Include the travel that crossed touch slop so slow
                        // two-finger movement feels responsive.
                        wheelRemainder = totalDy;
                    } else {
                        wheelRemainder += dy;
                    }
                    // Fingers down → positive CH9329 wheel (scroll up);
                    // fingers up → negative wheel (scroll down).
                    int steps = (int) (wheelRemainder / wheelStepPx);
                    if (steps != 0) {
                        wheelRemainder -= steps * wheelStepPx;
                        int delta = TouchpadGestures.clampWheel(steps);
                        if (delta != 0 && listener != null) {
                            listener.onTouchpadWheel(delta);
                        }
                    }
                }
                return true;
            }

            case MotionEvent.ACTION_POINTER_UP: {
                if (gesture == GESTURE_TWO_PENDING) {
                    // Keep the tap pending until the last finger lifts. Track
                    // the remaining finger to cancel if it starts drifting.
                    oneOfTwoLifted = true;
                    int leavingIndex = event.getActionIndex();
                    int remainingIndex = leavingIndex == 0 ? 1 : 0;
                    if (remainingIndex >= 0 && remainingIndex < event.getPointerCount()) {
                        liftedRemainderPointerId = event.getPointerId(remainingIndex);
                        liftedRemainderX = event.getX(remainingIndex);
                        liftedRemainderY = event.getY(remainingIndex);
                    }
                } else if (gesture == GESTURE_TWO_SCROLL) {
                    // Lifting one finger mid-scroll ends the wheel gesture; the
                    // remaining finger must not move the pointer or tap.
                    gesture = GESTURE_IGNORE;
                }
                return true;
            }

            case MotionEvent.ACTION_UP: {
                long elapsed = event.getEventTime() - downTime;
                if (gesture == GESTURE_DRAGGING) {
                    dragButtonHeld = false;
                    finishDragCycle();
                } else if (listener != null) {
                    if (gesture == GESTURE_ONE_PENDING
                            && elapsed <= TouchpadGestures.TAP_TIMEOUT_MS) {
                        if (clickCycle.firstTapCompleted()
                                == TouchpadClickCycle.Action.LEFT_PRESS) {
                            // Send only the press now. The release is withheld
                            // while waiting for a nearby second touch.
                            lastTapX = downX;
                            lastTapY = downY;
                            lastTapLiftTime = event.getEventTime();
                            listener.onTouchpadLeftTapHold();
                            removeCallbacks(leftTapWindowExpired);
                            long uptimeNow = SystemClock.uptimeMillis();
                            lastTapLiftUptimeMs = uptimeNow;
                            leftTapWindowDeadlineMs = uptimeNow
                                    + TouchpadGestures.DOUBLE_TAP_TIMEOUT_MS;
                            handler.removeCallbacks(leftTapWindowExpired);
                            handler.postDelayed(leftTapWindowExpired,
                                    TouchpadGestures.DOUBLE_TAP_TIMEOUT_MS);
                        }
                    } else if (gesture == GESTURE_TWO_PENDING
                            && elapsed <= TouchpadGestures.TAP_TIMEOUT_MS) {
                        listener.onTouchpadTap(true);
                    } else if (gesture == GESTURE_SECOND_TAP_PENDING
                            && elapsed <= TouchpadGestures.TAP_TIMEOUT_MS) {
                        if (clickCycle.secondTapFinishedWithoutMovement()
                                == TouchpadClickCycle.Action.DOUBLE_CLICK) {
                            // Finish the withheld first click, then perform the
                            // second click as its own press/release pair.
                            listener.onTouchpadDoubleTap();
                        }
                    } else if (gesture == GESTURE_SECOND_TAP_PENDING
                            && elapsed > TouchpadGestures.TAP_TIMEOUT_MS) {
                        // Too long to be a tap: finish it as an ordinary held
                        // click release, never leaving the second touch pending.
                        if (clickCycle.secondTouchAborted()
                                == TouchpadClickCycle.Action.LEFT_RELEASE) {
                            listener.onTouchpadLeftTapRelease();
                        }
                    }
                }
                if (gesture == GESTURE_IGNORE && dragButtonHeld) {
                    dragButtonHeld = false;
                    finishDragCycle();
                }
                resetGesture();
                performClick();
                return true;
            }

            case MotionEvent.ACTION_CANCEL:
                if (dragButtonHeld) {
                    dragButtonHeld = false;
                    finishDragCycle();
                } else if (gesture == GESTURE_SECOND_TAP_PENDING
                        && clickCycle.secondTouchAborted()
                        == TouchpadClickCycle.Action.LEFT_RELEASE && listener != null) {
                    listener.onTouchpadLeftTapRelease();
                }
                resetGesture();
                return true;

            default:
                return super.onTouchEvent(event);
        }
    }

    /** Completes a drag whose press began as a withheld first-tap click. */
    private void finishDragCycle() {
        if (clickCycle.dragFinished() == TouchpadClickCycle.Action.DRAG_RELEASE
                && listener != null) {
            listener.onTouchpadDragEnd();
        }
    }

    @Override
    public boolean performClick() {
        super.performClick();
        return true;
    }
}
