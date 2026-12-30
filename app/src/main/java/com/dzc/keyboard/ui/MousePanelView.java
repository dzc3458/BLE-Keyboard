package com.dzc.keyboard.ui;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ViewGroup;
import android.widget.LinearLayout;

import com.google.android.material.button.MaterialButton;
import com.dzc.keyboard.core.TouchpadGestures;

/**
 * Mouse page. On the far left are three buttons in the original top-to-bottom
 * order left / middle / right; the middle button stays available for direct
 * clicks, while no touchpad gesture sends a middle click. Labels are stacked
 * vertically and each button is a narrow strip with height : width = 3 : 1.
 * The large right area is a laptop-style touchpad:
 *   single-finger tap = left click, two-finger tap = right click,
 *   two-finger vertical slide = wheel, double tap-and-drag = hold left button
 *   while moving; the top-to-bottom button order is left / middle / right.
 */
public final class MousePanelView extends LinearLayout {
    public static final int BUTTON_LEFT = 0;
    public static final int BUTTON_MIDDLE = 1;
    public static final int BUTTON_RIGHT = 2;
    private static final String[] BUTTON_NAMES = {"左键", "中键", "右键"};
    private static final int[] BUTTON_INDICES = {BUTTON_LEFT, BUTTON_MIDDLE, BUTTON_RIGHT};
    private static final int BUTTON_COUNT = 3;

    public interface Listener {
        void onMouseButtonStateChanged(int button, boolean pressed);

        void onTouchpadMove(float dxPixels, float dyPixels);

        void onTouchpadTap(boolean secondary);

        void onTouchpadWheel(int wheelDelta);

        /** First one-finger tap: send the press and keep it held for the window. */
        void onTouchpadLeftTapHold();

        /** The window expired or another touch arrived: send the held left release. */
        void onTouchpadLeftTapRelease();

        /** A quick second tap without dragging completes an ordinary double click. */
        void onTouchpadDoubleTap();

        /** Nearby second touch inside the window: keep the held press and start moving. */
        void onTouchpadDragStart();

        /** Dragging finger ended or was cancelled: release the left button now. */
        void onTouchpadDragEnd();
    }

    private final ThemeColors colors;
    private final MaterialButton[] buttons = new MaterialButton[3];
    private final boolean[] pressed = new boolean[3];
    private final LinearLayout buttonColumn;
    private final MouseTouchpadView touchpad;
    private final DpiSliderView dpiSlider;
    private final int buttonGapPx;
    private Listener listener;

    @SuppressLint("ClickableViewAccessibility")
    public MousePanelView(Context context, ThemeColors colors, int initialDpi) {
        super(context);
        this.colors = colors;
        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);
        setBackgroundColor(colors.appBackground);
        setClickable(true);
        setPadding(dp(6), dp(6), dp(0), dp(6));
        buttonGapPx = dp(8);

        buttonColumn = new LinearLayout(context);
        buttonColumn.setOrientation(VERTICAL);
        buttonColumn.setGravity(Gravity.CENTER);
        LayoutParams columnLp = new LayoutParams(1, ViewGroup.LayoutParams.MATCH_PARENT, 0f);
        columnLp.rightMargin = buttonGapPx;
        addView(buttonColumn, columnLp);

        int[][] states = {new int[]{android.R.attr.state_pressed}, new int[]{}};
        ColorStateList backgroundTint = new ColorStateList(states,
                new int[]{colors.accent, colors.keyNormalBg});
        ColorStateList textTint = new ColorStateList(states,
                new int[]{colors.onAccent, colors.keyNormalText});
        ColorStateList strokeTint = new ColorStateList(states,
                new int[]{colors.accent, colors.keyNormalStroke});

