package com.dzc.keyboard.core;

/**
 * Pure state machine for the touchpad's left-button click/tap-and-drag cycle.
 *
 * <p>The first one-finger tap lift does NOT immediately send a release: the
 * left button stays pressed while waiting for a nearby second touch inside
 * the double-tap window. If a nearby second touch arrives, its pending release
 * stays cancelled while the second finger rests. If the second finger then
 * moves, the already-held press continues as a drag: no extra press and never
 * a release in between. Once the drag arrives its end releases the button.</p>
 *
 * <p>If the window expires, a far-away touch starts first, or the second touch
 * never moves and lifts, the machine completes the ordinary click(s). The
 * caller sends those frames at the moment the action is returned.</p>
 */
public final class TouchpadClickCycle {
    public enum State {
        IDLE,
        /** First tap was pressed and its release is withheld for the window. */
        FIRST_TAP_HELD,
        /** Nearby second touch is down inside the window; waiting for movement. */
        SECOND_TOUCH_PENDING,
        /** Second touch moved: the same held press is continuing as a drag. */
        DRAGGING
    }

    public enum Action {
        NONE,
        /** Send the first left-button press; its release stays pending. */
        LEFT_PRESS,
        /** Complete the held first click: send the left-button release. */
        LEFT_RELEASE,
        /** The held press is now a drag; do not send a frame for this transition. */
        DRAG_START,
        /** Drag ended: send the left-button release once. */
        DRAG_RELEASE,
        /** Second nearby tap lifted without moving: finish the first click, then a fresh second click pair. */
        DOUBLE_CLICK
    }

    private State state = State.IDLE;

    public State getState() {
        return state;
    }

    /** The first one-finger tap lifted within the tap timeout. */
    public Action firstTapCompleted() {
        if (state != State.IDLE) {
            return Action.NONE;
        }
        state = State.FIRST_TAP_HELD;
        return Action.LEFT_PRESS;
    }

    /** A nearby second touch-down arrived before the window expired; no wire frame yet. */
    public Action secondTouchNearby() {
        if (state != State.FIRST_TAP_HELD) {
            return Action.NONE;
        }
        state = State.SECOND_TOUCH_PENDING;
        return Action.NONE;
    }

    /** Second nearby touch went past the drag threshold: continue the held press as a drag. */
    public Action startDragging() {
        if (state != State.SECOND_TOUCH_PENDING && state != State.FIRST_TAP_HELD) {
            return Action.NONE;
        }
        state = State.DRAGGING;
        return Action.DRAG_START;
    }

    /** Second nearby tap lifted without sliding past the drag threshold: ordinary double-click. */
    public Action secondTapFinishedWithoutMovement() {
        if (state != State.SECOND_TOUCH_PENDING && state != State.FIRST_TAP_HELD) {
            return Action.NONE;
        }
        state = State.IDLE;
        return Action.DOUBLE_CLICK;
    }

    /**
     * Releases a click that is held either while waiting for the second touch
     * or while the second touch is pending without having moved yet.
     */
    public Action releaseHeldClick() {
        if (state != State.FIRST_TAP_HELD && state != State.SECOND_TOUCH_PENDING) {
            return Action.NONE;
        }
        state = State.IDLE;
        return Action.LEFT_RELEASE;
    }

    /** A second finger joined/other non-drag condition while second touch was pending. */
    public Action secondTouchAborted() {
        if (state != State.SECOND_TOUCH_PENDING) {
            return Action.NONE;
        }
        state = State.IDLE;
        return Action.LEFT_RELEASE;
    }

    /** A new touch arrived far away while a click was still on hold: release it first. */
    public Action secondTouchFarAway() {
        if (state != State.FIRST_TAP_HELD) {
            return Action.NONE;
        }
        state = State.IDLE;
        return Action.LEFT_RELEASE;
    }

    /** Double-tap window expired with no nearby second touch: an ordinary single click. */
    public Action windowExpired() {
        return secondTouchFarAway();
    }

    /** The dragging finger (or the gesture itself) ended; release the held left button. */
    public Action dragFinished() {
        if (state != State.DRAGGING) {
            return Action.NONE;
        }
        state = State.IDLE;
        return Action.DRAG_RELEASE;
    }

    /** Page switch, focus loss, input disable: release whatever tap/drag is still held. */
    public Action cancel() {
        if (state == State.FIRST_TAP_HELD || state == State.SECOND_TOUCH_PENDING) {
            state = State.IDLE;
            return Action.LEFT_RELEASE;
        }
        if (state == State.DRAGGING) {
            state = State.IDLE;
            return Action.DRAG_RELEASE;
        }
        return Action.NONE;
    }
}
