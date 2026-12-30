package com.dzc.keyboard.ui;

import android.content.Context;

import androidx.core.content.ContextCompat;

import com.dzc.keyboard.R;

/** Colors used by the app, resolved from the active light/dark resource set. */
public final class ThemeColors {
    public final int appBackground;
    public final int toolbarBackground;
    public final int toolbarText;
    public final int accent;
    public final int keyNormalBg;
    public final int keyNormalStroke;
    public final int keyNormalText;
    public final int keySecondaryText;
    public final int keyPressedBg;
    public final int keyPressedStroke;
    public final int keyPressedText;
    public final int keyPressedSecondary;
    public final int logOverlayBg;
    public final int logOverlayStroke;
    public final int logText;
    public final int onAccent;
    public final int dialogBg;
    public final int dialogText;
    public final int dialogSecondary;
    public final int dialogDivider;
    public final int dialogButtonBg;
    public final int dialogError;
    public final int dialogSuccess;
    public final int bleDisconnectedBg;
    public final int bleDisconnectedText;
    public final int bleConnectingBg;
    public final int bleConnectingText;
    public final int bleConnectedBg;
    public final int bleConnectedText;

    private ThemeColors(Context context) {
        appBackground = color(context, R.color.app_background);
        toolbarBackground = color(context, R.color.toolbar_background);
        toolbarText = color(context, R.color.toolbar_text);
        accent = color(context, R.color.accent);
        keyNormalBg = color(context, R.color.key_normal_bg);
        keyNormalStroke = color(context, R.color.key_normal_stroke);
        keyNormalText = color(context, R.color.key_normal_text);
        keySecondaryText = color(context, R.color.key_secondary_text);
        keyPressedBg = color(context, R.color.key_pressed_bg);
        keyPressedStroke = color(context, R.color.key_pressed_stroke);
        keyPressedText = color(context, R.color.key_pressed_text);
        keyPressedSecondary = color(context, R.color.key_pressed_secondary);
        logOverlayBg = color(context, R.color.log_overlay_bg);
        logOverlayStroke = color(context, R.color.log_overlay_stroke);
        logText = color(context, R.color.log_text);
        onAccent = color(context, R.color.on_primary);
        dialogBg = color(context, R.color.dialog_bg);
        dialogText = color(context, R.color.dialog_text);
        dialogSecondary = color(context, R.color.dialog_secondary);
        dialogDivider = color(context, R.color.dialog_divider);
        dialogButtonBg = color(context, R.color.dialog_button_bg);
        dialogError = color(context, R.color.dialog_error);
        dialogSuccess = color(context, R.color.dialog_success);
        bleDisconnectedBg = color(context, R.color.ble_disconnected_bg);
        bleDisconnectedText = color(context, R.color.ble_disconnected_text);
        bleConnectingBg = color(context, R.color.ble_connecting_bg);
        bleConnectingText = color(context, R.color.ble_connecting_text);
        bleConnectedBg = color(context, R.color.ble_connected_bg);
        bleConnectedText = color(context, R.color.ble_connected_text);
    }

    public static ThemeColors from(Context context) {
        return new ThemeColors(context);
    }

    private static int color(Context context, int resId) {
        return ContextCompat.getColor(context, resId);
    }
}
