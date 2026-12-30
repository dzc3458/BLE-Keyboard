package com.dzc.keyboard.ui;

import android.app.Dialog;
import android.bluetooth.BluetoothGattService;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import com.dzc.keyboard.ble.BleHistoryEntry;
import com.dzc.keyboard.ble.BleConnectionManager;
import com.dzc.keyboard.ble.BleCharacteristicItem;
import com.dzc.keyboard.ble.BleDeviceItem;
import com.dzc.keyboard.ble.BleFormat;
import com.dzc.keyboard.ble.BleServiceGroup;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Two-stage BLE picker:
 *   1. remembered devices on the left with a quick-reconnect action on the
 *      right, plus the live nearby-device list;
 *   2. discovered services/characteristics (tap a characteristic to choose it).
 *
 * Ordinary row selection only reports the choice to the Activity. This dialog
 * performs no read/write/notify operation on the characteristic.
 */
public final class BlePickerDialog extends Dialog {
    public interface SelectionListener {
        void onCharacteristicChosen(BleDeviceItem device, BleServiceGroup service,
                                    BleCharacteristicItem characteristic);

        /** Quick reconnect to a remembered device/characteristic. */
        void onQuickConnectRequested(BleHistoryEntry entry);

        /** The user long-pressed a remembered entry to delete it from history. */
        void onHistoryEntryDeleted(BleHistoryEntry entry);
    }

    private static final int MODE_SCANNING = 0;
    private static final int MODE_CONNECTING = 1;
    private static final int MODE_DISCOVERING = 2;
    private static final int MODE_CHARACTERISTICS = 3;

    private final Context context;
    private final ThemeColors colors;
    private final BleConnectionManager manager;
    private final SelectionListener selectionListener;
    private final List<BleDeviceItem> devices = new ArrayList<>();
    private final List<CharacteristicRow> characteristicRows = new ArrayList<>();
    private final List<BleHistoryEntry> historyEntries = new ArrayList<>();
    private final DeviceAdapter deviceAdapter = new DeviceAdapter();
    private final CharacteristicAdapter characteristicAdapter = new CharacteristicAdapter();
    private final HistoryAdapter historyAdapter = new HistoryAdapter();

    private TextView titleView;
    private TextView statusView;
    private TextView historyHeaderView;
    private TextView nearbyHeaderView;
    private TextView historyEmptyView;
    private ListView listView;
    private ListView historyListView;
    private MaterialButton quickConnectButton;
    private int dialogWidthPx;
    private int dialogHeightPx;
    private int mode = MODE_SCANNING;
    private int selectedHistoryIndex = -1;
    private BleDeviceItem characteristicDevice;
    private Dialog deleteConfirmDialog;

    public BlePickerDialog(Context context, ThemeColors colors, BleConnectionManager manager,
                           List<BleHistoryEntry> history, SelectionListener selectionListener) {
        super(context);
        this.context = context;
        this.colors = colors;
        this.manager = manager;
        this.selectionListener = selectionListener;
        if (history != null) {
            historyEntries.addAll(history);
        }
        selectedHistoryIndex = historyEntries.isEmpty() ? -1 : 0;
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        setCancelable(true);
        setCanceledOnTouchOutside(true);
        buildContent();
    }

    private void buildContent() {
        int screenWidth = context.getResources().getDisplayMetrics().widthPixels;
        int screenHeight = context.getResources().getDisplayMetrics().heightPixels;
        int marginX = dp(12);
        int marginY = dp(10);
        // Significantly larger than the former 56%-width / 340dp-list dialog;
        // nearly fills the landscape screen while leaving a dimmed margin.
        dialogWidthPx = Math.min(Math.round(screenWidth * 0.84f), dp(900));
        dialogWidthPx = Math.max(dp(320), Math.min(dialogWidthPx, screenWidth - marginX * 2));
        dialogHeightPx = Math.min(Math.round(screenHeight * 0.90f), dp(720));
        dialogHeightPx = Math.max(dp(280), Math.min(dialogHeightPx, screenHeight - marginY * 2));

        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(26), dp(18), dp(26), dp(12));
        GradientDrawable background = new GradientDrawable();
        background.setColor(colors.dialogBg);
        background.setCornerRadius(dp(24));
        background.setStroke(Math.max(1, dp(1)), colors.dialogDivider);
        root.setBackground(background);

