package com.dzc.keyboard.core;

import java.util.List;
import java.util.Locale;

/**
 * Serial protocol frames sent to CH9329 over the selected BLE characteristic.
 * First version implements the normal keyboard command 0x02 only.
 */
public final class Ch9329Protocol {
    public static final int KEYBOARD_FRAME_LENGTH = 14;
    public static final int MOUSE_REL_FRAME_LENGTH = 11;

    private static final int HEAD_0 = 0x57;
    private static final int HEAD_1 = 0xAB;
    private static final int DEFAULT_ADDRESS = 0x00;
    private static final int CMD_SEND_KB_GENERAL_DATA = 0x02;
    private static final int CMD_SEND_MS_REL_DATA = 0x05;
    private static final int KEYBOARD_DATA_LENGTH = 0x08;
    private static final int MOUSE_REL_DATA_LENGTH = 0x05;

    private Ch9329Protocol() {
    }

    /**
     * 57 AB | 00 | 02 | 08 | modifier, 00, key1..key6 | SUM.
     * Each frame is a complete keyboard state snapshot.
     */
    public static byte[] keyboardFrame(KeyboardState state) {
        List<Integer> usages = state.ordinaryUsages();
        if (usages.size() > KeyboardState.MAX_ORDINARY_KEYS) {
            throw new IllegalArgumentException("Too many ordinary keys in keyboard state");
        }
        byte[] frame = new byte[KEYBOARD_FRAME_LENGTH];
        frame[0] = (byte) HEAD_0;
        frame[1] = (byte) HEAD_1;
        frame[2] = (byte) DEFAULT_ADDRESS;
        frame[3] = (byte) CMD_SEND_KB_GENERAL_DATA;
        frame[4] = (byte) KEYBOARD_DATA_LENGTH;
        frame[5] = (byte) state.modifierMask();
        frame[6] = 0x00;
        for (int i = 0; i < usages.size(); i++) {
            frame[7 + i] = (byte) (int) usages.get(i);
        }
        int sum = 0;
        for (int i = 0; i < KEYBOARD_FRAME_LENGTH - 1; i++) {
            sum = (sum + (frame[i] & 0xFF)) & 0xFF;
        }
        frame[KEYBOARD_FRAME_LENGTH - 1] = (byte) sum;
        return frame;
    }

    /**
     * Relative mouse frame:
     * 57 AB | 00 | 05 | 05 | 01 buttons X Y wheel | SUM.
     * X/Y are signed 8-bit deltas (-128..127), positive right/down.
     */
    public static byte[] relativeMouseFrame(int buttons, int dx, int dy, int wheel) {
        if (dx < -128 || dx > 127 || dy < -128 || dy > 127) {
            throw new IllegalArgumentException("Relative mouse delta must fit signed byte");
        }
        if (wheel < -128 || wheel > 127) {
            throw new IllegalArgumentException("Mouse wheel delta must fit signed byte");
        }
        byte[] frame = new byte[MOUSE_REL_FRAME_LENGTH];
        frame[0] = (byte) HEAD_0;
        frame[1] = (byte) HEAD_1;
        frame[2] = (byte) DEFAULT_ADDRESS;
        frame[3] = (byte) CMD_SEND_MS_REL_DATA;
        frame[4] = (byte) MOUSE_REL_DATA_LENGTH;
        frame[5] = 0x01;
        frame[6] = (byte) buttons;
        frame[7] = (byte) dx;
        frame[8] = (byte) dy;
        frame[9] = (byte) wheel;
        int sum = 0;
        for (int i = 0; i < MOUSE_REL_FRAME_LENGTH - 1; i++) {
            sum = (sum + (frame[i] & 0xFF)) & 0xFF;
        }
        frame[MOUSE_REL_FRAME_LENGTH - 1] = (byte) sum;
        return frame;
    }

    public static String toHex(byte[] data) {
        if (data == null || data.length == 0) {
            return "";
        }
        StringBuilder sb = new StringBuilder(data.length * 3 - 1);
        for (int i = 0; i < data.length; i++) {
            if (i > 0) {
                sb.append(' ');
            }
            sb.append(String.format(Locale.ROOT, "%02X", data[i] & 0xFF));
        }
        return sb.toString();
    }
}
