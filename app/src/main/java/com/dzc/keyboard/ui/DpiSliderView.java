package com.dzc.keyboard.ui;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.MotionEvent;
import android.view.View;

import java.util.Locale;

/**
 * Horizontal DPI slider placed under the touchpad. The current DPI value is
 * deliberately NOT shown at rest; a value bubble appears only while touching
 * or dragging and follows the thumb.
 */
public final class DpiSliderView extends View {
    public static final int MIN_DPI = 400;
    public static final int MAX_DPI = 3200;
    public static final int STEP_DPI = 100;
    public static final int DEFAULT_DPI = 1200;

    public interface Listener {
        void onDpiChanged(int dpi);
    }

    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint activePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint thumbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint thumbEdgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bubblePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bubbleTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path pointerPath = new Path();
    private final RectF tempRect = new RectF();
    private final RectF bubbleRect = new RectF();
    private final ThemeColors colors;

    private Listener listener;
    private int dpi = DEFAULT_DPI;
    private boolean dragging;
    private float trackLeft;
    private float trackRight;
    private float trackY;
    private float thumbX;
    private float thumbHalfWidth;
    private float thumbHalfHeight;

    public DpiSliderView(Context context, ThemeColors colors) {
        this(context, null, colors);
    }

    public DpiSliderView(Context context, AttributeSet attrs, ThemeColors colors) {
        super(context, attrs);
        this.colors = colors;
        setFocusable(true);
        setContentDescription("鼠标 DPI 滑块");
        initPaints();
        updateThumbX();
    }

    private void initPaints() {
        trackPaint.setColor(colors.keyNormalStroke);
        trackPaint.setStyle(Paint.Style.FILL);
        activePaint.setColor(colors.accent);
        activePaint.setStyle(Paint.Style.FILL);
        thumbPaint.setColor(colors.accent);
        thumbPaint.setStyle(Paint.Style.FILL);
        thumbEdgePaint.setColor(colors.keyNormalBg);
        thumbEdgePaint.setStyle(Paint.Style.STROKE);
        bubblePaint.setColor(colors.accent);
        bubblePaint.setStyle(Paint.Style.FILL);
        bubbleTextPaint.setColor(colors.onAccent);
        bubbleTextPaint.setTextSize(sp(13f));
        bubbleTextPaint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        bubbleTextPaint.setTextAlign(Paint.Align.CENTER);
    }

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    public int getDpi() {
        return dpi;
    }

    public void setDpi(int value) {
        int normalized = clampAndQuantize(value);
        boolean changed = dpi != normalized;
        dpi = normalized;
        updateThumbX();
        updateContentDescription();
        if (changed) {
            invalidate();
        }
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        // Compact rectangular thumb: wider than tall.
        thumbHalfWidth = dp(13f);
        thumbHalfHeight = dp(7f);
        trackLeft = getPaddingLeft() + thumbHalfWidth + dp(4f);
        trackRight = w - getPaddingRight() - thumbHalfWidth - dp(4f);
        // Keep the idle slider close to the touchpad. The value bubble is drawn
        // above this point only while dragging, borrowing space over the bottom
        // edge of the touchpad instead of reserving a large blank band at rest.
        trackY = getPaddingTop() + dp(12f);
        updateThumbX();
    }

    private void updateThumbX() {
        float ratio = (dpi - MIN_DPI) / (float) (MAX_DPI - MIN_DPI);
        thumbX = trackLeft + ratio * Math.max(0f, trackRight - trackLeft);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float trackHeight = dp(4f);
        float halfTrack = trackHeight / 2f;
        if (trackRight <= trackLeft) {
            return;
        }
        tempRect.set(trackLeft, trackY - halfTrack, trackRight, trackY + halfTrack);
        canvas.drawRoundRect(tempRect, halfTrack, halfTrack, trackPaint);
        tempRect.set(trackLeft, trackY - halfTrack, Math.max(trackLeft, thumbX), trackY + halfTrack);
        canvas.drawRoundRect(tempRect, halfTrack, halfTrack, activePaint);

        tempRect.set(thumbX - thumbHalfWidth, trackY - thumbHalfHeight,
                thumbX + thumbHalfWidth, trackY + thumbHalfHeight);
        float thumbCorner = dp(4f);
        canvas.drawRoundRect(tempRect, thumbCorner, thumbCorner, thumbPaint);
        thumbEdgePaint.setStrokeWidth(dp(1.5f));
        tempRect.inset(dp(1f), dp(1f));
        canvas.drawRoundRect(tempRect, thumbCorner - dp(1f), thumbCorner - dp(1f),
                thumbEdgePaint);

        if (dragging) {
            drawValueBubble(canvas);
        }
    }

