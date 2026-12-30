package com.dzc.keyboard.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class MouseStateTest {
    @Test
    public void uiOrderLeftMiddleRightMapsToProtocolBits() {
        MouseState state = new MouseState();
        assertTrue(state.setPressed(0, true));
        assertEquals(0x01, state.getButtons());
        assertTrue(state.setPressed(1, true));
        assertEquals(0x05, state.getButtons());
        assertTrue(state.setPressed(2, true));
        assertEquals(0x07, state.getButtons());
        assertTrue(state.setPressed(1, false));
        assertEquals(0x03, state.getButtons());
    }

    @Test
    public void repeatedPressOrReleaseDoesNotChangeState() {
        MouseState state = new MouseState();
        assertFalse(state.setPressed(0, false));
        assertTrue(state.setPressed(0, true));
        assertFalse(state.setPressed(0, true));
        assertTrue(state.setPressed(0, false));
        assertEquals(0, state.getButtons());
    }

    @Test
    public void releaseAllClearsButtons() {
        MouseState state = new MouseState();
        state.setPressed(0, true);
        state.setPressed(2, true);
        state.releaseAll();
        assertEquals(0, state.getButtons());
    }
}
