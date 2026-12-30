package com.dzc.keyboard.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

public class KeyboardStateTest {
    private static KeySpec key(String id) {
        for (KeySpec spec : TklLayout.KEYS) {
            if (spec.id.equals(id)) {
                return spec;
            }
        }
        throw new IllegalArgumentException("Unknown key " + id);
    }

    @Test
    public void layoutContains87UniqueKeysWithinReferenceCanvas() {
        assertEquals(87, TklLayout.KEYS.size());
        Set<String> ids = new HashSet<>();
        for (KeySpec spec : TklLayout.KEYS) {
            assertTrue("duplicate " + spec.id, ids.add(spec.id));
            assertTrue(spec.x >= 0 && spec.y >= 0);
            assertTrue(spec.x + spec.width <= TklLayout.REFERENCE_WIDTH);
            assertTrue(spec.y + spec.height <= TklLayout.REFERENCE_HEIGHT);
            assertEquals(spec.isModifier(), spec.modifierMask != 0);
            assertEquals(spec.isModifier(), spec.hidUsage == 0);
        }
    }

    @Test
    public void singleKeyPressAndRelease() {
        KeyboardState state = new KeyboardState();
        KeySpec a = key("home_A");

        assertTrue(state.press(a));
        assertFalse("duplicate down must not change state", state.press(a));
        assertEquals(0x00, state.modifierMask());
        assertEquals(Collections.singletonList(0x04), state.ordinaryUsages());
        assertEquals("A", state.comboLabel());

        assertTrue(state.release(a));
        assertTrue(state.isEmpty());
        assertEquals("无", state.comboLabel());
    }

    @Test
    public void shiftUppercaseCombinationUsesModifierBitNotSecondOrdinaryKey() {
        KeyboardState state = new KeyboardState();
        KeySpec lshift = key("lshift");
        KeySpec a = key("home_A");

        assertTrue(state.press(lshift));
        assertEquals(0x02, state.modifierMask());
        assertEquals(0, state.ordinaryCount());
        assertTrue(state.isShiftHeld());
        assertEquals("左Shift", state.comboLabel());

        assertTrue(state.press(a));
        assertEquals(0x02, state.modifierMask());
        assertEquals(Collections.singletonList(0x04), state.ordinaryUsages());
        assertEquals("左Shift + A", state.comboLabel());

        assertTrue(state.release(a));
        assertEquals(0x02, state.modifierMask());
        assertTrue(state.ordinaryUsages().isEmpty());
        assertEquals("左Shift", state.comboLabel());

        assertTrue(state.release(lshift));
        assertTrue(state.isEmpty());
    }

    @Test
    public void ctrlCWorksRegardlessOfWhichKeyWasRegisteredFirst() {
        KeyboardState state = new KeyboardState();
        KeySpec ctrl = key("lctrl");
        KeySpec c = key("bottom_C");

        assertTrue(state.press(c));
        assertTrue(state.press(ctrl));
        assertEquals(0x01, state.modifierMask());
        assertEquals(Collections.singletonList(0x06), state.ordinaryUsages());
        assertEquals("左Ctrl + C", state.comboLabel());

        assertTrue(state.release(c));
        assertEquals("左Ctrl", state.comboLabel());
        assertTrue(state.release(ctrl));
        assertTrue(state.isEmpty());
    }

    @Test
    public void threeKeyShortcutCtrlShiftEsc() {
        KeyboardState state = new KeyboardState();
        assertTrue(state.press(key("lctrl")));
        assertTrue(state.press(key("lshift")));
        assertTrue(state.press(key("esc")));

        assertEquals(0x03, state.modifierMask());
        assertEquals(Collections.singletonList(0x29), state.ordinaryUsages());
        assertEquals("左Ctrl + 左Shift + Esc", state.comboLabel());
    }

    @Test
    public void ctrlAltDel() {
        KeyboardState state = new KeyboardState();
        assertTrue(state.press(key("lctrl")));
        assertTrue(state.press(key("lalt")));
        assertTrue(state.press(key("delete")));

        assertEquals(0x05, state.modifierMask());
        assertEquals(Collections.singletonList(0x4C), state.ordinaryUsages());
        assertEquals("左Ctrl + 左Alt + Del", state.comboLabel());
    }

    @Test
    public void rightSideModifiersHaveDistinctBitsAndNames() {
        KeyboardState state = new KeyboardState();
        assertTrue(state.press(key("rctrl")));
        assertTrue(state.press(key("rshift")));
        assertTrue(state.press(key("ralt")));
        assertTrue(state.press(key("rwin")));

        assertEquals(0xF0, state.modifierMask());
        assertEquals("右Ctrl + 右Shift + 右Alt + 右Win", state.comboLabel());

        state.releaseAll();
        assertTrue(state.press(key("lwin")));
        assertEquals(0x08, state.modifierMask());
        assertEquals("左Win", state.comboLabel());
    }

    @Test
    public void sixOrdinaryKeysAreAllowedButSeventhIsRejected() {
        KeyboardState state = new KeyboardState();
        for (String id : Arrays.asList("home_A", "home_S", "home_D", "home_F", "qwerty_Q", "qwerty_W")) {
            assertTrue(id, state.press(key(id)));
        }
        assertEquals(6, state.ordinaryCount());
        assertFalse(state.press(key("qwerty_E")));
        assertEquals(6, state.ordinaryCount());

        // Modifiers do not consume any of the six ordinary-key slots.
        assertTrue(state.press(key("lctrl")));
        assertTrue(state.press(key("lshift")));
        assertEquals(0x03, state.modifierMask());

        assertTrue(state.release(key("home_A")));
        assertTrue(state.press(key("qwerty_E")));
        assertEquals(6, state.ordinaryCount());
    }

    @Test
    public void punctuationUsesBaseUsageAndShiftIsReportedSeparately() {
        KeyboardState state = new KeyboardState();
        KeySpec digit1 = key("digit_1");
        assertEquals("!", digit1.upperLabel);
        assertEquals(0x1E, digit1.hidUsage);

        assertTrue(state.press(key("lshift")));
        assertTrue(state.press(digit1));
        assertEquals(0x02, state.modifierMask());
        assertEquals(Collections.singletonList(0x1E), state.ordinaryUsages());
        assertEquals("左Shift + 1", state.comboLabel());
    }

    @Test
    public void releaseAllClearsOrdinaryKeysAndModifiers() {
        KeyboardState state = new KeyboardState();
        state.press(key("lctrl"));
        state.press(key("home_A"));
        state.press(key("bottom_C"));
        assertFalse(state.isEmpty());

        state.releaseAll();
        assertTrue(state.isEmpty());
        assertEquals(0, state.modifierMask());
        assertTrue(state.ordinaryUsages().isEmpty());
        assertEquals("无", state.comboLabel());
    }
}
