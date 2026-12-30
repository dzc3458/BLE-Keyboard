package com.dzc.keyboard.ui;

import android.annotation.SuppressLint;
import android.content.Context;
import android.util.SparseArray;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;

import com.dzc.keyboard.core.KeyDebouncer;
import com.dzc.keyboard.core.KeySpec;
import com.dzc.keyboard.core.TklLayout;

import java.util.HashMap;
import java.util.Map;

/**
 * Responsive TKL keyboard built from individual TextView key controls.
 *
 * The whole keyboard is fitted into this View using one uniform scale factor:
 * width, height, offsets, corner radii, stroke widths and both text sizes all
 * derive from that factor. The 1220:482 aspect ratio therefore never changes.
 */
public final class TklKeyboardView extends ViewGroup {
    public interface KeyTouchListener {
        /** @return true when the key was accepted into the held state. */
        boolean onKeyDown(KeySpec key);

        void onKeyUp(KeySpec key);

        /** A repeated DOWN for this key arrived inside its debounce interval. */
        void onKeyDebounced(KeySpec key);

        /** All active touches were cancelled or the view lost focus. */
        void onCancelAll();
    }

    private final Map<KeySpec, KeyView> keyViews = new HashMap<>();
    private final SparseArray<KeySpec> pointerKeys = new SparseArray<>();
    private final KeyDebouncer debouncer = new KeyDebouncer();
    private final ThemeColors colors;

    private KeyTouchListener listener;
    private float uniformScale = 1f;
    private float offsetX;
    private float offsetY;

    public TklKeyboardView(Context context, ThemeColors colors) {
        super(context);
        this.colors = colors;
        setWillNotDraw(true);
        setClipChildren(false);
        setClipToPadding(false);
        setMotionEventSplittingEnabled(false);
        for (KeySpec spec : TklLayout.KEYS) {
            KeyView keyView = new KeyView(context, spec);
            keyViews.put(spec, keyView);
            addView(keyView);
        }
    }

    public void setKeyTouchListener(KeyTouchListener listener) {
        this.listener = listener;
    }

    public ThemeColors getColors() {
        return colors;
    }

    /** Pixels per reference-canvas unit from the latest measure pass. */
    public float getScale() {
        return uniformScale;
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int width = MeasureSpec.getSize(widthMeasureSpec);
        int height = MeasureSpec.getSize(heightMeasureSpec);
        if (MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.UNSPECIFIED) {
            width = TklLayout.REFERENCE_WIDTH;
        }
        if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED) {
            height = TklLayout.REFERENCE_HEIGHT;
        }

        uniformScale = Math.min(
                width / (float) TklLayout.REFERENCE_WIDTH,
                height / (float) TklLayout.REFERENCE_HEIGHT);
        float contentWidth = TklLayout.REFERENCE_WIDTH * uniformScale;
        float contentHeight = TklLayout.REFERENCE_HEIGHT * uniformScale;
        offsetX = (width - contentWidth) / 2f;
        // Dock the keyboard to the bottom. Taller landscape displays (tablets)
        // keep their extra vertical space above the keyboard instead of
        // floating it in the middle of the screen.
        offsetY = height - contentHeight;

        for (int i = 0; i < getChildCount(); i++) {
            KeyView child = (KeyView) getChildAt(i);
            KeySpec spec = child.getSpec();
            int childWidth = Math.max(1, Math.round(spec.width * uniformScale));
            int childHeight = Math.max(1, Math.round(spec.height * uniformScale));
            // Update font sizes BEFORE measuring: the two-line symbol keys use
            // WRAP_CONTENT children. Measuring first would cache text bounds
            // from the old/default font size and clip glyphs after a redraw.
            child.applyAppearance(colors, uniformScale);
            child.measure(
                    MeasureSpec.makeMeasureSpec(childWidth, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(childHeight, MeasureSpec.EXACTLY));
        }
        setMeasuredDimension(resolveSize(width, widthMeasureSpec),
                resolveSize(height, heightMeasureSpec));
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        for (int i = 0; i < getChildCount(); i++) {
            KeyView child = (KeyView) getChildAt(i);
            KeySpec spec = child.getSpec();
            int left = Math.round(offsetX + spec.x * uniformScale);
            int top = Math.round(offsetY + spec.y * uniformScale);
            child.layout(left, top, left + child.getMeasuredWidth(), top + child.getMeasuredHeight());
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_POINTER_DOWN: {
                int index = event.getActionIndex();
                handleDown(event.getPointerId(index), event.getX(index), event.getY(index),
                        event.getEventTime());
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_POINTER_UP: {
                handleUp(event.getPointerId(event.getActionIndex()));
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                releaseAllPointers();
                return true;
            case MotionEvent.ACTION_MOVE:
                return true;
            default:
                return super.onTouchEvent(event);
        }
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }

    private void handleDown(int pointerId, float x, float y, long eventTimeMs) {
        KeySpec spec = keyAt(x, y);
        if (spec == null || pointerKeys.indexOfValue(spec) >= 0) {
            return;
        }
        if (!debouncer.allowDown(spec.id, eventTimeMs)) {
            if (listener != null) {
                listener.onKeyDebounced(spec);
            }
            return;
        }
        if (listener != null && listener.onKeyDown(spec)) {
            pointerKeys.put(pointerId, spec);
            KeyView view = keyViews.get(spec);
            if (view != null) {
                view.setVisualPressed(true);
            }
            performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP);
        }
    }

    private void handleUp(int pointerId) {
        KeySpec spec = pointerKeys.get(pointerId);
        if (spec == null) {
            return;
        }
        pointerKeys.remove(pointerId);
        KeyView view = keyViews.get(spec);
        if (view != null) {
            view.setVisualPressed(false);
        }
        if (listener != null) {
            listener.onKeyUp(spec);
        }
    }

    /** Releases every tracked pointer/key. Safe to call from Activity.onPause(). */
    public void releaseAllPointers() {
        if (pointerKeys.size() == 0) {
            return;
        }
        pointerKeys.clear();
        debouncer.reset();
        for (KeyView view : keyViews.values()) {
            view.setVisualPressed(false);
        }
        if (listener != null) {
            listener.onCancelAll();
        }
    }

    private KeySpec keyAt(float x, float y) {
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            if (x >= child.getLeft() && x <= child.getRight()
                    && y >= child.getTop() && y <= child.getBottom()) {
                return ((KeyView) child).getSpec();
            }
        }
        return null;
    }
}
