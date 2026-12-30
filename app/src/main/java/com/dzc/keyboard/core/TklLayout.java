package com.dzc.keyboard.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Geometry and HID usages for the 87-key TKL keyboard in the reference picture.
 *
 * Logical canvas: 1220 x 482. Every rectangle below is measured in that canvas.
 */
public final class TklLayout {
    public static final int REFERENCE_WIDTH = 1220;
    public static final int REFERENCE_HEIGHT = 482;

    public static final float SIZE_LETTER = 29f;
    public static final float SIZE_DIGIT = 29f;
    public static final float SIZE_UPPER = 16.5f;
    public static final float SIZE_NAMED = 23f;
    public static final float SIZE_MEDIUM = 25.5f;

    public static final List<KeySpec> KEYS;

    static {
        List<KeySpec> k = new ArrayList<>(87);

        // Row 1: Esc, F1..F12, PrtSc, ScrLk, Pause.
        k.add(KeySpec.key("esc", "Esc", 29, 29, 59, 67, 0x29, 26f, false));
        int[] fX = {157, 221, 285, 349, 445, 509, 573, 637, 733, 797, 861, 925};
        for (int i = 0; i < 12; i++) {
            k.add(KeySpec.key("f" + (i + 1), "F" + (i + 1), fX[i], 29, 59, 67,
                    0x3A + i, 27.5f, true));
        }
        k.add(KeySpec.key("prtsc", "PrtSc", 1005, 29, 59, 67, 0x46, 20.5f, false));
        k.add(KeySpec.key("scrlock", "ScrLk", 1069, 29, 59, 67, 0x47, 20.5f, false));
        k.add(KeySpec.key("pause", "Pause", 1133, 29, 59, 67, 0x48, 20.5f, false));

        // Row 2: ` 1..0 - = Backspace, Ins Home PgUp.
        k.add(KeySpec.dual("grave", "`", "~", 29, 100, 59, 68, 0x35, 28f, SIZE_UPPER, true));
        String[] digitUpper = {"!", "@", "#", "$", "%", "^", "&", "*", "(", ")"};
        int[] digitX = {93, 157, 221, 285, 349, 413, 477, 541, 605, 669};
        for (int i = 0; i < 10; i++) {
            String lbl = i == 9 ? "0" : String.valueOf(i + 1);
            k.add(KeySpec.dual("digit_" + lbl, lbl, digitUpper[i], digitX[i], 100, 59, 68,
                    0x1E + i, SIZE_DIGIT, SIZE_UPPER, true));
        }
        k.add(KeySpec.dual("minus", "-", "_", 733, 100, 59, 68, 0x2D, 28f, SIZE_UPPER, true));
        k.add(KeySpec.dual("equal", "=", "+", 797, 100, 59, 68, 0x2E, 28f, SIZE_UPPER, true));
        k.add(KeySpec.key("backspace", "Backspace", 861, 100, 123, 68, 0x2A, 23f, false));
        k.add(KeySpec.key("insert", "Ins", 1005, 100, 59, 68, 0x49, SIZE_NAMED, false));
        k.add(KeySpec.key("home", "Home", 1069, 100, 59, 68, 0x4A, SIZE_NAMED, false));
        k.add(KeySpec.key("pgup", "PgUp", 1133, 100, 59, 68, 0x4B, SIZE_NAMED, false));

        // Row 3: Tab, QWERTYUIOP, brackets, backslash, Del End PgDn.
        k.add(KeySpec.key("tab", "Tab", 29, 172, 91, 67, 0x2B, SIZE_MEDIUM, false));
        String[] qwerty = {"Q", "W", "E", "R", "T", "Y", "U", "I", "O", "P"};
        int[] qwertyUsage = {0x14, 0x1A, 0x08, 0x15, 0x17, 0x1C, 0x18, 0x0C, 0x12, 0x13};
        int[] qwertyX = {125, 189, 253, 317, 381, 445, 509, 573, 637, 701};
        for (int i = 0; i < 10; i++) {
            k.add(KeySpec.key("qwerty_" + qwerty[i], qwerty[i], qwertyX[i], 172, 59, 67,
                    qwertyUsage[i], SIZE_LETTER, true));
        }
        k.add(KeySpec.dual("lbracket", "[", "{", 765, 172, 59, 67, 0x2F, 28f, SIZE_UPPER, true));
        k.add(KeySpec.dual("rbracket", "]", "}", 829, 172, 59, 67, 0x30, 28f, SIZE_UPPER, true));
        k.add(KeySpec.dual("backslash", "\\", "|", 893, 172, 91, 67, 0x31, 28f, SIZE_UPPER, true));
        k.add(KeySpec.key("delete", "Del", 1005, 172, 59, 67, 0x4C, SIZE_NAMED, false));
        k.add(KeySpec.key("end", "End", 1069, 172, 59, 67, 0x4D, SIZE_NAMED, false));
        k.add(KeySpec.key("pgdn", "PgDn", 1133, 172, 59, 67, 0x4E, SIZE_NAMED, false));

        // Row 4: Caps, ASDFGHJKL, ; ', Enter.
        k.add(KeySpec.key("caps", "Caps", 29, 244, 107, 67, 0x39, SIZE_MEDIUM, false));
        String[] homeRow = {"A", "S", "D", "F", "G", "H", "J", "K", "L"};
        int[] homeUsage = {0x04, 0x16, 0x07, 0x09, 0x0A, 0x0B, 0x0D, 0x0E, 0x0F};
        int[] homeX = {141, 205, 269, 333, 397, 461, 525, 589, 653};
        for (int i = 0; i < homeRow.length; i++) {
            k.add(KeySpec.key("home_" + homeRow[i], homeRow[i], homeX[i], 244, 59, 67,
                    homeUsage[i], SIZE_LETTER, true));
        }
        k.add(KeySpec.dual("semicolon", ";", ":", 717, 244, 59, 67, 0x33, 28f, SIZE_UPPER, true));
        k.add(KeySpec.dual("apostrophe", "'", "\"", 781, 244, 59, 67, 0x34, 28f, SIZE_UPPER, true));
        k.add(KeySpec.key("enter", "Enter", 845, 244, 139, 67, 0x28, 26f, false));

        // Row 5: left Shift, ZXCVBNM, , . /, right Shift, Up.
        k.add(KeySpec.modifier("lshift", "Shift", "左Shift", 29, 315, 139, 68, 0x02));
        String[] bottomRow = {"Z", "X", "C", "V", "B", "N", "M"};
        int[] bottomUsage = {0x1D, 0x1B, 0x06, 0x19, 0x05, 0x11, 0x10};
        int[] bottomX = {173, 237, 301, 365, 429, 493, 557};
        for (int i = 0; i < bottomRow.length; i++) {
            k.add(KeySpec.key("bottom_" + bottomRow[i], bottomRow[i], bottomX[i], 315, 59, 68,
                    bottomUsage[i], SIZE_LETTER, true));
        }
        k.add(KeySpec.dual("comma", ",", "<", 621, 315, 59, 68, 0x36, 28f, SIZE_UPPER, true));
        k.add(KeySpec.dual("period", ".", ">", 685, 315, 59, 68, 0x37, 28f, SIZE_UPPER, true));
        k.add(KeySpec.dual("slash", "/", "?", 749, 315, 59, 68, 0x38, 28f, SIZE_UPPER, true));
        k.add(KeySpec.modifier("rshift", "Shift", "右Shift", 813, 315, 171, 68, 0x20));
        k.add(KeySpec.key("up", "↑", "上方向键", 1069, 315, 59, 68, 0x52, 31f, true));

        // Row 6: Ctrl Win Alt Space Alt Win Menu Ctrl, ← ↓ →.
        k.add(KeySpec.modifier("lctrl", "Ctrl", "左Ctrl", 29, 387, 75, 68, 0x01));
        k.add(KeySpec.modifier("lwin", "Win", "左Win", 109, 387, 75, 68, 0x08));
        k.add(KeySpec.modifier("lalt", "Alt", "左Alt", 189, 387, 75, 68, 0x04));
        k.add(KeySpec.key("space", "Space", 269, 387, 395, 68, 0x2C, 24f, false));
        k.add(KeySpec.modifier("ralt", "Alt", "右Alt", 669, 387, 75, 68, 0x40));
        k.add(KeySpec.modifier("rwin", "Win", "右Win", 749, 387, 75, 68, 0x80));
        k.add(KeySpec.key("menu", "Menu", 829, 387, 75, 68, 0x65, 23.5f, false));
        k.add(KeySpec.modifier("rctrl", "Ctrl", "右Ctrl", 909, 387, 75, 68, 0x10));
        k.add(KeySpec.key("left", "←", "左方向键", 1005, 387, 59, 68, 0x50, 31f, true));
        k.add(KeySpec.key("down", "↓", "下方向键", 1069, 387, 59, 68, 0x51, 31f, true));
        k.add(KeySpec.key("right", "→", "右方向键", 1133, 387, 59, 68, 0x4F, 31f, true));

        KEYS = Collections.unmodifiableList(k);
    }

    private TklLayout() {
    }
}