        for (int i = 0; i < BUTTON_COUNT; i++) {
            final int index = i;
            MaterialButton button = new MaterialButton(context);
            button.setText(TouchpadGestures.verticalLabel(BUTTON_NAMES[i]));
            button.setAllCaps(false);
            button.setSingleLine(false);
            button.setMaxLines(2);
            button.setGravity(Gravity.CENTER);
            button.setIncludeFontPadding(false);
            button.setLineSpacing(dp(1), 1f);
            button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f);
            button.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            button.setTextColor(textTint);
            button.setBackgroundTintList(backgroundTint);
            button.setRippleColor(ColorStateList.valueOf(colors.accent));
            button.setStrokeColor(strokeTint);
            button.setStrokeWidth(dp(1));
            button.setCornerRadius(dp(18));
            button.setMinWidth(0);
            button.setMinHeight(0);
            button.setInsetTop(0);
            button.setInsetBottom(0);
            button.setPadding(0, 0, 0, 0);
            button.setContentDescription("鼠标" + BUTTON_NAMES[i]);
            button.setOnTouchListener((v, event) -> {
                int action = event.getActionMasked();
                if (action == MotionEvent.ACTION_DOWN) {
                    if (!pressed[index]) {
                        pressed[index] = true;
                        if (listener != null) {
                            listener.onMouseButtonStateChanged(BUTTON_INDICES[index], true);
                        }
                    }
                } else if (action == MotionEvent.ACTION_UP
                        || action == MotionEvent.ACTION_CANCEL) {
                    if (pressed[index]) {
                        pressed[index] = false;
                        if (listener != null) {
                            listener.onMouseButtonStateChanged(BUTTON_INDICES[index], false);
                        }
                    }
                }
                return false;
            });
            LayoutParams buttonLp = new LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
            buttonLp.bottomMargin = i < BUTTON_COUNT - 1 ? buttonGapPx : 0;
            buttonColumn.addView(button, buttonLp);
            buttons[i] = button;
        }

        LinearLayout rightArea = new LinearLayout(context);
        rightArea.setOrientation(VERTICAL);
        rightArea.setClipChildren(false);
        rightArea.setClipToPadding(false);
        LayoutParams rightLp = new LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        addView(rightArea, rightLp);

        touchpad = new MouseTouchpadView(context);
        touchpad.setText("触控区域");
        touchpad.setGravity(Gravity.CENTER);
        touchpad.setTextColor(colors.keySecondaryText);
        touchpad.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f);
        touchpad.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        touchpad.setLineSpacing(dp(6), 1f);
        GradientDrawable padBackground = new GradientDrawable();
        padBackground.setColor(colors.keyNormalBg);
        padBackground.setCornerRadius(dp(18));
        padBackground.setStroke(Math.max(1, dp(1)), colors.keyNormalStroke);
        touchpad.setBackground(padBackground);
        touchpad.setContentDescription("鼠标触控区域：单指滑动移动，单指轻点左键，两指轻点右键，两指上下滑动滚轮");
        touchpad.setMoveListener(new MouseTouchpadView.MoveListener() {
            @Override
            public void onTouchpadMove(float dx, float dy) {
                if (listener != null) {
                    listener.onTouchpadMove(dx, dy);
                }
            }

            @Override
            public void onTouchpadTap(boolean secondary) {
                if (listener != null) {
                    listener.onTouchpadTap(secondary);
                }
            }

            @Override
            public void onTouchpadWheel(int wheelDelta) {
                if (listener != null) {
                            listener.onTouchpadWheel(wheelDelta);
                        }
                    }

                    @Override
                    public void onTouchpadLeftTapHold() {
                        if (listener != null) {
                            listener.onTouchpadLeftTapHold();
                        }
                    }

                    @Override
                    public void onTouchpadLeftTapRelease() {
                        if (listener != null) {
                            listener.onTouchpadLeftTapRelease();
                        }
                    }

                    @Override
                    public void onTouchpadDoubleTap() {
                        if (listener != null) {
                            listener.onTouchpadDoubleTap();
                        }
                    }

                    @Override
                    public void onTouchpadDragStart() {
                if (listener != null) {
                    listener.onTouchpadDragStart();
                }
            }

            @Override
            public void onTouchpadDragEnd() {
                if (listener != null) {
                    listener.onTouchpadDragEnd();
                }
            }
        });
        LayoutParams padLp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        rightArea.addView(touchpad, padLp);

        dpiSlider = new DpiSliderView(context, colors);
        dpiSlider.setDpi(initialDpi);
        // Compact touch strip. The DPI value bubble floats up over the touchpad
        // bottom only while the user is dragging.
        LayoutParams sliderLp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(26));
        sliderLp.topMargin = 0;
        rightArea.addView(dpiSlider, sliderLp);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int width = MeasureSpec.getSize(widthMeasureSpec);
        int innerHeight = Math.max(1, MeasureSpec.getSize(heightMeasureSpec)
                - getPaddingTop() - getPaddingBottom());
        int buttonHeight = Math.max(1, (innerHeight - buttonGapPx * (BUTTON_COUNT - 1))
                / BUTTON_COUNT);
        // Owner requested height : width = 3 : 1, so the buttons are narrow
        // vertical strips with the two-character label stacked vertically.
        int buttonWidth = Math.max(1, Math.round(buttonHeight / 3f));
        int availableWidth = Math.max(1, width - getPaddingLeft() - getPaddingRight());
        buttonWidth = Math.min(buttonWidth, Math.max(1, Math.round(availableWidth * 0.30f)));

        LayoutParams columnLp = (LayoutParams) buttonColumn.getLayoutParams();
        columnLp.width = buttonWidth;
        columnLp.weight = 0f;
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);
    }

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    public void setDpiChangeListener(DpiSliderView.Listener listener) {
        dpiSlider.setListener(listener);
    }

    public int getDpi() {
        return dpiSlider.getDpi();
    }

    /** Releases any locally held button when switching pages or losing focus. */
    public void releaseAll() {
        for (int i = 0; i < pressed.length; i++) {
            if (pressed[i]) {
                pressed[i] = false;
                buttons[i].setPressed(false);
                if (listener != null) {
                    listener.onMouseButtonStateChanged(BUTTON_INDICES[i], false);
                }
            }
        }
    }

    /** Ends touchpad gestures (including a held drag) without affecting physical buttons. */
    public void cancelTouchpadGesture() {
        touchpad.cancelGesture();
    }

    public void setTouchpadInputEnabled(boolean enabled) {
        touchpad.setInputEnabled(enabled);
    }

    public static String buttonName(int button) {
        if (button == BUTTON_LEFT) {
            return "左键";
        }
        if (button == BUTTON_RIGHT) {
            return "右键";
        }
        return "中键";
    }

    private int dp(float value) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value,
                getResources().getDisplayMetrics()));
    }
}
