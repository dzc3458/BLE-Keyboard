package com.dzc.keyboard.core;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/**
 * The first one-finger tap's press is held through the double-tap window. A
 * nearby second touch that moves continues that SAME press as a drag: there
 * must be exactly one press and exactly one release, with the release only at
 * the end of the drag.
 */
public class TouchpadClickCycleTest {
    private static TouchpadClickCycle drag() {
        TouchpadClickCycle cycle = new TouchpadClickCycle();
        assertEquals(TouchpadClickCycle.Action.LEFT_PRESS, cycle.firstTapCompleted());
        assertEquals(TouchpadClickCycle.Action.NONE, cycle.secondTouchNearby());
        assertEquals(TouchpadClickCycle.Action.DRAG_START, cycle.startDragging());
        return cycle;
    }

    @Test
    public void nearbyMovingSecondTouchContinuesSingleHeldPressUntilDragEnds() {
        TouchpadClickCycle cycle = drag();
        assertEquals(TouchpadClickCycle.State.DRAGGING, cycle.getState());
        // No frame for second touch-down or drag threshold: only the end releases.
        assertEquals(TouchpadClickCycle.Action.NONE, cycle.windowExpired());
        assertEquals(TouchpadClickCycle.Action.NONE, cycle.secondTouchNearby());
        assertEquals(TouchpadClickCycle.Action.NONE, cycle.firstTapCompleted());
        assertEquals(TouchpadClickCycle.Action.DRAG_RELEASE, cycle.dragFinished());
        assertEquals(TouchpadClickCycle.State.IDLE, cycle.getState());
        assertEquals(TouchpadClickCycle.Action.NONE, cycle.dragFinished());
        assertEquals(TouchpadClickCycle.Action.NONE, cycle.windowExpired());
    }

    @Test
    public void secondTouchDownInsideWindowDoesNotEmitPressOrRelease() {
        TouchpadClickCycle cycle = new TouchpadClickCycle();
        assertEquals(TouchpadClickCycle.Action.LEFT_PRESS, cycle.firstTapCompleted());
        assertEquals(TouchpadClickCycle.State.FIRST_TAP_HELD, cycle.getState());
        assertEquals(TouchpadClickCycle.Action.NONE, cycle.secondTouchNearby());
        assertEquals(TouchpadClickCycle.State.SECOND_TOUCH_PENDING, cycle.getState());
        // A stale timer can no longer release the held click once the second touch is pending.
        assertEquals(TouchpadClickCycle.Action.NONE, cycle.windowExpired());
        assertEquals(TouchpadClickCycle.Action.DRAG_START, cycle.startDragging());
        assertEquals(TouchpadClickCycle.Action.DRAG_RELEASE, cycle.dragFinished());
    }

    @Test
    public void noSecondTouchWindowExpiryReleasesOnce() {
        TouchpadClickCycle cycle = new TouchpadClickCycle();
        assertEquals(TouchpadClickCycle.Action.LEFT_PRESS, cycle.firstTapCompleted());
        assertEquals(TouchpadClickCycle.Action.LEFT_RELEASE, cycle.windowExpired());
        assertEquals(TouchpadClickCycle.State.IDLE, cycle.getState());
        assertEquals(TouchpadClickCycle.Action.NONE, cycle.windowExpired());
        assertEquals(TouchpadClickCycle.Action.NONE, cycle.secondTouchNearby());
        assertEquals(TouchpadClickCycle.Action.NONE, cycle.dragFinished());
    }

    @Test
    public void farAwaySecondTouchReleasesFirstClickFirst() {
        TouchpadClickCycle cycle = new TouchpadClickCycle();
        assertEquals(TouchpadClickCycle.Action.LEFT_PRESS, cycle.firstTapCompleted());
        assertEquals(TouchpadClickCycle.Action.LEFT_RELEASE, cycle.secondTouchFarAway());
        assertEquals(TouchpadClickCycle.State.IDLE, cycle.getState());
        assertEquals(TouchpadClickCycle.Action.NONE, cycle.secondTouchFarAway());
        assertEquals(TouchpadClickCycle.Action.LEFT_PRESS, cycle.firstTapCompleted());
        assertEquals(TouchpadClickCycle.Action.LEFT_RELEASE, cycle.windowExpired());
    }

    @Test
    public void quickSecondTapWithoutMovingStillDoubleClicks() {
        TouchpadClickCycle cycle = new TouchpadClickCycle();
        assertEquals(TouchpadClickCycle.Action.LEFT_PRESS, cycle.firstTapCompleted());
        assertEquals(TouchpadClickCycle.Action.NONE, cycle.secondTouchNearby());
        assertEquals(TouchpadClickCycle.Action.DOUBLE_CLICK,
                cycle.secondTapFinishedWithoutMovement());
        assertEquals(TouchpadClickCycle.State.IDLE, cycle.getState());
        assertEquals(TouchpadClickCycle.Action.NONE, cycle.startDragging());
        assertEquals(TouchpadClickCycle.Action.NONE, cycle.dragFinished());
    }

    @Test
    public void pageSwitchCancelsHeldTapAndDragByReleasing() {
        TouchpadClickCycle heldTap = new TouchpadClickCycle();
        assertEquals(TouchpadClickCycle.Action.LEFT_PRESS, heldTap.firstTapCompleted());
        assertEquals(TouchpadClickCycle.Action.LEFT_RELEASE, heldTap.cancel());
        assertEquals(TouchpadClickCycle.Action.NONE, heldTap.cancel());

        TouchpadClickCycle drag = drag();
        assertEquals(TouchpadClickCycle.Action.DRAG_RELEASE, drag.cancel());
        assertEquals(TouchpadClickCycle.Action.NONE, drag.cancel());
        assertEquals(TouchpadClickCycle.Action.NONE, drag.dragFinished());
    }

    @Test
    public void secondFingerJoiningPendingSecondTapAbortsToOrdinaryClickRelease() {
        TouchpadClickCycle cycle = new TouchpadClickCycle();
        assertEquals(TouchpadClickCycle.Action.LEFT_PRESS, cycle.firstTapCompleted());
        assertEquals(TouchpadClickCycle.Action.NONE, cycle.secondTouchNearby());
        // releaseHeldClick covers cancel of either held state as well.
        assertEquals(TouchpadClickCycle.Action.LEFT_RELEASE, cycle.releaseHeldClick());
        assertEquals(TouchpadClickCycle.Action.NONE, cycle.releaseHeldClick());
    }
}