        titleView = new TextView(context);
        titleView.setText("选择蓝牙设备");
        titleView.setTextColor(colors.dialogText);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f);
        titleView.setTypeface(Typeface.DEFAULT_BOLD);
        titleView.setIncludeFontPadding(false);
        root.addView(titleView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        statusView = new TextView(context);
        statusView.setTextColor(colors.dialogSecondary);
        statusView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        statusView.setLineSpacing(dp(2), 1f);
        statusView.setVisibility(View.GONE);
        LinearLayout.LayoutParams statusLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        statusLp.topMargin = dp(6);
        root.addView(statusView, statusLp);

        LinearLayout body = new LinearLayout(context);
        body.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams bodyLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        bodyLp.topMargin = dp(8);

        // Left: devices that have completed a successful connection.
        LinearLayout historyPane = new LinearLayout(context);
        historyPane.setOrientation(LinearLayout.VERTICAL);
        historyHeaderView = new TextView(context);
        historyHeaderView.setTextColor(colors.accent);
        historyHeaderView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        historyHeaderView.setTypeface(Typeface.DEFAULT_BOLD);
        historyHeaderView.setPadding(dp(8), 0, 0, 0);
        historyHeaderView.setText("已连接过（0）");
        historyPane.addView(historyHeaderView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        FrameLayout historyFrame = new FrameLayout(context);
        LinearLayout.LayoutParams historyFrameLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        historyFrameLp.topMargin = dp(4);

        historyListView = new ListView(context);
        historyListView.setDividerHeight(0);
        historyListView.setSelector(new ColorDrawable(Color.TRANSPARENT));
        historyListView.setVerticalScrollBarEnabled(true);
        historyListView.setClipToPadding(false);
        historyListView.setPadding(0, 0, dp(4), dp(4));
        historyListView.setAdapter(historyAdapter);
        historyFrame.addView(historyListView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        historyEmptyView = new TextView(context);
        historyEmptyView.setText("暂无已连接过的设备");
        historyEmptyView.setTextColor(colors.dialogSecondary);
        historyEmptyView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        historyEmptyView.setGravity(Gravity.CENTER);
        historyFrame.addView(historyEmptyView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        historyPane.addView(historyFrame, historyFrameLp);

        // Quick connect lives at the bottom of the remembered-device column.
        quickConnectButton = createButton("快速连接", true);
        quickConnectButton.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f);
        quickConnectButton.setCornerRadius(dp(24));
        quickConnectButton.setGravity(Gravity.CENTER);
        quickConnectButton.setOnClickListener(v -> requestQuickConnect());
        LinearLayout.LayoutParams quickLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        quickLp.topMargin = dp(10);
        historyPane.addView(quickConnectButton, quickLp);

        body.addView(historyPane, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.MATCH_PARENT, 0.38f));

        historyListView.setOnItemClickListener((parent, view, position, id) -> {
            if (position >= 0 && position < historyEntries.size()) {
                selectedHistoryIndex = position;
                historyAdapter.notifyDataSetChanged();
                updateQuickConnectUi();
            }
        });
        historyListView.setOnItemLongClickListener((parent, view, position, id) -> {
            if (position < 0 || position >= historyEntries.size()) {
                return true;
            }
            askBeforeDeletingHistoryEntry(historyEntries.get(position));
            return true;
        });

        // Right: live nearby-device list only; the remembered column keeps the
        // quick-connect action, so the nearby rows get the full height.
        LinearLayout rightPane = new LinearLayout(context);
        rightPane.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams rightPaneLp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.MATCH_PARENT, 0.62f);
        rightPaneLp.leftMargin = dp(16);

        nearbyHeaderView = new TextView(context);
        nearbyHeaderView.setTextColor(colors.accent);
        nearbyHeaderView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        nearbyHeaderView.setTypeface(Typeface.DEFAULT_BOLD);
        nearbyHeaderView.setPadding(dp(8), 0, 0, 0);
        nearbyHeaderView.setText("附近设备（0）");
        LinearLayout.LayoutParams nearbyLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rightPane.addView(nearbyHeaderView, nearbyLp);

        listView = new ListView(context);
        listView.setDivider(new ColorDrawable(colors.dialogDivider));
        listView.setDividerHeight(dp(1));
        listView.setSelector(new ColorDrawable(Color.TRANSPARENT));
        listView.setVerticalScrollBarEnabled(true);
        listView.setClipToPadding(false);
        listView.setPadding(0, dp(4), 0, dp(2));
        listView.setAdapter(deviceAdapter);
        LinearLayout.LayoutParams listLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        listLp.topMargin = dp(4);
        rightPane.addView(listView, listLp);
        body.addView(rightPane, rightPaneLp);
        root.addView(body, bodyLp);

        listView.setOnItemClickListener((parent, view, position, id) -> {
            if (mode == MODE_SCANNING && position >= 0 && position < devices.size()) {
                BleDeviceItem item = devices.get(position);
                showConnecting(item);
                manager.connect(item);
            } else if (mode == MODE_CHARACTERISTICS && position >= 0
                    && position < characteristicRows.size()) {
                CharacteristicRow row = characteristicRows.get(position);
                if (row.characteristic != null && selectionListener != null) {
                    selectionListener.onCharacteristicChosen(
                            characteristicDevice, row.service, row.characteristic);
                }
            }
        });

        setContentView(root);
        updateHistoryViews();
        updateNearbyHeader();
        updateQuickConnectUi();
    }

    private MaterialButton createButton(String text, boolean primary) {
        MaterialButton button = new MaterialButton(context);
        button.setText(text);
        button.setAllCaps(false);
        button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        button.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        button.setTextColor(primary ? colors.onAccent : colors.dialogText);
        button.setBackgroundTintList(ColorStateList.valueOf(
                primary ? colors.accent : colors.dialogButtonBg));
        button.setRippleColor(ColorStateList.valueOf(
                primary ? colors.onAccent : colors.accent));
        button.setCornerRadius(dp(20));
        button.setMinWidth(0);
        button.setMinHeight(0);
        button.setInsetTop(0);
        button.setInsetBottom(0);
        button.setPadding(dp(18), dp(8), dp(18), dp(8));
        return button;
    }

    private void updateHistoryViews() {
        if (historyListView == null || historyEmptyView == null || historyHeaderView == null) {
            return;
        }
        boolean empty = historyEntries.isEmpty();
        historyEmptyView.setVisibility(empty ? View.VISIBLE : View.GONE);
        historyListView.setVisibility(empty ? View.GONE : View.VISIBLE);
        historyHeaderView.setText("已连接过（" + historyEntries.size() + "）");
        if (selectedHistoryIndex >= historyEntries.size()) {
            selectedHistoryIndex = empty ? -1 : 0;
        }
        historyAdapter.notifyDataSetChanged();
    }

    /** Right header always shows how many nearby BLE devices are currently listed. */
    private void updateNearbyHeader() {
        if (nearbyHeaderView != null) {
            nearbyHeaderView.setText("附近设备（" + devices.size() + "）");
        }
    }

    private void updateQuickConnectUi() {
        if (quickConnectButton == null) {
            return;
        }
        BleHistoryEntry selected = selectedHistoryIndex >= 0
                && selectedHistoryIndex < historyEntries.size()
                ? historyEntries.get(selectedHistoryIndex) : null;
        boolean canQuickConnect = mode == MODE_SCANNING && selected != null
                && selectionListener != null;
        quickConnectButton.setEnabled(canQuickConnect);
        quickConnectButton.setAlpha(canQuickConnect ? 1f : 0.4f);
        if (selected == null) {
            quickConnectButton.setContentDescription("快速连接，暂无已连接设备");
        } else if (mode == MODE_SCANNING) {
            quickConnectButton.setContentDescription("快速连接 " + selected.displayName());
        } else {
            quickConnectButton.setContentDescription("快速连接暂不可用");
        }
    }

    /**
     * Shows the status line only when it carries information the user must
     * see: connection progress, selecting a characteristic, or an error.
     * Plain scanning tips ("正在搜索…点击设备即可连接") are not shown; the
     * nearby header count is the scanning indicator instead.
     */
    private void setStatusMessage(String text, boolean error) {
        if (statusView == null) {
            return;
        }
        boolean hasMessage = text != null && !text.isEmpty();
        statusView.setVisibility(hasMessage ? View.VISIBLE : View.GONE);
        if (hasMessage) {
            statusView.setTextColor(error ? colors.dialogError : colors.dialogSecondary);
            statusView.setText(text);
        }
    }

    private void clearStatusMessage() {
        setStatusMessage(null, false);
    }

    private void requestQuickConnect() {
        if (mode != MODE_SCANNING || selectionListener == null
                || selectedHistoryIndex < 0 || selectedHistoryIndex >= historyEntries.size()) {
            return;
        }
        selectionListener.onQuickConnectRequested(historyEntries.get(selectedHistoryIndex));
    }

    /**
     * Long-press delete is destructive, so it always asks for confirmation
     * first. Only the saved quick-connect record is removed; the current
     * connection and other remembered devices stay untouched.
     */
    private void askBeforeDeletingHistoryEntry(BleHistoryEntry entry) {
        if (entry == null || !entry.isComplete() || deleteConfirmDialog != null) {
            return;
        }
        final String address = entry.address;
        MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(context);
        builder.setTitle("删除已连接过的设备？");
        builder.setMessage("将从历史中移除「" + entry.displayName() + "」\n"
                + entry.address + "\n\n以后再使用需要重新扫描并选择特征。\n"
                + "不会断开当前蓝牙连接。");
        builder.setNegativeButton("取消", null);
        builder.setPositiveButton("删除", (dialog, which) -> confirmDeleteHistoryEntry(address));
        Dialog dialog = builder.create();
        dialog.setOnDismissListener(d -> {
            if (deleteConfirmDialog == d) {
                deleteConfirmDialog = null;
            }
        });
        deleteConfirmDialog = dialog;
        dialog.show();
    }

    private void confirmDeleteHistoryEntry(String address) {
        int position = -1;
        for (int i = 0; i < historyEntries.size(); i++) {
            if (historyEntries.get(i).address.equalsIgnoreCase(address)) {
                position = i;
                break;
            }
        }
        if (position < 0) {
            return;
        }
        BleHistoryEntry removed = historyEntries.remove(position);
        if (historyEntries.isEmpty()) {
            selectedHistoryIndex = -1;
        } else if (position < selectedHistoryIndex) {
            selectedHistoryIndex--;
        } else if (position == selectedHistoryIndex
                && selectedHistoryIndex >= historyEntries.size()) {
            selectedHistoryIndex = 0;
        }
        updateHistoryViews();
        updateQuickConnectUi();
        if (selectionListener != null) {
            selectionListener.onHistoryEntryDeleted(removed);
        }
    }

    @Override
    protected void onStop() {
        if (deleteConfirmDialog != null) {
            deleteConfirmDialog.dismiss();
            deleteConfirmDialog = null;
        }
        super.onStop();
    }

    @Override
    protected void onStart() {
        super.onStart();
        Window window = getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            WindowManager.LayoutParams lp = window.getAttributes();
            lp.width = dialogWidthPx;
            lp.height = dialogHeightPx;
            lp.gravity = Gravity.CENTER;
            window.setAttributes(lp);
            window.setLayout(dialogWidthPx, dialogHeightPx);
        }
    }

    // ---- Callbacks forwarded by the Activity from BleConnectionManager ----

    public void onScanStarted() {
        mode = MODE_SCANNING;
        titleView.setText("选择蓝牙设备");
        updateNearbyHeader();
        clearStatusMessage();
        listView.setAdapter(deviceAdapter);
        listView.setEnabled(true);
        listView.setAlpha(1f);
        updateQuickConnectUi();
    }

    public void onDeviceFound(BleDeviceItem item, boolean isNew) {
        if (mode != MODE_SCANNING) {
            return;
        }
        if (isNew) {
            devices.add(item);
        }
        deviceAdapter.notifyDataSetChanged();
        updateNearbyHeader();
        clearStatusMessage();
    }

    public void onScanFailed(int errorCode) {
        mode = MODE_SCANNING;
        setStatusMessage("扫描失败（错误码 " + errorCode + "），请重新扫描。", true);
        listView.setEnabled(true);
        listView.setAlpha(1f);
        updateQuickConnectUi();
    }

    public void showConnecting(BleDeviceItem item) {
        mode = MODE_CONNECTING;
        titleView.setText("正在连接设备");
        setStatusMessage("正在连接 " + item.displayName() + " …", false);
        listView.setEnabled(false);
        listView.setAlpha(0.42f);
        updateQuickConnectUi();
    }

    public void onConnectedDiscovering(BleDeviceItem item) {
        mode = MODE_DISCOVERING;
        titleView.setText("发现 GATT 服务");
        setStatusMessage("已连接 " + item.displayName() + "，正在读取服务…", false);
        listView.setEnabled(false);
        listView.setAlpha(0.42f);
        updateQuickConnectUi();
    }

    public void onServicesDiscovered(BleDeviceItem item, List<BleServiceGroup> groups) {
        characteristicDevice = item;
        characteristicRows.clear();
        for (BleServiceGroup group : groups) {
            characteristicRows.add(new CharacteristicRow(group, null));
            for (BleCharacteristicItem characteristic : group.characteristics) {
                characteristicRows.add(new CharacteristicRow(group, characteristic));
            }
        }
        boolean hasSelectable = false;
        for (CharacteristicRow row : characteristicRows) {
            if (row.characteristic != null) {
                hasSelectable = true;
                break;
            }
        }
        if (!hasSelectable) {
            showFailure("该设备没有可选择的 GATT 特征");
            return;
        }
        mode = MODE_CHARACTERISTICS;
        titleView.setText("选择特征服务");
        setStatusMessage("已连接 " + item.displayName(), false);
        listView.setAdapter(characteristicAdapter);
        characteristicAdapter.notifyDataSetChanged();
        listView.setEnabled(true);
        listView.setAlpha(1f);
        listView.setSelection(0);
        updateQuickConnectUi();
    }

    public void showFailure(String message) {
        mode = MODE_SCANNING;
        titleView.setText("选择蓝牙设备");
        setStatusMessage("连接失败：" + message, true);
        listView.setAdapter(deviceAdapter);
        listView.setEnabled(true);
        listView.setAlpha(1f);
        updateQuickConnectUi();
    }

    public void showDisconnected(String message) {
        showFailure("连接已断开（" + message + "）");
    }

    /** Keeps the characteristic list open and explains why this row cannot be used. */
    public void showCharacteristicMessage(String message) {
        if (mode == MODE_CHARACTERISTICS) {
            setStatusMessage(message, true);
        }
    }

    private int dp(float value) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value,
                context.getResources().getDisplayMetrics()));
    }

    private static final class CharacteristicRow {
        final BleServiceGroup service;
        final BleCharacteristicItem characteristic;

        CharacteristicRow(BleServiceGroup service, BleCharacteristicItem characteristic) {
            this.service = service;
            this.characteristic = characteristic;
        }
    }

    private final class HistoryAdapter extends BaseAdapter {
        @Override
        public int getCount() {
            return historyEntries.size();
        }

        @Override
        public BleHistoryEntry getItem(int position) {
            return historyEntries.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            HistoryRowViews row;
            if (convertView == null) {
                LinearLayout container = new LinearLayout(context);
                container.setOrientation(LinearLayout.VERTICAL);
                container.setPadding(dp(12), dp(9), dp(12), dp(10));
                TextView name = new TextView(context);
                name.setTextColor(colors.dialogText);
                name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16.5f);
                name.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
                name.setSingleLine(true);
                name.setEllipsize(TextUtils.TruncateAt.END);
                container.addView(name, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                TextView address = new TextView(context);
                address.setTextColor(colors.dialogSecondary);
                address.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
                address.setTypeface(Typeface.MONOSPACE);
                address.setPadding(0, dp(2), 0, 0);
                container.addView(address, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                TextView target = new TextView(context);
                target.setTextColor(colors.dialogSecondary);
                target.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
                target.setPadding(0, dp(3), 0, 0);
                container.addView(target, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                row = new HistoryRowViews(container, name, address, target);
                container.setTag(row);
            } else {
                row = (HistoryRowViews) convertView.getTag();
            }
            BleHistoryEntry entry = historyEntries.get(position);
            boolean selected = position == selectedHistoryIndex;
            row.name.setText((selected ? "✓  " : "") + entry.displayName());
            row.name.setTextColor(selected ? colors.accent : colors.dialogText);
            row.address.setText(entry.address);
            String shortTarget;
            try {
                shortTarget = BleFormat.shortUuid(UUID.fromString(entry.characteristicUuid));
            } catch (IllegalArgumentException e) {
                shortTarget = entry.characteristicUuid;
            }
            row.target.setText("已保存目标 · " + shortTarget);
            row.target.setTextColor(selected ? colors.accent : colors.dialogSecondary);
            GradientDrawable background = new GradientDrawable();
            background.setCornerRadius(dp(10));
            if (selected) {
                background.setColor(Color.argb(0x2E, Color.red(colors.accent),
                        Color.green(colors.accent), Color.blue(colors.accent)));
                background.setStroke(Math.max(1, dp(1)), colors.accent);
            } else {
                background.setColor(Color.TRANSPARENT);
            }
            row.root.setBackground(background);
            return row.root;
        }
    }

    private static final class HistoryRowViews {
        final View root;
        final TextView name;
        final TextView address;
        final TextView target;

        HistoryRowViews(View root, TextView name, TextView address, TextView target) {
            this.root = root;
            this.name = name;
            this.address = address;
            this.target = target;
        }
    }

    private static final class RowViews {
        final View root;
        final TextView primary;
        final TextView secondary;
        final TextView tertiary;

        RowViews(View root, TextView primary, TextView secondary, TextView tertiary) {
            this.root = root;
            this.primary = primary;
            this.secondary = secondary;
            this.tertiary = tertiary;
        }
    }

    private final class DeviceAdapter extends BaseAdapter {
        @Override
        public int getCount() {
            return devices.size();
        }

        @Override
        public BleDeviceItem getItem(int position) {
            return devices.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            RowViews row;
            if (convertView == null) {
                LinearLayout container = new LinearLayout(context);
                container.setOrientation(LinearLayout.VERTICAL);
                container.setPadding(dp(12), dp(9), dp(12), dp(10));
                TypedValue out = new TypedValue();
                if (context.getTheme().resolveAttribute(
                        android.R.attr.selectableItemBackground, out, true)) {
                    container.setBackgroundResource(out.resourceId);
                }
                LinearLayout top = new LinearLayout(context);
                top.setOrientation(LinearLayout.HORIZONTAL);
                top.setGravity(Gravity.CENTER_VERTICAL);
                TextView name = new TextView(context);
                name.setTextColor(colors.dialogText);
                name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f);
                name.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
                name.setSingleLine(true);
                name.setEllipsize(TextUtils.TruncateAt.END);
                top.addView(name, new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                TextView rssi = new TextView(context);
                rssi.setTextColor(colors.dialogSecondary);
                rssi.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
                rssi.setPadding(dp(10), 0, 0, 0);
                top.addView(rssi, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                container.addView(top, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                TextView address = new TextView(context);
                address.setTextColor(colors.dialogSecondary);
                address.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
                address.setTypeface(Typeface.MONOSPACE);
                address.setPadding(0, dp(3), 0, 0);
                container.addView(address, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                row = new RowViews(container, name, rssi, address);
                container.setTag(row);
            } else {
                row = (RowViews) convertView.getTag();
            }
            BleDeviceItem item = devices.get(position);
            row.primary.setText(item.displayName());
            row.secondary.setText(item.rssi() + " dBm");
            row.tertiary.setText(item.address);
            return row.root;
        }
    }

    private final class CharacteristicAdapter extends BaseAdapter {
        @Override
        public int getCount() {
            return characteristicRows.size();
        }

        @Override
        public CharacteristicRow getItem(int position) {
            return characteristicRows.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            CharacteristicRow item = characteristicRows.get(position);
            if (item.characteristic == null) {
                return buildServiceHeader(item.service);
            }
            return buildCharacteristicRow(item.service, item.characteristic);
        }
    }

    private View buildServiceHeader(BleServiceGroup service) {
        LinearLayout header = new LinearLayout(context);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setPadding(dp(12), dp(12), dp(12), dp(7));
        TextView title = new TextView(context);
        title.setText("服务 " + service.shortUuid()
                + (service.type == BluetoothGattService.SERVICE_TYPE_PRIMARY
                ? "  ·  PRIMARY" : "  ·  SECONDARY"));
        title.setTextColor(colors.accent);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        header.addView(title, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView uuid = new TextView(context);
        uuid.setText(service.uuid.toString().toLowerCase(Locale.ROOT));
        uuid.setTextColor(colors.dialogSecondary);
        uuid.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        uuid.setTypeface(Typeface.MONOSPACE);
        LinearLayout.LayoutParams uuidLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        uuidLp.topMargin = dp(2);
        header.addView(uuid, uuidLp);
        return header;
    }

    private View buildCharacteristicRow(BleServiceGroup service, BleCharacteristicItem characteristic) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(dp(20), dp(9), dp(12), dp(11));
        TypedValue out = new TypedValue();
        if (context.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, out, true)) {
            row.setBackgroundResource(out.resourceId);
        }

        TextView title = new TextView(context);
        title.setText("特征 " + characteristic.shortUuid());
        title.setTextColor(colors.dialogText);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16.5f);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        row.addView(title, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView uuid = new TextView(context);
        uuid.setText(characteristic.uuid.toString().toLowerCase(Locale.ROOT));
        uuid.setTextColor(colors.dialogSecondary);
        uuid.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        uuid.setTypeface(Typeface.MONOSPACE);
        LinearLayout.LayoutParams uuidLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        uuidLp.topMargin = dp(3);
        row.addView(uuid, uuidLp);

        TextView properties = new TextView(context);
        properties.setText(characteristic.propertiesLabel());
        properties.setTextColor(colors.dialogSuccess);
        properties.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        properties.setTypeface(Typeface.MONOSPACE);
        LinearLayout.LayoutParams propsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        propsLp.topMargin = dp(2);
        row.addView(properties, propsLp);
        return row;
    }
}
