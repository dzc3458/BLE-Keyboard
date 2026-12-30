package com.dzc.keyboard.core;

/**
 * Current mouse-button state for CH9329 relative mouse reports.
 * Bit values follow the CH9329 0x05 BUTTONS byte.
 */
public final class MouseState {
    public static final int BUTTON_LEFT = 0x01;
    public static final int BUTTON_RIGHT = 0x02;
    public static final int BUTTON_MIDDLE = 0x04;

    private int buttons;

    /** UI order is left=0, middle=1, right=2. Wire order is bit0/bit2/bit1. */
    public static int maskForUiButton(int uiButton) {
        switch (uiButton) {
            case 0:
                return BUTTON_LEFT;
            case 1:
                return BUTTON_MIDDLE;
            case 2:
                return BUTTON_RIGHT;
            default:
                throw new IllegalArgumentException("Unknown mouse button " + uiButton);
        }
    }

    public boolean setPressed(int uiButton, boolean pressed) {
        int mask = maskForUiButton(uiButton);
        int before = buttons;
        if (pressed) {
            buttons |= mask;
        } else {
            buttons &= ~mask;
        }
        return before != buttons;
    }

    public int getButtons() {
        return buttons;
    }

    public void releaseAll() {
        buttons = 0;
    }
}
