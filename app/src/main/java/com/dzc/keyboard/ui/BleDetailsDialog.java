package com.dzc.keyboard.ui;

import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.android.material.button.MaterialButton;

/**
 * Live BLE connection details. The Activity pushes fresh text on every RSSI
 * sample, MTU report and keyboard write completion while this dialog is open.
 */
public final class BleDetailsDialog extends Dialog {
    private final Context context;
    private final ThemeColors colors;
    private final TextView detailsView;
    private int dialogWidthPx;

    public BleDetailsDialog(Context context, ThemeColors colors) {
        super(context);
        this.context = context;
        this.colors = colors;
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        setCancelable(false);
        setCanceledOnTouchOutside(false);

        int screenWidth = context.getResources().getDisplayMetrics().widthPixels;
        dialogWidthPx = Math.min(dp(460), screenWidth - dp(24));

        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(16), dp(18), dp(10));
        GradientDrawable background = new GradientDrawable();
        background.setColor(colors.dialogBg);
        background.setCornerRadius(dp(22));
        background.setStroke(Math.max(1, dp(1)), colors.dialogDivider);
        root.setBackground(background);

        TextView title = new TextView(context);
        title.setText("蓝牙连接详情");
        title.setTextColor(colors.dialogText);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setIncludeFontPadding(false);
        root.addView(title, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView subtitle = new TextView(context);
        subtitle.setText("实时刷新 · 长按顶部蓝牙按钮可断开并重新扫描");
        subtitle.setTextColor(colors.accent);
        subtitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        LinearLayout.LayoutParams subtitleLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subtitleLp.topMargin = dp(5);
        root.addView(subtitle, subtitleLp);

        detailsView = new TextView(context);
        detailsView.setTextColor(colors.dialogText);
        detailsView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        detailsView.setTypeface(Typeface.MONOSPACE);
        detailsView.setLineSpacing(dp(2), 1f);
        detailsView.setTextIsSelectable(true);
        LinearLayout.LayoutParams detailsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        detailsLp.topMargin = dp(9);
        root.addView(detailsView, detailsLp);

        MaterialButton close = new MaterialButton(context);
        close.setText("关闭");
        close.setAllCaps(false);
        close.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        close.setTextColor(colors.dialogText);
        close.setBackgroundTintList(ColorStateList.valueOf(colors.dialogButtonBg));
        close.setRippleColor(ColorStateList.valueOf(colors.accent));
        close.setCornerRadius(dp(20));
        close.setMinWidth(0);
        close.setMinHeight(0);
        close.setInsetTop(0);
        close.setInsetBottom(0);
        close.setPadding(dp(16), dp(6), dp(16), dp(6));
        close.setOnClickListener(v -> dismiss());
        LinearLayout buttonRow = new LinearLayout(context);
        buttonRow.setGravity(Gravity.END);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowLp.topMargin = dp(6);
        buttonRow.addView(close, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(buttonRow, rowLp);

        setContentView(root);
    }

    public void updateDetails(String text) {
        detailsView.setText(text);
    }

    @Override
    protected void onStart() {
        super.onStart();
        Window window = getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            window.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                    | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL);
            WindowManager.LayoutParams lp = window.getAttributes();
            lp.width = dialogWidthPx;
            lp.height = WindowManager.LayoutParams.WRAP_CONTENT;
            lp.gravity = Gravity.TOP | Gravity.START;
            lp.x = dp(16);
            lp.y = dp(50);
            lp.dimAmount = 0f;
            window.setAttributes(lp);
            window.setLayout(dialogWidthPx, WindowManager.LayoutParams.WRAP_CONTENT);
        }
    }

    private int dp(float value) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value,
                context.getResources().getDisplayMetrics()));
    }
}
