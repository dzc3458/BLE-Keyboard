package com.dzc.keyboard.core;

/**
 * One physical key on the reference TKL layout.
 *
 * Coordinates use the 1220 x 482 logical canvas of the reference picture.
 * The same object is used by rendering, touch hit-testing and key-state logic.
 */
public final class KeySpec {
    public final String id;
    /** Main legend drawn on the key cap. */
    public final String label;
    /** Shifted legend drawn above the main legend; null for single-legend keys. */
    public final String upperLabel;
    /** Human readable name used by the on-screen key log. */
    public final String spokenName;
    public final int x;
    public final int y;
    public final int width;
    public final int height;
    /** Non-zero for a modifier key: the bit to set in the CH9329 D0 modifier byte. */
    public final int modifierMask;
    /** HID Keyboard/Keypad usage for an ordinary key; zero for modifiers. */
    public final int hidUsage;
    /** Font size in reference-canvas pixels for the main legend. */
    public final float mainTextSize;
    /** Font size in reference-canvas pixels for the upper legend. */
    public final float upperTextSize;
    public final boolean bold;

    private KeySpec(String id, String label, String upperLabel, String spokenName,
                    int x, int y, int width, int height,
                    int modifierMask, int hidUsage,
                    float mainTextSize, float upperTextSize, boolean bold) {
        this.id = id;
        this.label = label;
        this.upperLabel = upperLabel;
        this.spokenName = spokenName == null ? label : spokenName;
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
        this.modifierMask = modifierMask;
        this.hidUsage = hidUsage;
        this.mainTextSize = mainTextSize;
        this.upperTextSize = upperTextSize;
        this.bold = bold;
    }

    public static KeySpec modifier(String id, String label, String spokenName,
                                   int x, int y, int width, int height,
                                   int modifierMask) {
        return new KeySpec(id, label, null, spokenName, x, y, width, height,
                modifierMask, 0, 25.5f, 0f, false);
    }

    public static KeySpec key(String id, String label, String spokenName,
                              int x, int y, int width, int height,
                              int hidUsage, float mainTextSize, boolean bold) {
        return new KeySpec(id, label, null, spokenName, x, y, width, height,
                0, hidUsage, mainTextSize, 0f, bold);
    }

    public static KeySpec key(String id, String label,
                              int x, int y, int width, int height,
                              int hidUsage, float mainTextSize, boolean bold) {
        return key(id, label, label, x, y, width, height, hidUsage, mainTextSize, bold);
    }

    public static KeySpec dual(String id, String mainLabel, String upperLabel,
                               int x, int y, int width, int height,
                               int hidUsage, float mainTextSize, float upperTextSize,
                               boolean bold) {
        String spoken = "\\".equals(mainLabel) ? "反斜杠" : mainLabel;
        return new KeySpec(id, mainLabel, upperLabel, spoken, x, y, width, height,
                0, hidUsage, mainTextSize, upperTextSize, bold);
    }

    public boolean isModifier() {
        return modifierMask != 0;
    }

    public boolean hasUpperLegend() {
        return upperLabel != null;
    }

    @Override
    public String toString() {
        return id;
    }
}
