package com.dzc.keyboard;

import android.Manifest;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.text.TextUtils;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.ArrayAdapter;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import com.dzc.keyboard.ble.BleFormat;
import com.dzc.keyboard.ble.BleCharacteristicItem;
import com.dzc.keyboard.ble.BleConnectionManager;
import com.dzc.keyboard.ble.BleDeviceItem;
import com.dzc.keyboard.ble.BleHistory;
import com.dzc.keyboard.ble.BleHistoryEntry;
import com.dzc.keyboard.ble.BleServiceGroup;
import com.dzc.keyboard.ble.QuickConnectPolicy;
import com.dzc.keyboard.core.Ch9329Protocol;
import com.dzc.keyboard.core.KeyDebouncer;
import com.dzc.keyboard.core.KeySpec;
import com.dzc.keyboard.core.KeyboardState;
import com.dzc.keyboard.core.MouseState;
import com.dzc.keyboard.ui.BleDetailsDialog;
import com.dzc.keyboard.ui.BlePickerDialog;
import com.dzc.keyboard.ui.DpiSliderView;
import com.dzc.keyboard.ui.MousePanelView;
import com.dzc.keyboard.ui.ThemeColors;
import com.dzc.keyboard.ui.TklKeyboardView;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.textfield.MaterialAutoCompleteTextView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Single-screen TKL keyboard demo.
 *
 * Current scope: appearance, responsive widget layout, multi-touch key /
 * combination state logging, and BLE scan/connect/characteristic selection.
 * No GATT characteristic data is read or written yet.
 */
