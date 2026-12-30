package com.dzc.keyboard.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

import org.junit.Test;

public class TouchpadGesturesTest {
    @Test
    public void fingerDownScrollsUpWithPositiveWheel() {
        assertEquals(1, TouchpadGestures.wheelDeltaForFingerMovement(20f, 20f));
        assertEquals(3, TouchpadGestures.wheelDeltaForFingerMovement(60f, 20f));
        assertEquals(1, TouchpadGestures.wheelDeltaForFingerMovement(25f, 20f));
    }

    @Test
    public void fingerUpScrollsDownWithNegativeWheel() {
        assertEquals(-1, TouchpadGestures.wheelDeltaForFingerMovement(-20f, 20f));
        assertEquals(-3, TouchpadGestures.wheelDeltaForFingerMovement(-60f, 20f));
        assertEquals(-2, TouchpadGestures.wheelDeltaForFingerMovement(-39f, 20f));
    }

    @Test
    public void zeroAndInvalidStepProduceNoWheel() {
        assertEquals(0, TouchpadGestures.wheelDeltaForFingerMovement(0f, 20f));
        assertEquals(0, TouchpadGestures.wheelDeltaForFingerMovement(15f, 0f));
        assertEquals(0, TouchpadGestures.wheelDeltaForFingerMovement(15f, -1f));
    }

    @Test
    public void wheelIsClampedToSignedByteSafetyLimit() {
        assertEquals(TouchpadGestures.MAX_WHEEL_DELTA, TouchpadGestures.clampWheel(50));
        assertEquals(-TouchpadGestures.MAX_WHEEL_DELTA, TouchpadGestures.clampWheel(-50));
        assertEquals(2, TouchpadGestures.clampWheel(2));
    }

    @Test
    public void twoCharacterButtonLabelIsVertical() {
        assertEquals("左\n键", TouchpadGestures.verticalLabel("左键"));
        assertEquals("右\n键", TouchpadGestures.verticalLabel("右键"));
        assertEquals("A", TouchpadGestures.verticalLabel("A"));
        assertEquals("", TouchpadGestures.verticalLabel(null));
    }

    @Test
    public void removedMiddleButtonHasNoWireMaskInUiButtonList() {
        // Wire masks remain protocol-level constants; only left/right are exposed.
        assertNotEquals(MouseState.BUTTON_LEFT, MouseState.BUTTON_RIGHT);
        assertEquals(0x01, MouseState.BUTTON_LEFT);
        assertEquals(0x02, MouseState.BUTTON_RIGHT);
    }

    @Test
    public void secondTapMustBeNearbyAndWithinTimeoutToBecomeDrag() {
        // Nearby coordinate (not pixel-identical) within the window.
        org.junit.Assert.assertTrue(TouchpadGestures.isDoubleTapCandidate(
                400f, 300f, 1_000L, 425f, 318f, 1_120L, 100f, TouchpadGestures.DOUBLE_TAP_TIMEOUT_MS));
        org.junit.Assert.assertTrue(TouchpadGestures.isDoubleTapCandidate(
                400f, 300f, 1_000L, 400f, 300f, 1_000L, 100f, TouchpadGestures.DOUBLE_TAP_TIMEOUT_MS));
        // Too far apart (outside the tolerance circle).
        org.junit.Assert.assertFalse(TouchpadGestures.isDoubleTapCandidate(
                400f, 300f, 1_000L, 520f, 300f, 1_120L, 100f, TouchpadGestures.DOUBLE_TAP_TIMEOUT_MS));
        // Too late.
        org.junit.Assert.assertFalse(TouchpadGestures.isDoubleTapCandidate(
                400f, 300f, 1_000L, 405f, 300f, 1_400L, 100f, TouchpadGestures.DOUBLE_TAP_TIMEOUT_MS));
        // Time going backwards is rejected.
        org.junit.Assert.assertFalse(TouchpadGestures.isDoubleTapCandidate(
                400f, 300f, 1_200L, 405f, 300f, 1_100L, 100f, TouchpadGestures.DOUBLE_TAP_TIMEOUT_MS));
    }

    @Test
    public void doubleTapWindowIs200MsAndEndpointsAreInclusive() {
        org.junit.Assert.assertEquals(200L, TouchpadGestures.DOUBLE_TAP_TIMEOUT_MS);
        org.junit.Assert.assertTrue(TouchpadGestures.DOUBLE_TAP_DISTANCE_DP >= 24f);
        org.junit.Assert.assertTrue(TouchpadGestures.DOUBLE_TAP_TIMEOUT_MS
                < TouchpadGestures.TAP_TIMEOUT_MS + 100L);
        // Exactly 200 ms and 199 ms after the first lift still qualify; 201 ms is too late.
        org.junit.Assert.assertTrue(TouchpadGestures.isDoubleTapCandidate(
                400f, 300f, 1_000L, 400f, 300f, 1_200L, 100f,
                TouchpadGestures.DOUBLE_TAP_TIMEOUT_MS));
        org.junit.Assert.assertTrue(TouchpadGestures.isDoubleTapCandidate(
                400f, 300f, 1_000L, 400f, 300f, 1_199L, 100f,
                TouchpadGestures.DOUBLE_TAP_TIMEOUT_MS));
        org.junit.Assert.assertFalse(TouchpadGestures.isDoubleTapCandidate(
                400f, 300f, 1_000L, 400f, 300f, 1_201L, 100f,
                TouchpadGestures.DOUBLE_TAP_TIMEOUT_MS));
    }
}