    private void drawValueBubble(Canvas canvas) {
        String label = String.format(Locale.ROOT, "%d DPI", dpi);
        float textWidth = bubbleTextPaint.measureText(label);
        float horizontalPadding = dp(9f);
        float bubbleWidth = textWidth + horizontalPadding * 2f;
        float bubbleHeight = dp(22f);
        float gap = dp(3f);
        float left = thumbX - bubbleWidth / 2f;
        left = Math.max(dp(2f), Math.min(left, getWidth() - dp(2f) - bubbleWidth));
        float bottom = trackY - thumbHalfHeight - gap;
        float top = Math.max(dp(1f), bottom - bubbleHeight);
        bubbleRect.set(left, top, left + bubbleWidth, top + bubbleHeight);
        canvas.drawRoundRect(bubbleRect, dp(6f), dp(6f), bubblePaint);

        // Small pointer triangle under the bubble, aimed toward the thumb.
        float pointerX = Math.max(left + dp(9f), Math.min(thumbX, left + bubbleWidth - dp(9f)));
        pointerPath.reset();
        pointerPath.moveTo(pointerX - dp(4f), top + bubbleHeight - dp(1f));
        pointerPath.lineTo(pointerX + dp(4f), top + bubbleHeight - dp(1f));
        pointerPath.lineTo(pointerX, top + bubbleHeight + dp(4f));
        pointerPath.close();
        canvas.drawPath(pointerPath, bubblePaint);

        Paint.FontMetrics metrics = bubbleTextPaint.getFontMetrics();
        float baseline = bubbleRect.centerY() - (metrics.ascent + metrics.descent) / 2f;
        canvas.drawText(label, bubbleRect.centerX(), baseline, bubbleTextPaint);
    }

    public static int normalizeDpi(int value) {
        int clamped = Math.max(MIN_DPI, Math.min(MAX_DPI, value));
        int steps = Math.round((clamped - MIN_DPI) / (float) STEP_DPI);
        return Math.max(MIN_DPI, Math.min(MAX_DPI, MIN_DPI + steps * STEP_DPI));
    }

    private int clampAndQuantize(int value) {
        return normalizeDpi(value);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                dragging = true;
                getParent().requestDisallowInterceptTouchEvent(true);
                updateFromX(event.getX());
                invalidate();
                return true;
            case MotionEvent.ACTION_MOVE:
                if (dragging) {
                    updateFromX(event.getX());
                    invalidate();
                }
                return true;
            case MotionEvent.ACTION_UP:
                if (dragging) {
                    updateFromX(event.getX());
                    dragging = false;
                    invalidate();
                    performClick();
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                dragging = false;
                invalidate();
                return true;
            default:
                return super.onTouchEvent(event);
        }
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }

    private void updateFromX(float x) {
        float span = trackRight - trackLeft;
        float ratio = span <= 0f ? 0f : (x - trackLeft) / span;
        ratio = Math.max(0f, Math.min(1f, ratio));
        int raw = Math.round(MIN_DPI + ratio * (MAX_DPI - MIN_DPI));
        int normalized = clampAndQuantize(raw);
        if (normalized != dpi) {
            dpi = normalized;
            updateThumbX();
            updateContentDescription();
            if (listener != null) {
                listener.onDpiChanged(dpi);
            }
        }
    }

    private void updateContentDescription() {
        setContentDescription(String.format(Locale.ROOT, "鼠标 DPI 滑块，当前 %d DPI", dpi));
    }

    private int dp(float value) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value,
                getResources().getDisplayMetrics()));
    }

    private float sp(float value) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, value,
                getResources().getDisplayMetrics());
    }
}
