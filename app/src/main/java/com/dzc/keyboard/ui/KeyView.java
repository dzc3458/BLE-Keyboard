package com.dzc.keyboard.ui;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.widget.TextViewCompat;

import com.dzc.keyboard.core.KeySpec;

/**
 * A real Android TextView-based key cap. No key glyph is drawn on a Canvas.
 * The parent scales position, size, corner radius, stroke and text together.
 */
@SuppressLint("ViewConstructor")
public final class KeyView extends LinearLayout {
    private static final float REFERENCE_CORNER_RADIUS = 12.5f;
    private static final float REFERENCE_STROKE_WIDTH = 1.8f;

    private final KeySpec spec;
    private final TextView mainView;
    private final TextView upperView;
    private final GradientDrawable background;
    private final Typeface mainTypeface;
    private final Typeface upperTypeface;

    private ThemeColors colors;
    private float scale = -1f;
    private boolean pressed;

    public KeyView(Context context, KeySpec spec) {
        super(context);
        this.spec = spec;
        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER);
        setWillNotDraw(true);
        setClickable(false);
        setFocusable(false);
        setLongClickable(false);
        setSoundEffectsEnabled(false);
        setClipChildren(false);
        setClipToPadding(false);
        setContentDescription(spec.spokenName);

        mainTypeface = spec.bold
                ? Typeface.DEFAULT_BOLD
                : Typeface.create("sans-serif-medium", Typeface.NORMAL);
        upperTypeface = Typeface.create("sans-serif-medium", Typeface.NORMAL);

        background = new GradientDrawable();
        background.setShape(GradientDrawable.RECTANGLE);
        setBackground(background);

        mainView = createTextView(mainTypeface);

        if (spec.hasUpperLegend()) {
            upperView = createTextView(upperTypeface);
            upperView.setText(spec.upperLabel);
            // Two stacked legends need the font's vertical padding. Without it,
            // some devices clip ascenders/descenders when the keyboard shrinks
            // slightly (for example when the mouse-side strip is visible).
            upperView.setIncludeFontPadding(true);
            mainView.setIncludeFontPadding(true);
            addView(upperView, new LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            mainView.setText(spec.label);
            LayoutParams mainLp = new LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            addView(mainView, mainLp);
        } else {
            upperView = null;
            mainView.setText(spec.label);
            addView(mainView, new LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
    }

    private TextView createTextView(Typeface typeface) {
        TextView view = new TextView(getContext());
        view.setGravity(Gravity.CENTER);
        view.setIncludeFontPadding(false);
        view.setTextColor(0xFF111827);
        view.setTypeface(typeface);
        view.setSingleLine(true);
        view.setPadding(0, 0, 0, 0);
        view.setClickable(false);
        view.setFocusable(false);
        view.setDuplicateParentStateEnabled(false);
        view.setSaveEnabled(false);
        TextViewCompat.setAutoSizeTextTypeWithDefaults(view, TextViewCompat.AUTO_SIZE_TEXT_TYPE_NONE);
        return view;
    }

    public KeySpec getSpec() {
        return spec;
    }

    public boolean isVisualPressed() {
        return pressed;
    }

    public void setVisualPressed(boolean value) {
        if (pressed == value) {
            return;
        }
        pressed = value;
        applyStyle();
    }

    /** Applies palette and uniform scale. Everything is derived from the same factor. */
    public void applyAppearance(ThemeColors theme, float uniformScale) {
        colors = theme;
        scale = uniformScale;
        applyStyle();
    }

    private void applyStyle() {
        if (colors == null || scale <= 0f) {
            return;
        }

        int fill = pressed ? colors.keyPressedBg : colors.keyNormalBg;
        int stroke = pressed ? colors.keyPressedStroke : colors.keyNormalStroke;
        int mainColor = pressed ? colors.keyPressedText : colors.keyNormalText;
        int upperColor = pressed ? colors.keyPressedSecondary : colors.keySecondaryText;

        background.setColor(fill);
        background.setCornerRadius(REFERENCE_CORNER_RADIUS * scale);
        background.setStroke(Math.max(1, Math.round(REFERENCE_STROKE_WIDTH * scale)), stroke);

        mainView.setTextColor(mainColor);
        mainView.setTextSize(TypedValue.COMPLEX_UNIT_PX, spec.mainTextSize * scale);
        if (upperView != null) {
            upperView.setTextColor(upperColor);
            upperView.setTextSize(TypedValue.COMPLEX_UNIT_PX, spec.upperTextSize * scale);
        }
    }
}
