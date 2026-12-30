package com.dzc.keyboard.core;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * Pure keyboard state model for the phone-side on-screen keyboard.
 *
 * A physical keyboard is state based: the host sees which modifiers and ordinary
 * keys are currently held. Every press/release produces a new complete state.
 */
public final class KeyboardState {
    /** CH9329 ordinary-key report has six slots. Modifiers are counted separately. */
    public static final int MAX_ORDINARY_KEYS = 6;

    private static final int[] MODIFIER_ORDER = {0, 4, 1, 5, 2, 6, 3, 7};
    private static final String[] MODIFIER_NAMES = {
            "左Ctrl", "左Shift", "左Alt", "左Win",
            "右Ctrl", "右Shift", "右Alt", "右Win"
    };

    private final LinkedHashSet<KeySpec> held = new LinkedHashSet<>();

    /**
     * Marks a key as held.
     *
     * @return true when the state changed; false for a duplicate press or when
     *         all six ordinary-key slots are already occupied.
     */
    public boolean press(KeySpec key) {
        if (key == null || held.contains(key)) {
            return false;
        }
        if (!key.isModifier() && ordinaryCount() >= MAX_ORDINARY_KEYS) {
            return false;
        }
        held.add(key);
        return true;
    }

    public boolean release(KeySpec key) {
        return key != null && held.remove(key);
    }

    public void releaseAll() {
        held.clear();
    }

    public boolean isHeld(KeySpec key) {
        return key != null && held.contains(key);
    }

    public boolean isEmpty() {
        return held.isEmpty();
    }

    public int heldCount() {
        return held.size();
    }

    public int ordinaryCount() {
        int count = 0;
        for (KeySpec key : held) {
            if (!key.isModifier()) {
                count++;
            }
        }
        return count;
    }

    /** Bit mask using the same bit positions as the CH9329 keyboard modifier byte. */
    public int modifierMask() {
        int mask = 0;
        for (KeySpec key : held) {
            mask |= key.modifierMask;
        }
        return mask;
    }

    /** Ordinary HID usages currently held, in press order. */
    public List<Integer> ordinaryUsages() {
        List<Integer> result = new ArrayList<>();
        for (KeySpec key : held) {
            if (!key.isModifier()) {
                result.add(key.hidUsage);
            }
        }
        return result;
    }

    public List<KeySpec> heldKeys() {
        return new ArrayList<>(held);
    }

    public boolean isShiftHeld() {
        return (modifierMask() & 0x22) != 0;
    }

    /**
     * Readable snapshot of all keys currently held, modifiers first.
     * Example: "左Ctrl + 左Shift + Esc".
     */
    public String comboLabel() {
        if (held.isEmpty()) {
            return "无";
        }
        List<String> parts = new ArrayList<>();
        int mask = modifierMask();
        for (int bit : MODIFIER_ORDER) {
            if ((mask & (1 << bit)) != 0) {
                parts.add(MODIFIER_NAMES[bit]);
            }
        }
        for (KeySpec key : held) {
            if (!key.isModifier()) {
                parts.add(key.spokenName);
            }
        }
        return String.join(" + ", parts);
    }
}