public final class MainActivity extends AppCompatActivity
        implements TklKeyboardView.KeyTouchListener, BleConnectionManager.Listener,
        MousePanelView.Listener {
    private static final String STATE_LOG_ENABLED = "log_enabled";
    private static final int MAX_LOG_ENTRIES = 300;
    private static final int REQUEST_BLE_PERMISSIONS = 4101;
    private static final int REQUEST_ENABLE_BLUETOOTH = 4102;
    private static final String STATE_STARTUP_QUICK_CONNECT_PENDING =
            "startup_quick_connect_pending";
    private static final String PREFS_NAME = "keyboard_preferences";
    private static final String PREF_DEVICE_MODE = "device_mode";
    private static final String PREF_MOUSE_DPI = "mouse_dpi";
    private static final String PREF_BLE_HISTORY = "ble_history";
    private static final String PREF_LOG_ENABLED = "log_enabled";
    private static final long QUICK_CONNECT_TICK_MS = 50L;
    private static final String[] MODE_LABELS = {
            "模式0 · 键盘+鼠标+自定义HID",
            "模式1 · 单键盘",
            "模式2 · 键盘+鼠标"
    };
    private enum QuickConnectOrigin {
        STARTUP,
        PICKER,
        LINK_LOST
    }
    private static final int BLE_UI_DISCONNECTED = 0;
    private static final int BLE_UI_CONNECTING = 1;
    private static final int BLE_UI_CONNECTED = 2;
    /** 1200 DPI is the 1:1 baseline between physical touch delta and mouse counts. */
    private static final float MOUSE_COUNT_BASE_DPI = 1200f;
    private static final int MOUSE_MAX_DELTA_PER_FRAME = 127;
    /** Keep at most one mouse frame in flight; newer motion coalesces in pending deltas. */
    private static final int MOUSE_QUEUE_LOW_WATER = 1;
    private static final long MOUSE_MOTION_INTERVAL_MS = 4L;
    private static final String EMPTY_LOG_HINT =
            "暂无按键日志 · 按住 Ctrl / Shift / Alt / Win 再按其他键可记录组合键";

    private final KeyboardState keyboardState = new KeyboardState();
    private final MouseState mouseState = new MouseState();
    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private final ArrayList<String> logEntries = new ArrayList<>();
    private final SimpleDateFormat timeFormat = new SimpleDateFormat("HH:mm:ss.SSS", Locale.US);

    private ThemeColors colors;
    private View rootView;
    private TklKeyboardView keyboardView;
    private MaterialSwitch logSwitch;
    private MaterialButton bleButton;
    private MaterialAutoCompleteTextView modeDropdown;
    private MousePanelView mousePanel;
    private MaterialButton mouseTabButton;
    private ScrollView logScroll;
    private TextView logText;
    private boolean logEnabled;
    private int selectedDeviceMode = 1;
    private int mouseDpi = DpiSliderView.DEFAULT_DPI;
    private boolean mouseModeActive;
    private float pendingMouseDx;
    private float pendingMouseDy;
    private int pendingWheelNotches;
    /** True while the host has been told the touchpad left button is down. */
    private boolean touchpadLeftHeld;
    private final Runnable mouseMotionRunnable = this::drainMouseMotion;

    private BleConnectionManager bleManager;
    private BlePickerDialog blePickerDialog;
    private BleDetailsDialog bleDetailsDialog;
    private boolean pendingOpenPicker;
    /**
     * A cold app start should reconnect to the newest remembered device once.
     * The real start happens after the UI is visible so permission dialogs can
     * be attached to an already-created Activity.
     */
    private boolean startupQuickConnectPending;
    private boolean pickerReplacedConnection;
    private boolean pickerCommitted;
    private boolean pickerQuickConnect;
    private BleHistoryEntry pendingQuickConnectTarget;
    /** The remembered target of the currently usable connection. */
    private BleHistoryEntry activeBleTarget;
    /** A dropped connection that should be recovered once the app is visible again. */
    private BleHistoryEntry pendingUnexpectedReconnectTarget;
    private boolean activityResumed;
    private final ArrayList<BleHistoryEntry> bleHistory = new ArrayList<>();
    /** True while the 90-second automatic reconnect loop owns the connection. */
    private boolean quickConnectActive;
    private QuickConnectOrigin quickConnectOrigin;
    private BleHistoryEntry quickConnectTarget;
    /** Uptime at which the adapter went off while the retry loop was waiting for it. */
    private long quickConnectBluetoothOffSinceMs;
    private long quickConnectStartedMs;
    private int quickConnectAttempts;
    private boolean quickConnectAttemptInProgress;
    private long quickConnectAttemptStartedMs;
    private boolean quickConnectAttemptConnected;
    private long quickConnectNextAttemptAt;
    private String lastQuickConnectReason = "";
    private Boolean lastQuickFlashGreen;
    private final Runnable quickConnectRunnable = this::runQuickConnectTick;
    /**
     * Some stacks tear down the Bluetooth process when the adapter is turned
     * off without delivering a GATT disconnect to the app. Listen for the
     * adapter state as well so an unexpected loss still starts quick connect.
     */
    private final BroadcastReceiver bluetoothStateReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null
                    || !BluetoothAdapter.ACTION_STATE_CHANGED.equals(intent.getAction())) {
                return;
            }
            int state = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE,
                    BluetoothAdapter.ERROR);
            if (state == BluetoothAdapter.STATE_TURNING_OFF
                    || state == BluetoothAdapter.STATE_OFF) {
                handleBluetoothTurningOff();
            }
        }
    };
    private boolean bluetoothStateReceiverRegistered;
    private int bleUiState = BLE_UI_DISCONNECTED;
    private String bleStatusDetail;
    private int bleRssi = Integer.MIN_VALUE;
    private boolean keyboardLinkReady;
    private int bleTxSuccessCount;
    private int bleTxFailureCount;
    private String lastBleTxHex = "尚未发送";

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (savedInstanceState != null) {
            logEnabled = savedInstanceState.getBoolean(STATE_LOG_ENABLED, logEnabled);
        } else {
            startupQuickConnectPending = true;
        }
        logEnabled = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                .getBoolean(PREF_LOG_ENABLED, logEnabled);
        selectedDeviceMode = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                .getInt(PREF_DEVICE_MODE, 1);
        if (selectedDeviceMode < 0 || selectedDeviceMode >= MODE_LABELS.length) {
            selectedDeviceMode = 1;
        }
        mouseDpi = DpiSliderView.normalizeDpi(getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                .getInt(PREF_MOUSE_DPI, DpiSliderView.DEFAULT_DPI));
        bleHistory.clear();
        bleHistory.addAll(BleHistory.decode(getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                .getString(PREF_BLE_HISTORY, "")));

        Window window = getWindow();
        WindowCompat.setDecorFitsSystemWindows(window, false);
        window.setStatusBarColor(Color.TRANSPARENT);
        window.setNavigationBarColor(Color.TRANSPARENT);
        WindowManager.LayoutParams windowAttrs = window.getAttributes();
        windowAttrs.layoutInDisplayCutoutMode = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
                ? WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                : WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        window.setAttributes(windowAttrs);

        colors = ThemeColors.from(this);
        bleManager = new BleConnectionManager(this, this);
        if (!bluetoothStateReceiverRegistered) {
            ContextCompat.registerReceiver(this, bluetoothStateReceiver,
                    new IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED),
                    ContextCompat.RECEIVER_NOT_EXPORTED);
            bluetoothStateReceiverRegistered = true;
        }
        rootView = buildContent();
        setContentView(rootView);
        applySystemBarIconAppearance();

        // No inset/cutout padding: toolbar and keyboard extend edge-to-edge,
        // including the camera cutout column and the bottom screen edge.
        updateLogVisibility();
        rootView.post(this::enterImmersiveFullscreen);
        rootView.post(this::runStartupQuickConnectIfPending);
    }

    private void runStartupQuickConnectIfPending() {
        if (!startupQuickConnectPending) {
            return;
        }
        startupQuickConnectPending = false;
        if (isFinishing() || isDestroyed() || bleManager == null
                || blePickerDialog != null || quickConnectActive) {
            return;
        }
        BleHistoryEntry remembered = bleHistory.isEmpty() ? null : bleHistory.get(0);
        if (remembered == null || !remembered.isComplete()) {
            return;
        }
        pendingQuickConnectTarget = remembered;
        String[] missing = missingBlePermissions();
        if (missing.length > 0) {
            // Requesting from onCreate is allowed; the connection starts when
            // the Activity receives the permission result.
            ActivityCompat.requestPermissions(this, missing, REQUEST_BLE_PERMISSIONS);
            return;
        }
        continueStartupQuickConnectIfBluetoothReady();
    }

    private void continueStartupQuickConnectIfBluetoothReady() {
        if (pendingQuickConnectTarget == null) {
            return;
        }
        BluetoothManager bluetoothManager =
                (BluetoothManager) getSystemService(Context.BLUETOOTH_SERVICE);
        BluetoothAdapter adapter = bluetoothManager == null ? null : bluetoothManager.getAdapter();
        if (adapter == null) {
            pendingQuickConnectTarget = null;
            Toast.makeText(this, "此设备不支持蓝牙", Toast.LENGTH_SHORT).show();
            return;
        }
        if (!adapter.isEnabled()) {
            // Do not pop system Bluetooth dialogs at startup. Wait until the
            // user turns Bluetooth on; onResume below will then start it.
            appendLogLine(timestamp() + "  [蓝牙] 启动自动快速连接等待蓝牙开启");
            return;
        }
        BleHistoryEntry target = pendingQuickConnectTarget;
        pendingQuickConnectTarget = null;
        startQuickConnect(target, QuickConnectOrigin.STARTUP);
    }

    @Override
    protected void onResume() {
        super.onResume();
        activityResumed = true;
        if (pendingQuickConnectTarget != null && !quickConnectActive) {
            BluetoothManager bluetoothManager =
                    (BluetoothManager) getSystemService(Context.BLUETOOTH_SERVICE);
            BluetoothAdapter adapter =
                    bluetoothManager == null ? null : bluetoothManager.getAdapter();
            if (adapter != null && adapter.isEnabled() && missingBlePermissions().length == 0) {
                continueStartupQuickConnectIfBluetoothReady();
            }
        }
        if (pendingUnexpectedReconnectTarget != null && !quickConnectActive
                && missingBlePermissions().length == 0) {
            BleHistoryEntry target = pendingUnexpectedReconnectTarget;
            pendingUnexpectedReconnectTarget = null;
            startQuickConnect(target, QuickConnectOrigin.LINK_LOST);
        }
    }

    private View buildContent() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(colors.appBackground);

        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setBackgroundColor(colors.toolbarBackground);
        topBar.setPadding(dp(14), 0, dp(14), 0);

        logSwitch = new MaterialSwitch(this);
        logSwitch.setText("日志");
        logSwitch.setTextColor(colors.toolbarText);
        logSwitch.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        logSwitch.setChecked(logEnabled);
        logSwitch.setContentDescription("显示或隐藏按键日志");
        logSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
            logEnabled = isChecked;
            getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit()
                    .putBoolean(PREF_LOG_ENABLED, isChecked).apply();
            updateLogVisibility();
        });

        bleButton = new MaterialButton(this);
        bleButton.setAllCaps(false);
        bleButton.setTextColor(colors.bleDisconnectedText);
        bleButton.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        bleButton.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        bleButton.setSingleLine(true);
        bleButton.setEllipsize(TextUtils.TruncateAt.END);
        bleButton.setMaxWidth(dp(260));
        bleButton.setBackgroundTintList(ColorStateList.valueOf(colors.bleDisconnectedBg));
        bleButton.setRippleColor(ColorStateList.valueOf(colors.bleDisconnectedText));
        bleButton.setCornerRadius(dp(18));
        bleButton.setMinWidth(0);
        bleButton.setMinHeight(0);
        bleButton.setInsetTop(0);
        bleButton.setInsetBottom(0);
        bleButton.setPadding(dp(18), dp(7), dp(18), dp(7));
        bleButton.setContentDescription("连接蓝牙或查看蓝牙状态");
        bleButton.setOnClickListener(v -> onBleButtonClicked());
        bleButton.setOnLongClickListener(v -> onBleButtonLongClicked());
        renderBleButton();
        topBar.addView(bleButton, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // 蓝牙按钮在左，日志开关在其右侧。
        LinearLayout.LayoutParams logSwitchLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        logSwitchLp.leftMargin = dp(10);
        topBar.addView(logSwitch, logSwitchLp);

        View toolbarSpacer = new View(this);
        topBar.addView(toolbarSpacer, new LinearLayout.LayoutParams(0, 1, 1f));

        modeDropdown = new MaterialAutoCompleteTextView(this);
        GradientDrawable modeBackground = new GradientDrawable();
        modeBackground.setColor(colors.keyNormalBg);
        modeBackground.setCornerRadius(dp(18));
        modeBackground.setStroke(Math.max(1, dp(1)), colors.keyNormalStroke);
        modeDropdown.setBackground(modeBackground);
        modeDropdown.setText(MODE_LABELS[selectedDeviceMode], false);
        modeDropdown.setTextColor(colors.toolbarText);
        modeDropdown.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        modeDropdown.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        modeDropdown.setGravity(Gravity.CENTER_VERTICAL);
        modeDropdown.setPadding(dp(14), dp(8), dp(8), dp(8));
        modeDropdown.setSingleLine(true);
        modeDropdown.setCompoundDrawablePadding(dp(3));
        modeDropdown.setCompoundDrawablesRelativeWithIntrinsicBounds(
                0, 0, R.drawable.ic_mode_arrow, 0);
        ArrayAdapter<String> modeAdapter = new ArrayAdapter<String>(
                this, android.R.layout.simple_dropdown_item_1line, MODE_LABELS) {
            @Override
            public View getDropDownView(int position, View convertView, ViewGroup parent) {
                TextView row = (TextView) super.getDropDownView(position, convertView, parent);
                styleModeOptionRow(row, position);
                return row;
            }

            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                TextView row = (TextView) super.getView(position, convertView, parent);
                styleModeOptionRow(row, position);
                return row;
            }
        };
        modeDropdown.setAdapter(modeAdapter);
        GradientDrawable modePopupBackground = new GradientDrawable();
        modePopupBackground.setColor(colors.dialogBg);
        modePopupBackground.setCornerRadius(dp(12));
        modePopupBackground.setStroke(Math.max(1, dp(1)), colors.dialogDivider);
        modeDropdown.setDropDownBackgroundDrawable(modePopupBackground);
        modeDropdown.setDropDownVerticalOffset(dp(2));
        modeDropdown.setDropDownWidth(dp(270));
        modeDropdown.setInputType(InputType.TYPE_NULL);
        modeDropdown.setFocusable(false);
        modeDropdown.setFocusableInTouchMode(false);
        modeDropdown.setCursorVisible(false);
        modeDropdown.setThreshold(0);
        modeDropdown.setContentDescription("当前工作模式，点击选择");
        modeDropdown.setOnClickListener(v -> modeDropdown.showDropDown());
        modeDropdown.setOnItemClickListener((parent, view, position, id) ->
                selectDeviceMode(position));
        topBar.addView(modeDropdown, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        FrameLayout stage = new FrameLayout(this);
        stage.setBackgroundColor(colors.appBackground);

        keyboardView = new TklKeyboardView(this, colors);
        keyboardView.setKeyTouchListener(this);
        stage.addView(keyboardView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        mousePanel = new MousePanelView(this, colors, mouseDpi);
        mousePanel.setListener(this);
        mousePanel.setDpiChangeListener(dpi -> {
            mouseDpi = dpi;
            getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit()
                    .putInt(PREF_MOUSE_DPI, dpi).apply();
        });
        mousePanel.setVisibility(View.INVISIBLE);
        stage.addView(mousePanel, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        logScroll = new ScrollView(this);
        logScroll.setFillViewport(true);
        logScroll.setVerticalScrollBarEnabled(true);
        logScroll.setScrollbarFadingEnabled(false);
        logScroll.setClipToPadding(false);
        logScroll.setPadding(dp(18), dp(8), dp(18), dp(10));
        GradientDrawable logBackground = new GradientDrawable();
        logBackground.setShape(GradientDrawable.RECTANGLE);
        float corner = dp(16);
        logBackground.setCornerRadii(new float[]{
                corner, corner, corner, corner, corner, corner, corner, corner});
        logBackground.setColor(colors.logOverlayBg);
        logBackground.setStroke(Math.max(1, dp(1)), colors.logOverlayStroke);
        logScroll.setBackground(logBackground);
        logScroll.setVisibility(logEnabled ? View.VISIBLE : View.GONE);

        logText = new TextView(this);
        logText.setTypeface(Typeface.MONOSPACE);
        logText.setTextColor(colors.logText);
        logText.setTextSize(TypedValue.COMPLEX_UNIT_PX, spToPx(14f));
        logText.setLineSpacing(dp(2), 1f);
        logText.setTextIsSelectable(true);
        logText.setPadding(0, 0, 0, 0);
        logScroll.addView(logText, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        // Log is the bottom layer of the control area. Keyboard/mouse controls
        // draw above it and become translucent while the log is enabled.
        stage.addView(logScroll, 0, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        stage.addOnLayoutChangeListener((v, left, top, right, bottom,
                                         oldLeft, oldTop, oldRight, oldBottom) ->
                updateLogTextSize(bottom - top));

        root.addView(topBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(46)));

        LinearLayout contentRow = new LinearLayout(this);
        contentRow.setOrientation(LinearLayout.HORIZONTAL);
        contentRow.setBackgroundColor(colors.appBackground);
        contentRow.addView(stage, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.MATCH_PARENT, 1f));

        mouseTabButton = new MaterialButton(this);
        mouseTabButton.setText("鼠\n标");
        mouseTabButton.setAllCaps(false);
        mouseTabButton.setSingleLine(false);
        mouseTabButton.setMaxLines(2);
        mouseTabButton.setGravity(Gravity.CENTER);
        mouseTabButton.setIncludeFontPadding(false);
        mouseTabButton.setLineSpacing(dp(2), 1f);
        mouseTabButton.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f);
        mouseTabButton.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        mouseTabButton.setMinWidth(0);
        mouseTabButton.setMinHeight(0);
        mouseTabButton.setInsetTop(0);
        mouseTabButton.setInsetBottom(0);
        mouseTabButton.setPadding(0, 0, 0, 0);
        mouseTabButton.setCornerRadius(dp(16));
        mouseTabButton.setStrokeWidth(Math.max(1, dp(1)));
        mouseTabButton.setOnClickListener(v -> onMouseTabClicked());
        LinearLayout.LayoutParams mouseTabLp = new LinearLayout.LayoutParams(
                dp(44), ViewGroup.LayoutParams.MATCH_PARENT);
        mouseTabLp.topMargin = dp(3);
        mouseTabLp.bottomMargin = dp(3);
        mouseTabLp.rightMargin = dp(3);
        contentRow.addView(mouseTabButton, mouseTabLp);

        root.addView(contentRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        updateMouseModeUi();
        return root;
    }

    private boolean modeSupportsMouse() {
        return selectedDeviceMode == 0 || selectedDeviceMode == 2;
    }

    private void onMouseTabClicked() {
        if (!modeSupportsMouse()) {
            return;
        }
        setMouseModeActive(!mouseModeActive);
    }

    private void setMouseModeActive(boolean active) {
        if (!modeSupportsMouse()) {
            active = false;
        }
        if (active == mouseModeActive) {
            updateMouseTabStyle();
            return;
        }
        if (active) {
            if (keyboardView != null) {
                keyboardView.releaseAllPointers();
            }
            clearPendingMouseMotion();
            mouseModeActive = true;
            if (mousePanel != null) {
                mousePanel.releaseAll();
                mousePanel.setVisibility(View.VISIBLE);
            }
            if (keyboardView != null) {
                keyboardView.setVisibility(View.INVISIBLE);
            }
        } else {
            if (mousePanel != null) {
                mousePanel.releaseAll();
                mousePanel.setVisibility(View.INVISIBLE);
            }
            clearPendingMouseMotion();
            mouseModeActive = false;
            if (keyboardView != null) {
                keyboardView.setVisibility(View.VISIBLE);
            }
        }
        updateMouseTabStyle();
        appendLogLine(timestamp() + (mouseModeActive
                ? "  [鼠标] 切换到鼠标界面，触控板相对移动与左中右键已启用"
                : "  [鼠标] 切回键盘界面"));
    }

    private void updateMouseModeUi() {
        if (mouseTabButton == null || mousePanel == null || keyboardView == null) {
            return;
        }
        boolean supportsMouse = modeSupportsMouse();
        if (!supportsMouse && mouseModeActive) {
            mousePanel.releaseAll();
            clearPendingMouseMotion();
            mouseModeActive = false;
            mousePanel.setVisibility(View.INVISIBLE);
            keyboardView.setVisibility(View.VISIBLE);
            appendLogLine(timestamp() + "  [鼠标] 当前为模式1单键盘，已自动切回键盘界面");
        }
        mouseTabButton.setVisibility(supportsMouse ? View.VISIBLE : View.GONE);
        updateMouseTabStyle();
    }

    private void updateMouseTabStyle() {
        if (mouseTabButton == null) {
            return;
        }
        mouseTabButton.setTextColor(mouseModeActive ? colors.onAccent : colors.accent);
        mouseTabButton.setBackgroundTintList(ColorStateList.valueOf(
                mouseModeActive ? colors.accent : colors.keyNormalBg));
        mouseTabButton.setStrokeColor(ColorStateList.valueOf(
                mouseModeActive ? colors.accent : colors.keyNormalStroke));
        mouseTabButton.setRippleColor(ColorStateList.valueOf(
                mouseModeActive ? colors.onAccent : colors.accent));
        mouseTabButton.setContentDescription(mouseModeActive
                ? "当前为鼠标界面，点击切换到键盘" : "鼠标，点击切换到鼠标界面");
    }

    @Override
    public void onMouseButtonStateChanged(int button, boolean pressed) {
        boolean changed = mouseState.setPressed(button, pressed);
        if (!changed) {
            return;
        }
        StringBuilder line = new StringBuilder(timestamp()).append("  [鼠标] ")
                .append(MousePanelView.buttonName(button))
                .append(pressed ? " ↓ 按下" : " ↑ 抬起");
        if (mouseModeActive && keyboardLinkReady && bleManager != null) {
            byte[] frame = Ch9329Protocol.relativeMouseFrame(
                    activeMouseButtons(), 0, 0, 0);
            if (bleManager.queueMouseFrame(frame)) {
                line.append("  ｜  TX: ").append(Ch9329Protocol.toHex(frame));
                refreshBleDetailsDialog();
            } else {
                line.append("  ｜  !未发送：写入队列不可用或已满");
            }
        }
        appendLogLine(line.toString());
    }

    @Override
    public void onTouchpadMove(float dxPixels, float dyPixels) {
        if (!mouseModeActive || !modeSupportsMouse() || !keyboardLinkReady
                || bleManager == null) {
            return;
        }
        float scale = mouseDpi / MOUSE_COUNT_BASE_DPI;
        pendingMouseDx += dxPixels * scale;
        pendingMouseDy += dyPixels * scale;
        uiHandler.removeCallbacks(mouseMotionRunnable);
        drainMouseMotion();
    }

    /**
     * Complete two-frame click pair for secondary=true (right button) and for
     * the second click of a non-drag double tap (secondary=false). A single
     * one-finger left tap is never sent here: its press/release is owned by
     * the withheld-release click cycle in {@link #onTouchpadLeftTapHold()}.
     */
    @Override
    public void onTouchpadTap(boolean secondary) {
        if (!mouseModeActive || !modeSupportsMouse()) {
            return;
        }
        if (!secondary && touchpadLeftHeld) {
            // The second click is only valid after the first click was released.
            return;
        }
        boolean send = keyboardLinkReady && bleManager != null;
        byte[] pressFrame = null;
        byte[] releaseFrame = null;
        boolean pressSent = false;
        boolean releaseSent = false;
        if (send) {
            int before = activeMouseButtons();
            int pressedButton = secondary ? MouseState.BUTTON_RIGHT : MouseState.BUTTON_LEFT;
            pressFrame = Ch9329Protocol.relativeMouseFrame(before | pressedButton, 0, 0, 0);
            // Release back to the physical-button baseline. This keeps a
            // held physical left/right button down if a tap arrives meanwhile.
            releaseFrame = Ch9329Protocol.relativeMouseFrame(before, 0, 0, 0);
            pressSent = bleManager.queueMouseFrame(pressFrame);
            if (pressSent) {
                releaseSent = bleManager.queueMouseFrame(releaseFrame);
            }
            if (pressSent) {
                refreshBleDetailsDialog();
            }
        }
        StringBuilder line = new StringBuilder(timestamp()).append("  [鼠标] 触控板")
                .append(secondary ? "双指轻点 → 右键" : "快速双击 → 第二次左键");
        if (!send) {
            line.append("  ｜  !未发送：蓝牙未就绪");
        } else if (!pressSent) {
            line.append("  ｜  !未发送：写入队列不可用或已满");
        } else if (!releaseSent) {
            line.append("  ｜  TX按下: ").append(Ch9329Protocol.toHex(pressFrame))
                    .append("  ｜  !抬起帧未入队：写入队列不可用或已满");
        } else {
            line.append("  ｜  TX: ").append(Ch9329Protocol.toHex(pressFrame))
                    .append(" → ").append(Ch9329Protocol.toHex(releaseFrame));
        }
        appendLogLine(line.toString());
        if (pressSent && releaseSent) {
            pulseTouchpadFeedback(secondary);
        }
    }

    @Override
    public void onTouchpadWheel(int wheelDelta) {
        if (!mouseModeActive || !modeSupportsMouse() || wheelDelta == 0) {
            return;
        }
        int target = Math.max(-MOUSE_MAX_DELTA_PER_FRAME,
                Math.min(MOUSE_MAX_DELTA_PER_FRAME, pendingWheelNotches + wheelDelta));
        pendingWheelNotches = target;
        drainMouseMotion();
    }

    /**
     * One-finger tap: send ONLY the left-button press. Its release is withheld
     * for the double-tap window, so a nearby second touch can continue the same
     * press as a drag without any release frame in between.
     */
    @Override
    public void onTouchpadLeftTapHold() {
        if (!mouseModeActive || !modeSupportsMouse()) {
            touchpadLeftHeld = false;
            return;
        }
        if (touchpadLeftHeld) {
            return;
        }
        // activeMouseButtons() reads touchpadLeftHeld, so set it before the
        // press snapshot is built; otherwise the frame would lack the LMB bit.
        touchpadLeftHeld = true;
        boolean sent = sendTouchpadButtonSnapshot(true,
                "  [鼠标] 触控板单指轻点 → 左键按下（暂不抬起，等待附近第二次触摸）");
        if (!sent) {
            // The press frame never entered the write queue: the host was not
            // pressed, so retract the local held state and do not hold a ghost
            // click or try to release a button the host never saw down.
            touchpadLeftHeld = false;
            return;
        }
    }

    /** The window elapsed without a nearby second touch, or a far/other touch arrived. */
    @Override
    public void onTouchpadLeftTapRelease() {
        if (!touchpadLeftHeld) {
            return;
        }
        // Clear before building the release snapshot: activeMouseButtons() must
        // no longer contain the touchpad-held left bit, or the host would get a
        // "release" frame that still says left-button-down.
        touchpadLeftHeld = false;
        sendTouchpadButtonSnapshot(false,
                "  [鼠标] 触控板单指点击结束 → 松开左键");
    }

    /**
     * A nearby second tap lifted without sliding past the drag threshold:
     * finish the withheld first click with its release, then send an ordinary
     * independent second left press/release pair (a real double click).
     */
    @Override
    public void onTouchpadDoubleTap() {
        if (!mouseModeActive || !modeSupportsMouse()) {
            return;
        }
        if (touchpadLeftHeld) {
            touchpadLeftHeld = false;
            sendTouchpadButtonSnapshot(false,
                    "  [鼠标] 触控板快速双击 → 松开第一次左键");
        }
        onTouchpadTap(false);
    }

    /**
     * A nearby second touch arrived within the window. The first press is still
     * held on the wire: do NOT send a press or a release here, just enter drag
     * mode so all following movement frames carry the left-button bit.
     */
    @Override
    public void onTouchpadDragStart() {
        if (!mouseModeActive || !modeSupportsMouse()) {
            touchpadLeftHeld = false;
            return;
        }
        appendLogLine(timestamp()
                + "  [鼠标] 附近第二次触摸移动 → 沿用已按住的左键拖动（不发送新按下/不提前松键）");
    }

    /** The dragging finger lifted/cancelled (or input ended): now release the held left button. */
    @Override
    public void onTouchpadDragEnd() {
        if (!touchpadLeftHeld) {
            return;
        }
        touchpadLeftHeld = false;
        sendTouchpadButtonSnapshot(false,
                "  [鼠标] 触控板拖动结束 → 松开左键");
    }

    /**
     * Queues one zero-motion button snapshot (press or release) for the
     * touchpad click/drag cycle and records it in the local single-line log.
     */
    private boolean sendTouchpadButtonSnapshot(boolean leftPressed, String logPrefix) {
        StringBuilder line = new StringBuilder(timestamp()).append(logPrefix);
        boolean sent = false;
        if (keyboardLinkReady && bleManager != null) {
            byte[] frame = Ch9329Protocol.relativeMouseFrame(
                    activeMouseButtons(), 0, 0, 0);
            if (bleManager.queueMouseFrame(frame)) {
                sent = true;
                line.append("  ｜  TX: ").append(Ch9329Protocol.toHex(frame));
                refreshBleDetailsDialog();
            } else {
                line.append("  ｜  !").append(leftPressed ? "按下" : "抬起")
                        .append("帧未入队：写入队列不可用或已满");
            }
        } else {
            line.append("  ｜  !未发送：蓝牙未就绪");
        }
        appendLogLine(line.toString());
        return sent;
    }

    /** Current wire button mask including a touchpad drag-held left button. */
    private int activeMouseButtons() {
        return mouseState.getButtons()
                | (touchpadLeftHeld ? MouseState.BUTTON_LEFT : 0);
    }

    private void pulseTouchpadFeedback(boolean secondary) {
        try {
            Vibrator vibrator = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
            if (vibrator != null && vibrator.hasVibrator()) {
                vibrator.vibrate(VibrationEffect.createOneShot(
                        secondary ? 26L : 14L, VibrationEffect.DEFAULT_AMPLITUDE));
            }
        } catch (RuntimeException ignored) {
            // Haptics are optional feedback; never let them block a click.
        }
    }

    /**
     * Converts accumulated touch motion into signed-byte CH9329 relative mouse
     * frames. Large motion is split into chunks; if GATT is busy, new finger
     * deltas keep accumulating and are coalesced into the next available frame.
     */
    private void drainMouseMotion() {
        uiHandler.removeCallbacks(mouseMotionRunnable);
        if (!mouseModeActive || !modeSupportsMouse() || !keyboardLinkReady
                || bleManager == null) {
            pendingMouseDx = 0f;
            pendingMouseDy = 0f;
            return;
        }
        if (Math.abs(pendingMouseDx) < 1f && Math.abs(pendingMouseDy) < 1f
                && pendingWheelNotches == 0) {
            return;
        }
        if (bleManager.pendingWriteCount() >= MOUSE_QUEUE_LOW_WATER) {
            uiHandler.postDelayed(mouseMotionRunnable, MOUSE_MOTION_INTERVAL_MS);
            return;
        }
        int dx = (int) Math.max(-MOUSE_MAX_DELTA_PER_FRAME,
                Math.min(MOUSE_MAX_DELTA_PER_FRAME, Math.round(pendingMouseDx)));
        int dy = (int) Math.max(-MOUSE_MAX_DELTA_PER_FRAME,
                Math.min(MOUSE_MAX_DELTA_PER_FRAME, Math.round(pendingMouseDy)));
        int wheel = Math.max(-MOUSE_MAX_DELTA_PER_FRAME,
                Math.min(MOUSE_MAX_DELTA_PER_FRAME, pendingWheelNotches));
        if (dx == 0 && dy == 0 && wheel == 0) {
            return;
        }
        byte[] frame = Ch9329Protocol.relativeMouseFrame(
                activeMouseButtons(), dx, dy, wheel);
        if (!bleManager.queueMouseFrame(frame)) {
            uiHandler.postDelayed(mouseMotionRunnable, MOUSE_MOTION_INTERVAL_MS);
            return;
        }
        pendingMouseDx -= dx;
        pendingMouseDy -= dy;
        pendingWheelNotches -= wheel;
        refreshBleDetailsDialog();
        if (Math.abs(pendingMouseDx) >= 1f || Math.abs(pendingMouseDy) >= 1f
                || pendingWheelNotches != 0) {
            uiHandler.postDelayed(mouseMotionRunnable, MOUSE_MOTION_INTERVAL_MS);
        }
    }

    private void clearPendingMouseMotion() {
        pendingMouseDx = 0f;
        pendingMouseDy = 0f;
        pendingWheelNotches = 0;
        uiHandler.removeCallbacks(mouseMotionRunnable);
        if (touchpadLeftHeld) {
            // Release a drag-held left button first so a cancelled gesture can
            // never leave the host with the left button stuck down.
            // Clear before building the release frame so it carries button=0.
            touchpadLeftHeld = false;
            sendTouchpadButtonSnapshot(false,
                    "  [鼠标] 触控板输入结束或切换 → 松开左键");
        }
        if (mousePanel != null) {
            mousePanel.cancelTouchpadGesture();
        }
    }

    private void selectDeviceMode(int mode) {
        if (mode < 0 || mode >= MODE_LABELS.length) {
            return;
        }
        boolean changed = mode != selectedDeviceMode;
        selectedDeviceMode = mode;
        if (modeDropdown != null) {
            modeDropdown.setText(MODE_LABELS[mode], false);
            modeDropdown.dismissDropDown();
            modeDropdown.setContentDescription("当前工作模式：" + MODE_LABELS[mode] + "，点击选择");
        }
        if (changed) {
            getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit()
                    .putInt(PREF_DEVICE_MODE, mode).apply();
            String note = mode == 1
                    ? "单键盘，无鼠标切换条"
                    : "键盘+鼠标，鼠标界面与实际发送已启用";
            appendLogLine(timestamp() + "  [配置] 工作模式 → " + MODE_LABELS[mode]
                    + "（" + note + "）");
        }
        updateMouseModeUi();
    }

    private void styleModeOptionRow(TextView row, int position) {
        boolean selected = position == selectedDeviceMode;
        row.setText(selected ? "✓  " + MODE_LABELS[position] : MODE_LABELS[position]);
        row.setTextColor(selected ? colors.accent : colors.dialogText);
        row.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        row.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL),
                selected ? Typeface.BOLD : Typeface.NORMAL);
        row.setPadding(dp(16), dp(12), dp(16), dp(12));
        if (selected) {
            GradientDrawable highlight = new GradientDrawable();
            highlight.setColor(Color.argb(0x2E, Color.red(colors.accent),
                    Color.green(colors.accent), Color.blue(colors.accent)));
            highlight.setCornerRadius(dp(10));
            row.setBackground(highlight);
        } else {
            row.setBackgroundColor(Color.TRANSPARENT);
        }
    }

    // ---------------------------------------------------------------------
    // BLE picker: permissions -> scan -> connect -> choose characteristic
    // ---------------------------------------------------------------------

    private void onBleButtonClicked() {
        if (quickConnectActive) {
            stopQuickConnectLoop(false);
            return;
        }
        if (bleUiState == BLE_UI_CONNECTED && bleManager != null
                && bleManager.isReady() && bleManager.getSelectedCharacteristicObject() != null) {
            showBleDetails();
            return;
        }
        startBleScanFlow();
    }

    private boolean onBleButtonLongClicked() {
        if (blePickerDialog != null && blePickerDialog.isShowing()) {
            return true;
        }
        if (quickConnectActive) {
            stopQuickConnectLoop(false);
        }
        if (bleUiState != BLE_UI_DISCONNECTED || bleManager.hasGatt()) {
            // Explicit user disconnect is intentional: never auto-reconnect it.
            activeBleTarget = null;
            pendingUnexpectedReconnectTarget = null;
            keyboardLinkReady = false;
            if (keyboardView != null) {
                keyboardView.releaseAllPointers();
            }
            if (mousePanel != null) {
                mousePanel.releaseAll();
            }
            clearPendingMouseMotion();
            dismissBleDetails();
            bleManager.disconnect();
            showBleDisconnected();
            appendLogLine(timestamp() + "  [蓝牙] 长按状态按钮：断开当前连接，重新扫描");
        }
        startBleScanFlow();
        return true;
    }

    private void startBleScanFlow() {
        if (blePickerDialog != null && blePickerDialog.isShowing()) {
            return;
        }
        if (quickConnectActive) {
            stopQuickConnectLoop(false);
        }
        // Manual scanning takes over; do not let a deferred startup reconnect
        // race with the picker after a Bluetooth-enable dialog returns.
        pendingQuickConnectTarget = null;
        pendingUnexpectedReconnectTarget = null;
        activeBleTarget = null;
        pendingOpenPicker = true;
        String[] missing = missingBlePermissions();
        if (missing.length > 0) {
            ActivityCompat.requestPermissions(this, missing, REQUEST_BLE_PERMISSIONS);
            return;
        }
        continueOpeningPickerIfBluetoothReady();
    }

    private String[] missingBlePermissions() {
        List<String> missing = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_SCAN)
                    != PackageManager.PERMISSION_GRANTED) {
                missing.add(Manifest.permission.BLUETOOTH_SCAN);
            }
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT)
                    != PackageManager.PERMISSION_GRANTED) {
                missing.add(Manifest.permission.BLUETOOTH_CONNECT);
            }
        } else if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
            missing.add(Manifest.permission.ACCESS_FINE_LOCATION);
        }
        return missing.toArray(new String[0]);
    }

    private void continueOpeningPickerIfBluetoothReady() {
        BluetoothManager bluetoothManager =
                (BluetoothManager) getSystemService(Context.BLUETOOTH_SERVICE);
        BluetoothAdapter adapter = bluetoothManager == null ? null : bluetoothManager.getAdapter();
        if (adapter == null) {
            pendingOpenPicker = false;
            Toast.makeText(this, "此设备不支持蓝牙", Toast.LENGTH_SHORT).show();
            return;
        }
        if (!adapter.isEnabled()) {
            try {
                startActivityForResult(
                        new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE),
                        REQUEST_ENABLE_BLUETOOTH);
            } catch (RuntimeException e) {
                pendingOpenPicker = false;
                Toast.makeText(this, "无法打开系统蓝牙开关", Toast.LENGTH_SHORT).show();
            }
            return;
        }
        pendingOpenPicker = false;
        openBlePicker();
    }

    private void openBlePicker() {
        if (blePickerDialog != null && blePickerDialog.isShowing()) {
            return;
        }
        pickerCommitted = false;
        pickerReplacedConnection = false;
        pickerQuickConnect = false;
        BlePickerDialog dialog = new BlePickerDialog(this, colors, bleManager, bleHistory,
                new BlePickerDialog.SelectionListener() {
                    @Override
                    public void onCharacteristicChosen(BleDeviceItem device, BleServiceGroup service,
                                                       BleCharacteristicItem characteristic) {
                        onCharacteristicChosenFromPicker(device, service, characteristic);
                    }

                    @Override
                    public void onQuickConnectRequested(BleHistoryEntry entry) {
                        startQuickConnectFromPicker(entry);
                    }

                    @Override
                    public void onHistoryEntryDeleted(BleHistoryEntry entry) {
                        removeBleHistoryEntry(entry);
                    }
                });
        dialog.setOnDismissListener(d -> {
            if (blePickerDialog == d) {
                blePickerDialog = null;
            }
            bleManager.stopScan();
            if (!pickerCommitted && !pickerQuickConnect && pickerReplacedConnection) {
                bleManager.disconnect();
                keyboardLinkReady = false;
                showBleDisconnected();
            }
            pickerReplacedConnection = false;
            pickerQuickConnect = false;
        });
        blePickerDialog = dialog;
        dialog.show();
        appendLogLine(timestamp() + "  [蓝牙] 打开设备选择窗口，开始搜索附近 BLE 设备");
        bleManager.startScan();
    }

    private void onCharacteristicChosenFromPicker(BleDeviceItem device, BleServiceGroup service,
                                                   BleCharacteristicItem characteristic) {
        if (!characteristic.isWritable()) {
            appendLogLine(timestamp() + "  [蓝牙] 特征 " + characteristic.shortUuid()
                    + " 不支持写入，请选择带 WRITE 属性的特征");
            if (blePickerDialog != null) {
                blePickerDialog.showCharacteristicMessage(
                        "该特征只支持 " + characteristic.propertiesLabel()
                                + "，不能写入。请选择带 WRITE 的特征（设备测试选 FFF1）。");
            }
            return;
        }
        if (!bleManager.selectCharacteristic(service.uuid, characteristic.uuid)) {
            appendLogLine(timestamp() + "  [蓝牙] 选择特征失败：连接已断开或特征不存在");
            if (blePickerDialog != null) {
                blePickerDialog.showFailure("选择特征时连接已断开");
            }
            return;
        }
        BleDeviceItem connected = bleManager.getActiveDevice();
        int rssi = connected == null ? device.rssi() : connected.rssi();
        keyboardLinkReady = true;
        showBleConnected(characteristic.shortUuid(), rssi);
        appendLogLine(timestamp() + "  [蓝牙] 已选择 " + device.displayName()
                + " · 服务 " + service.shortUuid() + " · 特征 "
                + characteristic.shortUuid() + " [" + characteristic.propertiesLabel() + "]");
        pickerCommitted = true;
        activeBleTarget = rememberBleTarget(device, service.uuid.toString(),
                characteristic.uuid.toString());
        pendingUnexpectedReconnectTarget = null;
        if (blePickerDialog != null) {
            blePickerDialog.dismiss();
        }
    }

    /** Remember the exact service/characteristic so quick reconnect does not ask again. */
    private BleHistoryEntry rememberBleTarget(BleDeviceItem device, String serviceUuid,
                                              String characteristicUuid) {
        if (device == null || device.address == null) {
            return null;
        }
        BleHistoryEntry entry = new BleHistoryEntry(device.address, device.displayName(),
                serviceUuid, characteristicUuid, System.currentTimeMillis());
        List<BleHistoryEntry> updated = BleHistory.remember(bleHistory, entry);
        bleHistory.clear();
        bleHistory.addAll(updated);
        getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit()
                .putString(PREF_BLE_HISTORY, BleHistory.encode(bleHistory)).apply();
        return entry;
    }

    /** Long-press delete in the picker: forget one remembered target and persist immediately. */
    private void removeBleHistoryEntry(BleHistoryEntry removed) {
        if (removed == null) {
            return;
        }
        List<BleHistoryEntry> remaining = new ArrayList<>();
        for (BleHistoryEntry entry : bleHistory) {
            if (!entry.address.equalsIgnoreCase(removed.address)) {
                remaining.add(entry);
            }
        }
        bleHistory.clear();
        bleHistory.addAll(remaining);
        getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit()
                .putString(PREF_BLE_HISTORY, BleHistory.encode(bleHistory)).apply();
        if (activeBleTarget != null
                && activeBleTarget.address.equalsIgnoreCase(removed.address)) {
            activeBleTarget = null;
        }
        if (pendingUnexpectedReconnectTarget != null
                && pendingUnexpectedReconnectTarget.address.equalsIgnoreCase(removed.address)) {
            pendingUnexpectedReconnectTarget = null;
        }
        appendLogLine(timestamp() + "  [蓝牙] 已删除已连接过的设备：" + removed.displayName()
                + "（" + removed.address + "）");
    }

    /**
     * Close the dialog immediately, expose the keyboard/mouse controls, then
     * reconnect to the remembered address and characteristic without asking
     * the user to choose again.
     */
    private void startQuickConnectFromPicker(BleHistoryEntry entry) {
        if (entry == null || !entry.isComplete()) {
            return;
        }
        if (blePickerDialog != null) {
            pickerQuickConnect = true;
            pickerCommitted = true;
            blePickerDialog.dismiss();
        }
        startQuickConnect(entry, QuickConnectOrigin.PICKER);
    }

    /**
     * Starts the automatic retry loop (90 s window, 160 ms between attempts)
     * for a remembered address/service/characteristic. It is used on cold
     * start, by the picker, and when a usable link is lost unexpectedly.
     */
    private void startQuickConnect(BleHistoryEntry entry, QuickConnectOrigin origin) {
        if (entry == null || !entry.isComplete()) {
            return;
        }
        stopQuickConnectLoop(true);
        pendingUnexpectedReconnectTarget =
                origin == QuickConnectOrigin.LINK_LOST ? entry : null;
        if (bleManager != null) {
            bleManager.stopScan();
            bleManager.disconnect();
        }
        keyboardLinkReady = false;
        if (keyboardView != null) {
            keyboardView.releaseAllPointers();
        }
        if (mousePanel != null) {
            mousePanel.releaseAll();
        }
        clearPendingMouseMotion();
        dismissBleDetails();
        bleTxSuccessCount = 0;
        bleTxFailureCount = 0;
        lastBleTxHex = "尚未发送";
        bleRssi = Integer.MIN_VALUE;
        bleStatusDetail = null;
        quickConnectTarget = entry;
        quickConnectOrigin = origin;
        quickConnectStartedMs = SystemClock.uptimeMillis();
        quickConnectAttempts = 0;
        quickConnectAttemptInProgress = false;
        quickConnectAttemptConnected = false;
        quickConnectNextAttemptAt = quickConnectStartedMs;
        lastQuickConnectReason = "";
        lastQuickFlashGreen = null;
        quickConnectActive = true;
        bleUiState = BLE_UI_CONNECTING;
        renderBleButton();
        uiHandler.removeCallbacks(quickConnectRunnable);
        uiHandler.post(quickConnectRunnable);
        if (origin == QuickConnectOrigin.STARTUP) {
            appendLogLine(timestamp() + "  [蓝牙] 启动自动快速连接 " + entry.displayName()
                    + "（" + entry.address + "）：90 秒内自动重试");
        } else if (origin == QuickConnectOrigin.LINK_LOST) {
            appendLogLine(timestamp() + "  [蓝牙] 蓝牙连接非正常断开，自动进入快速连接模式："
                    + entry.displayName() + "（" + entry.address + "），90 秒内自动重试");
        } else {
            appendLogLine(timestamp() + "  [蓝牙] 快速连接 " + entry.displayName()
                    + "（" + entry.address + "）：已关闭窗口，90 秒内自动重试");
        }
    }

    private void runQuickConnectTick() {
        if (!quickConnectActive || quickConnectTarget == null || bleManager == null) {
            return;
        }
        // A disabled adapter cannot connect. Pause, rather than burn the 90 s
        // retry budget, until Bluetooth is on again.
        if (!isBluetoothAdapterEnabled()) {
            if (quickConnectBluetoothOffSinceMs == 0L) {
                quickConnectBluetoothOffSinceMs = SystemClock.uptimeMillis();
            }
            lastQuickConnectReason = "蓝牙未开启";
            renderBleButton();
            uiHandler.postDelayed(quickConnectRunnable, QUICK_CONNECT_TICK_MS);
            return;
        }
        long now = SystemClock.uptimeMillis();
        if (quickConnectBluetoothOffSinceMs > 0L) {
            // Do not count the time Bluetooth was off against the 90 s budget,
            // and retry immediately once the adapter is back on.
            quickConnectStartedMs += Math.max(0L, now - quickConnectBluetoothOffSinceMs);
            quickConnectBluetoothOffSinceMs = 0L;
            quickConnectAttemptInProgress = false;
            quickConnectAttemptConnected = false;
            quickConnectNextAttemptAt = now;
        }
        if (!QuickConnectPolicy.isWithinWindow(quickConnectStartedMs, now)) {
            stopQuickConnectLoop(true);
            return;
        }
        if (quickConnectAttemptInProgress) {
            long timeout = quickConnectAttemptConnected
                    ? QuickConnectPolicy.ESTABLISH_TIMEOUT_MS
                    : QuickConnectPolicy.ATTEMPT_TIMEOUT_MS;
            if (now - quickConnectAttemptStartedMs >= timeout) {
                quickConnectAttemptInProgress = false;
                quickConnectAttemptConnected = false;
                lastQuickConnectReason = "尝试超时";
                bleManager.disconnect();
                keyboardLinkReady = false;
                quickConnectNextAttemptAt = now + QuickConnectPolicy.RETRY_DELAY_MS;
            }
        }
        if (!quickConnectAttemptInProgress && now >= quickConnectNextAttemptAt) {
            startQuickConnectAttempt();
        }
        renderBleButton();
        uiHandler.postDelayed(quickConnectRunnable, QUICK_CONNECT_TICK_MS);
    }

    private void startQuickConnectAttempt() {
        BleHistoryEntry entry = quickConnectTarget;
        if (entry == null || !entry.isComplete()) {
            stopQuickConnectLoop(false);
            return;
        }
        BluetoothManager bluetoothManager =
                (BluetoothManager) getSystemService(Context.BLUETOOTH_SERVICE);
        BluetoothAdapter adapter = bluetoothManager == null ? null : bluetoothManager.getAdapter();
        if (adapter == null || !adapter.isEnabled()) {
            lastQuickConnectReason = "蓝牙未开启";
            quickConnectNextAttemptAt = SystemClock.uptimeMillis()
                    + QuickConnectPolicy.RETRY_DELAY_MS;
            return;
        }
        BluetoothDevice device;
        try {
            device = adapter.getRemoteDevice(entry.address);
        } catch (IllegalArgumentException e) {
            stopQuickConnectLoop(false);
            Toast.makeText(this, "保存的蓝牙地址无效", Toast.LENGTH_SHORT).show();
            return;
        }
        quickConnectAttempts++;
        quickConnectAttemptStartedMs = SystemClock.uptimeMillis();
        quickConnectAttemptConnected = false;
        quickConnectAttemptInProgress = true;
        BleDeviceItem item = new BleDeviceItem(device, entry.address, entry.name, Integer.MIN_VALUE);
        keyboardLinkReady = false;
        // Manager.connect() stops any scan, releases the previous attempt and emits onConnecting.
        bleManager.connect(item);
    }

    private boolean isQuickConnectAttemptCandidate(BleDeviceItem device) {
        if (!quickConnectActive || quickConnectTarget == null || device == null
                || device.address == null) {
            return false;
        }
        return quickConnectTarget.address.equalsIgnoreCase(device.address);
    }

    /**
     * Called once services are discovered during quick reconnect. Selects the
     * remembered writable characteristic immediately; no dialog is shown.
     */
    private boolean tryCompleteQuickConnect(BleDeviceItem device) {
        if (!isQuickConnectAttemptCandidate(device) || bleManager == null) {
            return false;
        }
        UUID serviceUuid;
        UUID characteristicUuid;
        try {
            serviceUuid = UUID.fromString(quickConnectTarget.serviceUuid);
            characteristicUuid = UUID.fromString(quickConnectTarget.characteristicUuid);
        } catch (IllegalArgumentException e) {
            lastQuickConnectReason = "保存的特征无效";
            return false;
        }
        BluetoothGattCharacteristic found =
                bleManager.findCharacteristic(serviceUuid, characteristicUuid);
        if (found == null || !BleConnectionManager.isWritableProperties(found.getProperties())) {
            lastQuickConnectReason = "保存的特征不存在或不可写";
            return false;
        }
        if (!bleManager.selectCharacteristic(serviceUuid, characteristicUuid)) {
            lastQuickConnectReason = "特征选择失败";
            return false;
        }
        BleDeviceItem active = bleManager.getActiveDevice();
        int rssi = active == null ? device.rssi() : active.rssi();
        String shortCharacteristic;
        try {
            shortCharacteristic = BleFormat.shortUuid(characteristicUuid);
        } catch (RuntimeException e) {
            shortCharacteristic = characteristicUuid.toString();
        }
        String shortService = BleFormat.shortUuid(serviceUuid);
        stopQuickConnectLoopInternal();
        keyboardLinkReady = true;
        activeBleTarget = quickConnectTarget;
        pendingUnexpectedReconnectTarget = null;
        bleTxSuccessCount = 0;
        bleTxFailureCount = 0;
        lastBleTxHex = "尚未发送";
        showBleConnected(shortCharacteristic, rssi);
        appendLogLine(timestamp() + "  [蓝牙] 快速连接成功：" + device.displayName()
                + " · 服务 " + shortService + " · 特征 " + shortCharacteristic
                + "，第 " + quickConnectAttempts + " 次尝试，已可直接使用键盘鼠标");
        refreshBleDetailsDialog();
        return true;
    }

    private void stopQuickConnectLoop(boolean timedOut) {
        boolean wasActive = quickConnectActive;
        String name = quickConnectTarget == null ? "" : quickConnectTarget.displayName();
        stopQuickConnectLoopInternal();
        if (!wasActive) {
            return;
        }
        pendingUnexpectedReconnectTarget = null;
        activeBleTarget = null;
        keyboardLinkReady = false;
        if (bleManager != null) {
            bleManager.disconnect();
        }
        if (keyboardView != null) {
            keyboardView.releaseAllPointers();
        }
        if (mousePanel != null) {
            mousePanel.releaseAll();
        }
        clearPendingMouseMotion();
        dismissBleDetails();
        showBleDisconnected();
        if (timedOut) {
            appendLogLine(timestamp() + "  [蓝牙] 快速连接 90 秒内未成功（" + name
                    + "，尝试 " + quickConnectAttempts + " 次，最后原因："
                    + (lastQuickConnectReason.isEmpty() ? "未知" : lastQuickConnectReason)
                    + "），已停止重试");
            Toast.makeText(this, "快速连接超时，已停止重试", Toast.LENGTH_SHORT).show();
        } else {
            appendLogLine(timestamp() + "  [蓝牙] 已取消快速连接（" + name + "）");
        }
    }

    private void stopQuickConnectLoopInternal() {
        quickConnectActive = false;
        quickConnectBluetoothOffSinceMs = 0L;
        quickConnectAttemptInProgress = false;
        quickConnectAttemptConnected = false;
        lastQuickFlashGreen = null;
        uiHandler.removeCallbacks(quickConnectRunnable);
    }

    private boolean isBluetoothAdapterEnabled() {
        BluetoothManager manager =
                (BluetoothManager) getSystemService(Context.BLUETOOTH_SERVICE);
        BluetoothAdapter adapter = manager == null ? null : manager.getAdapter();
        return adapter != null && adapter.isEnabled();
    }

    /**
     * Fallback for stacks that tear down the Bluetooth process when the
     * adapter is turned off without delivering a GATT disconnect callback.
     */
    private void handleBluetoothTurningOff() {
        if (quickConnectActive && quickConnectTarget != null) {
            // The retry loop is already active; it will wait for the adapter.
            if (quickConnectOrigin == QuickConnectOrigin.LINK_LOST) {
                pendingUnexpectedReconnectTarget = quickConnectTarget;
            }
            if (keyboardLinkReady) {
                keyboardLinkReady = false;
                releaseInputAfterLinkLoss();
            }
            appendLogLine(timestamp() + "  [蓝牙] 蓝牙已关闭，快速连接等待蓝牙重新开启…");
            return;
        }
        if (!keyboardLinkReady || activeBleTarget == null) {
            return;
        }
        BleHistoryEntry lostTarget = activeBleTarget;
        keyboardLinkReady = false;
        activeBleTarget = null;
        releaseInputAfterLinkLoss();
        pendingUnexpectedReconnectTarget = lostTarget;
        if (activityResumed && !isFinishing() && !isDestroyed()) {
            startQuickConnect(lostTarget, QuickConnectOrigin.LINK_LOST);
        } else {
            bleUiState = BLE_UI_CONNECTING;
            renderBleButton();
        }
    }

    /**
     * Single place that turns BLE UI state into the toolbar button's color/text.
     * Red = not connected, amber = connecting, green = connected (with RSSI).
     */
    private void renderBleButton() {
        if (bleButton == null) {
            return;
        }
        if (quickConnectActive) {
            boolean green = QuickConnectPolicy.isGreenPhase(quickConnectStartedMs,
                    SystemClock.uptimeMillis());
            lastQuickFlashGreen = green;
            bleButton.setText("正在连接…");
            bleButton.setTextColor(green ? colors.bleConnectedText : colors.bleDisconnectedText);
            bleButton.setBackgroundTintList(ColorStateList.valueOf(
                    green ? colors.bleConnectedBg : colors.bleDisconnectedBg));
            bleButton.setRippleColor(ColorStateList.valueOf(
                    green ? colors.bleConnectedText : colors.bleDisconnectedText));
            bleButton.setContentDescription("正在快速重连，点击取消");
            return;
        }
        int background;
        int foreground;
        String text;
        if (bleUiState == BLE_UI_CONNECTED) {
            background = colors.bleConnectedBg;
            foreground = colors.bleConnectedText;
            StringBuilder sb = new StringBuilder("已连接");
            if (bleStatusDetail != null && !bleStatusDetail.isEmpty()) {
                sb.append(" · ").append(bleStatusDetail);
            }
            if (bleRssi != Integer.MIN_VALUE) {
                sb.append(" · 信号 ").append(bleRssi).append(" dBm");
            }
            text = sb.toString();
        } else if (bleUiState == BLE_UI_CONNECTING) {
            background = colors.bleConnectingBg;
            foreground = colors.bleConnectingText;
            text = "正在连接…";
        } else {
            background = colors.bleDisconnectedBg;
            foreground = colors.bleDisconnectedText;
            text = "连接蓝牙";
        }
        bleButton.setText(text);
        bleButton.setTextColor(foreground);
        bleButton.setBackgroundTintList(ColorStateList.valueOf(background));
        bleButton.setRippleColor(ColorStateList.valueOf(foreground));
    }

    private void showBleDisconnected() {
        bleUiState = BLE_UI_DISCONNECTED;
        bleStatusDetail = null;
        bleRssi = Integer.MIN_VALUE;
        renderBleButton();
    }

    private void showBleConnected(String detail, int rssi) {
        bleUiState = BLE_UI_CONNECTED;
        bleStatusDetail = detail;
        bleRssi = rssi;
        renderBleButton();
    }

    private void showBleDetails() {
        if (bleDetailsDialog != null && bleDetailsDialog.isShowing()) {
            dismissBleDetails();
            return;
        }
        bleDetailsDialog = new BleDetailsDialog(this, colors);
        bleDetailsDialog.show();
        refreshBleDetailsDialog();
    }

    private void dismissBleDetails() {
        if (bleDetailsDialog != null) {
            if (bleDetailsDialog.isShowing()) {
                bleDetailsDialog.dismiss();
            }
            bleDetailsDialog = null;
        }
    }

    private void refreshBleDetailsDialog() {
        if (bleDetailsDialog == null || !bleDetailsDialog.isShowing()
                || bleManager == null || bleUiState != BLE_UI_CONNECTED
                || !bleManager.isReady()) {
            return;
        }
        BluetoothGattCharacteristic characteristic =
                bleManager.getSelectedCharacteristicObject();
        if (characteristic == null) {
            return;
        }
        BleDeviceItem device = bleManager.getActiveDevice();
        int properties = characteristic.getProperties();
        String writeMode = (properties & BluetoothGattCharacteristic.PROPERTY_WRITE) != 0
                ? "Write With Response（优先）"
                : "Write Without Response";
        String rssiText = bleRssi == Integer.MIN_VALUE ? "等待读取…" : bleRssi + " dBm";
        String serviceUuid = bleManager.getSelectedServiceUuid() == null
                ? "--" : bleManager.getSelectedServiceUuid().toString().toUpperCase(Locale.ROOT);
        String characteristicUuid = bleManager.getSelectedCharacteristicUuid() == null
                ? "--" : bleManager.getSelectedCharacteristicUuid().toString().toUpperCase(Locale.ROOT);
        String details = "状态：已连接    信号：" + rssiText + "\n"
                + "设备：" + (device == null ? "--" : device.displayName()) + "\n"
                + "地址：" + (device == null ? "--" : device.address) + "\n"
                + "服务：" + serviceUuid + "\n"
                + "特征：" + characteristicUuid + "\n"
                + "属性：" + BleFormat.properties(properties) + "\n"
                + "写入：" + writeMode + "    待发：" + bleManager.pendingWriteCount() + " 帧\n"
                + "MTU：" + bleManager.getNegotiatedMtu() + " 字节    成功/失败："
                + bleTxSuccessCount + " / " + bleTxFailureCount + "\n"
                + "最后写入：" + lastBleTxHex;
        bleDetailsDialog.updateDetails(details);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions,
                                           @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != REQUEST_BLE_PERMISSIONS || !pendingOpenPicker) {
            if (requestCode == REQUEST_BLE_PERMISSIONS
                    && pendingQuickConnectTarget != null && !pendingOpenPicker) {
                if (missingBlePermissions().length == 0) {
                    continueStartupQuickConnectIfBluetoothReady();
                } else {
                    pendingQuickConnectTarget = null;
                    appendLogLine(timestamp() + "  [蓝牙] 未获得蓝牙权限，启动自动连接已取消");
                }
            }
            return;
        }
        if (missingBlePermissions().length == 0) {
            continueOpeningPickerIfBluetoothReady();
        } else {
            pendingOpenPicker = false;
            Toast.makeText(this, "需要蓝牙扫描和连接权限才能搜索附近设备",
                    Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_ENABLE_BLUETOOTH && pendingOpenPicker) {
            if (resultCode == RESULT_OK) {
                continueOpeningPickerIfBluetoothReady();
            } else {
                pendingOpenPicker = false;
                Toast.makeText(this, "蓝牙未开启，无法搜索附近设备", Toast.LENGTH_SHORT).show();
            }
        }
    }

    // ---- BleConnectionManager.Listener (already on main thread) ----

    @Override
    public void onScanStarted() {
        if (blePickerDialog != null) {
            blePickerDialog.onScanStarted();
        }
    }

    @Override
    public void onDeviceFound(BleDeviceItem device, boolean isNew) {
        if (blePickerDialog != null) {
            blePickerDialog.onDeviceFound(device, isNew);
        }
    }

    @Override
    public void onScanFailed(int errorCode) {
        appendLogLine(timestamp() + "  [蓝牙] 扫描失败，错误码 " + errorCode);
        if (blePickerDialog != null) {
            blePickerDialog.onScanFailed(errorCode);
        }
    }

    @Override
    public void onConnecting(BleDeviceItem device) {
        if (quickConnectActive) {
            appendLogLine(timestamp() + "  [蓝牙] 快速重连尝试 #" + quickConnectAttempts
                    + " → " + device.displayName() + "（" + device.address + "）");
            return;
        }
        pickerReplacedConnection = true;
        keyboardLinkReady = false;
        clearPendingMouseMotion();
        dismissBleDetails();
        bleTxSuccessCount = 0;
        bleTxFailureCount = 0;
        lastBleTxHex = "尚未发送";
        bleUiState = BLE_UI_CONNECTING;
        bleStatusDetail = null;
        bleRssi = Integer.MIN_VALUE;
        renderBleButton();
        appendLogLine(timestamp() + "  [蓝牙] 点击 " + device.displayName()
                + "（" + device.address + "），正在连接…");
        if (blePickerDialog != null) {
            blePickerDialog.showConnecting(device);
        }
    }

    @Override
    public void onConnectedDiscovering(BleDeviceItem device) {
        if (quickConnectActive) {
            quickConnectAttemptConnected = true;
            return;
        }
        showBleConnected("发现服务…", device.rssi());
        appendLogLine(timestamp() + "  [蓝牙] 已连接 " + device.displayName() + "，正在发现服务…");
        if (blePickerDialog != null) {
            blePickerDialog.onConnectedDiscovering(device);
        }
    }

    @Override
    public void onServicesDiscovered(BleDeviceItem device, List<BleServiceGroup> groups) {
        if (quickConnectActive) {
            if (!tryCompleteQuickConnect(device)) {
                lastQuickConnectReason = lastQuickConnectReason.isEmpty()
                        ? "保存的特征不可用" : lastQuickConnectReason;
                quickConnectAttemptConnected = false;
                quickConnectAttemptInProgress = false;
                if (bleManager != null) {
                    bleManager.disconnect();
                }
                quickConnectNextAttemptAt = SystemClock.uptimeMillis()
                        + QuickConnectPolicy.RETRY_DELAY_MS;
            }
            return;
        }
        int characteristicCount = 0;
        for (BleServiceGroup group : groups) {
            characteristicCount += group.characteristics.size();
        }
        showBleConnected("待选特征", device.rssi());
        appendLogLine(timestamp() + "  [蓝牙] 发现 " + groups.size() + " 个服务、"
                + characteristicCount + " 个特征，请在窗口中选择一个特征");
        if (blePickerDialog != null) {
            blePickerDialog.onServicesDiscovered(device, groups);
        }
    }

    @Override
    public void onRssiUpdated(BleDeviceItem device, int rssi) {
        if (bleUiState == BLE_UI_CONNECTED) {
            bleRssi = rssi;
            renderBleButton();
            refreshBleDetailsDialog();
        }
    }

    @Override
    public void onCharacteristicWriteCompleted(byte[] data, boolean success, String detail) {
        if (success) {
            bleTxSuccessCount++;
        } else {
            bleTxFailureCount++;
            appendLogLine(timestamp() + "  [BLE] 写入失败（" + detail + "）："
                    + Ch9329Protocol.toHex(data));
        }
        lastBleTxHex = Ch9329Protocol.toHex(data);
        refreshBleDetailsDialog();
    }

    @Override
    public void onMtuChanged(int mtu) {
        refreshBleDetailsDialog();
    }

    @Override
    public void onConnectionFailed(BleDeviceItem device, String reason) {
        if (quickConnectActive) {
            quickConnectAttemptConnected = false;
            quickConnectAttemptInProgress = false;
            lastQuickConnectReason = reason == null ? "连接失败" : reason;
            quickConnectNextAttemptAt = SystemClock.uptimeMillis()
                    + QuickConnectPolicy.RETRY_DELAY_MS;
            return;
        }
        keyboardLinkReady = false;
        dismissBleDetails();
        showBleDisconnected();
        appendLogLine(timestamp() + "  [蓝牙] 连接失败：" + reason);
        if (blePickerDialog != null) {
            blePickerDialog.showFailure(reason);
        }
    }

    @Override
    public void onDisconnected(BleDeviceItem device, String reason) {
        if (quickConnectActive) {
            if (keyboardLinkReady) {
                // A connection that was already usable just dropped; start searching
                // for it again for the remainder of the same 90-second window.
                keyboardLinkReady = false;
                releaseInputAfterLinkLoss();
                lastQuickConnectReason = reason == null ? "连接已断开" : reason;
                quickConnectAttemptConnected = false;
                quickConnectAttemptInProgress = false;
                quickConnectNextAttemptAt = SystemClock.uptimeMillis()
                        + QuickConnectPolicy.RETRY_DELAY_MS;
                bleUiState = BLE_UI_CONNECTING;
                renderBleButton();
                appendLogLine(timestamp() + "  [蓝牙] 快速连接后连接断开，继续自动重连…");
            }
            return;
        }
        // Only a link that was actually usable counts as an unexpected drop.
        // Disconnects while scanning/selecting a characteristic are handled by
        // the picker and must not start the automatic reconnect loop.
        boolean unexpectedDrop = keyboardLinkReady && activeBleTarget != null;
        BleHistoryEntry lostTarget = activeBleTarget;
        keyboardLinkReady = false;
        activeBleTarget = null;
        releaseInputAfterLinkLoss();
        appendLogLine(timestamp() + "  [蓝牙] 连接已断开：" + reason);
        if (unexpectedDrop) {
            pendingUnexpectedReconnectTarget = lostTarget;
            appendLogLine(timestamp() + "  [蓝牙] 非正常断开，自动进入快速连接模式 → "
                    + lostTarget.displayName() + "（" + lostTarget.address + "）");
            bleUiState = BLE_UI_CONNECTING;
            renderBleButton();
            if (activityResumed && !isFinishing() && !isDestroyed()) {
                startQuickConnect(lostTarget, QuickConnectOrigin.LINK_LOST);
            }
            return;
        }
        showBleDisconnected();
        if (blePickerDialog != null) {
            blePickerDialog.showDisconnected(reason);
        }
    }

    private void releaseInputAfterLinkLoss() {
        dismissBleDetails();
        if (keyboardView != null) {
            keyboardView.releaseAllPointers();
        }
        if (mousePanel != null) {
            mousePanel.releaseAll();
        }
        clearPendingMouseMotion();
    }

    private void applySystemBarIconAppearance() {
        boolean night = (getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        WindowInsetsControllerCompat controller =
                WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        controller.setAppearanceLightStatusBars(!night);
        controller.setAppearanceLightNavigationBars(!night);
    }

    /** Hides status and navigation bars; a swipe from an edge reveals them temporarily. */
    private void enterImmersiveFullscreen() {
        WindowInsetsControllerCompat controller =
                WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        controller.setSystemBarsBehavior(
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        controller.hide(WindowInsetsCompat.Type.systemBars());
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            enterImmersiveFullscreen();
        }
    }

    private void updateLogTextSize(int stageHeight) {
        if (stageHeight <= 0) {
            return;
        }
        // Smaller than the first version so the log reads as a background trace.
        float scaledLogSize = 16f * keyboardView.getScale();
        logText.setTextSize(TypedValue.COMPLEX_UNIT_PX,
                Math.max(spToPx(11.5f), scaledLogSize));
    }

    private void updateLogVisibility() {
        if (logScroll == null) {
            return;
        }
        logScroll.setVisibility(logEnabled ? View.VISIBLE : View.GONE);
        // Midpoint between the previous two tested opacities: (0.72 + 0.85) / 2.
        float controlAlpha = logEnabled ? 0.785f : 1f;
        if (keyboardView != null) {
            keyboardView.setAlpha(controlAlpha);
        }
        if (mousePanel != null) {
            mousePanel.setAlpha(controlAlpha);
        }
        if (logEnabled) {
            refreshLog(true);
        }
    }

    private void refreshLog(boolean scrollToBottom) {
        if (logText == null) {
            return;
        }
        if (logEntries.isEmpty()) {
            logText.setText(EMPTY_LOG_HINT);
        } else {
            logText.setText(TextUtils.join("\n", logEntries));
        }
        if (scrollToBottom && logEnabled) {
            logScroll.post(() -> logScroll.fullScroll(View.FOCUS_DOWN));
        }
    }

    private void appendLogLine(String line) {
        if (logEntries.size() >= MAX_LOG_ENTRIES) {
            logEntries.remove(0);
        }
        logEntries.add(line);
        if (logEnabled) {
            refreshLog(true);
        }
    }

    @Override
    public boolean onKeyDown(KeySpec key) {
        if (!keyboardState.press(key)) {
            String line = timestamp() + "  ! 忽略 " + key.spokenName
                    + "：普通键已达 " + KeyboardState.MAX_ORDINARY_KEYS + " 键上限";
            appendLogLine(line);
            return false;
        }
        StringBuilder line = new StringBuilder();
        line.append(timestamp()).append("  ↓ 按下 ").append(key.spokenName);
        if (!key.isModifier() && key.hasUpperLegend() && keyboardState.isShiftHeld()) {
            line.append("（上档 ").append(key.upperLabel).append("）");
        }
        line.append("  ｜  组合: ").append(keyboardState.comboLabel());
        appendKeyEventAndQueueFrame(line);
        return true;
    }

    @Override
    public void onKeyUp(KeySpec key) {
        if (!keyboardState.release(key)) {
            return;
        }
        StringBuilder line = new StringBuilder(timestamp()).append("  ↑ 抬起 ")
                .append(key.spokenName).append("  ｜  剩余: ")
                .append(keyboardState.comboLabel());
        appendKeyEventAndQueueFrame(line);
    }

    @Override
    public void onKeyDebounced(KeySpec key) {
        appendLogLine(timestamp() + "  ↷ 防抖忽略 " + key.spokenName
                + "（同一键 " + KeyDebouncer.DEFAULT_INTERVAL_MS + " ms 内重复按下）");
    }

    @Override
    public void onCancelAll() {
        if (keyboardState.isEmpty()) {
            keyboardState.releaseAll();
            return;
        }
        keyboardState.releaseAll();
        StringBuilder line = new StringBuilder(timestamp())
                .append("  ⚠ 触摸取消或失去焦点，全部按键已释放");
        appendKeyEventAndQueueFrame(line);
    }

    /**
     * Adds the CH9329 TX frame to the local log when a writable BLE link is ready,
     * then appends the completed event to the log view.
     */
    private void appendKeyEventAndQueueFrame(StringBuilder line) {
        if (keyboardLinkReady && bleManager != null) {
            byte[] frame = Ch9329Protocol.keyboardFrame(keyboardState);
            if (bleManager.queueKeyboardFrame(frame)) {
                line.append("  ｜  TX: ").append(Ch9329Protocol.toHex(frame));
                refreshBleDetailsDialog();
            } else {
                line.append("  ｜  !未发送：写入队列不可用或已满");
            }
        }
        appendLogLine(line.toString());
    }

    @Override
    protected void onPause() {
        activityResumed = false;
        if (quickConnectActive) {
            // Do not keep a radio reconnect loop running while the activity is
            // no longer visible; the user can trigger quick connect again.
            boolean linkLostRecovery = quickConnectOrigin == QuickConnectOrigin.LINK_LOST;
            BleHistoryEntry recoveryTarget = quickConnectTarget;
            stopQuickConnectLoop(false);
            if (linkLostRecovery && recoveryTarget != null && recoveryTarget.isComplete()) {
                // Remember an unplanned drop across a short pause; onResume
                // resumes the quick-connect loop without a manual tap.
                pendingUnexpectedReconnectTarget = recoveryTarget;
            }
        }
        if (keyboardView != null) {
            keyboardView.releaseAllPointers();
        }
        if (mousePanel != null) {
            mousePanel.releaseAll();
        }
        clearPendingMouseMotion();
        super.onPause();
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        outState.putBoolean(STATE_LOG_ENABLED, logEnabled);
        super.onSaveInstanceState(outState);
    }

    @Override
    protected void onDestroy() {
        stopQuickConnectLoopInternal();
        if (bluetoothStateReceiverRegistered) {
            try {
                unregisterReceiver(bluetoothStateReceiver);
            } catch (IllegalArgumentException ignored) {
                // Already unregistered.
            }
            bluetoothStateReceiverRegistered = false;
        }
        clearPendingMouseMotion();
        dismissBleDetails();
        if (blePickerDialog != null) {
            blePickerDialog.setOnDismissListener(null);
            blePickerDialog.dismiss();
            blePickerDialog = null;
        }
        if (bleManager != null) {
            bleManager.close();
            bleManager = null;
        }
        super.onDestroy();
    }

    private String timestamp() {
        return timeFormat.format(new Date());
    }

    private int dp(float value) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value,
                getResources().getDisplayMetrics()));
    }

    private float spToPx(float value) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, value,
                getResources().getDisplayMetrics());
    }
}
