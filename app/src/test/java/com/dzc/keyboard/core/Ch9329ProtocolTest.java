package com.dzc.keyboard.core;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class Ch9329ProtocolTest {
    private static KeySpec key(String id) {
        for (KeySpec spec : TklLayout.KEYS) {
            if (spec.id.equals(id)) {
                return spec;
            }
        }
        throw new IllegalArgumentException(id);
    }

    @Test
    public void releaseAllMatchesOfficialFrame() {
        KeyboardState state = new KeyboardState();
        assertEquals("57 AB 00 02 08 00 00 00 00 00 00 00 00 0C",
                Ch9329Protocol.toHex(Ch9329Protocol.keyboardFrame(state)));
    }

    @Test
    public void pressAMatchesOfficialFrame() {
        KeyboardState state = new KeyboardState();
        state.press(key("home_A"));
        assertEquals("57 AB 00 02 08 00 00 04 00 00 00 00 00 10",
                Ch9329Protocol.toHex(Ch9329Protocol.keyboardFrame(state)));
    }

    @Test
    public void leftShiftPlusAMatchesOfficialFrame() {
        KeyboardState state = new KeyboardState();
        state.press(key("lshift"));
        state.press(key("home_A"));
        assertEquals("57 AB 00 02 08 02 00 04 00 00 00 00 00 12",
                Ch9329Protocol.toHex(Ch9329Protocol.keyboardFrame(state)));
    }

    @Test
    public void ctrlCEncodesModifierByteAndOrdinaryKey() {
        KeyboardState state = new KeyboardState();
        state.press(key("lctrl"));
        state.press(key("bottom_C"));
        assertEquals("57 AB 00 02 08 01 00 06 00 00 00 00 00 13",
                Ch9329Protocol.toHex(Ch9329Protocol.keyboardFrame(state)));
    }

    @Test
    public void ctrlShiftEscAndWinRCombinations() {
        KeyboardState state = new KeyboardState();
        state.press(key("lctrl"));
        state.press(key("lshift"));
        state.press(key("esc"));
        assertEquals("57 AB 00 02 08 03 00 29 00 00 00 00 00 38",
                Ch9329Protocol.toHex(Ch9329Protocol.keyboardFrame(state)));

        state.releaseAll();
        state.press(key("lwin"));
        state.press(key("qwerty_R"));
        assertEquals("57 AB 00 02 08 08 00 15 00 00 00 00 00 29",
                Ch9329Protocol.toHex(Ch9329Protocol.keyboardFrame(state)));
    }

    @Test
    public void sixOrdinaryKeysFillAllSlotsInPressOrder() {
        KeyboardState state = new KeyboardState();
        state.press(key("lctrl"));
        state.press(key("home_A"));
        state.press(key("home_S"));
        state.press(key("home_D"));
        state.press(key("home_F"));
        state.press(key("qwerty_Q"));
        state.press(key("qwerty_W"));
        assertEquals(14, Ch9329Protocol.keyboardFrame(state).length);
        String hex = Ch9329Protocol.toHex(Ch9329Protocol.keyboardFrame(state));
        assertEquals(true, hex.startsWith("57 AB 00 02 08 01 00 04 16 07 09 14 1A "));
    }

    @Test
    public void relativeMouseLeftClickMatchesOfficialFrames() {
        assertEquals("57 AB 00 05 05 01 01 00 00 00 0E",
                Ch9329Protocol.toHex(Ch9329Protocol.relativeMouseFrame(0x01, 0, 0, 0)));
        assertEquals("57 AB 00 05 05 01 00 00 00 00 0D",
                Ch9329Protocol.toHex(Ch9329Protocol.relativeMouseFrame(0x00, 0, 0, 0)));
    }

    @Test
    public void relativeMouseRightAndMiddleButtonsUseBit1AndBit2() {
        assertEquals("57 AB 00 05 05 01 02 00 00 00 0F",
                Ch9329Protocol.toHex(Ch9329Protocol.relativeMouseFrame(0x02, 0, 0, 0)));
        assertEquals("57 AB 00 05 05 01 04 00 00 00 11",
                Ch9329Protocol.toHex(Ch9329Protocol.relativeMouseFrame(0x04, 0, 0, 0)));
    }

    @Test
    public void relativeMouseMovementMatchesOfficialFrames() {
        assertEquals("57 AB 00 05 05 01 00 0A 00 00 17",
                Ch9329Protocol.toHex(Ch9329Protocol.relativeMouseFrame(0, 10, 0, 0)));
        assertEquals("57 AB 00 05 05 01 00 FD 00 00 0A",
                Ch9329Protocol.toHex(Ch9329Protocol.relativeMouseFrame(0, -3, 0, 0)));
        assertEquals("57 AB 00 05 05 01 00 00 05 00 12",
                Ch9329Protocol.toHex(Ch9329Protocol.relativeMouseFrame(0, 0, 5, 0)));
        assertEquals("57 AB 00 05 05 01 00 00 FB 00 08",
                Ch9329Protocol.toHex(Ch9329Protocol.relativeMouseFrame(0, 0, -5, 0)));
    }

    @Test
    public void heldLeftButtonAndMotionShareOneMouseFrame() {
        assertEquals("57 AB 00 05 05 01 01 0A 00 00 18",
                Ch9329Protocol.toHex(Ch9329Protocol.relativeMouseFrame(0x01, 10, 0, 0)));
    }

    @Test
    public void wheelUsesSignedByteWithUpPositive() {
        // Wheel up: positive value (screen content moves up / previous page).
        assertEquals("57 AB 00 05 05 01 00 00 00 01 0E",
                Ch9329Protocol.toHex(Ch9329Protocol.relativeMouseFrame(0, 0, 0, 1)));
        // Wheel down: -1 represented as 0xFF.
        assertEquals("57 AB 00 05 05 01 00 00 00 FF 0C",
                Ch9329Protocol.toHex(Ch9329Protocol.relativeMouseFrame(0, 0, 0, -1)));
        // Right button + three notches down in the same report.
        assertEquals("57 AB 00 05 05 01 02 00 00 FD 0C",
                Ch9329Protocol.toHex(Ch9329Protocol.relativeMouseFrame(0x02, 0, 0, -3)));
    }
}
