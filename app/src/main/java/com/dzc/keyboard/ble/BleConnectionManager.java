package com.dzc.keyboard.ble;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanRecord;
import android.bluetooth.le.ScanResult;
import android.bluetooth.le.ScanSettings;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Small Android BLE central for the current milestone:
 * scan all advertisers -> connect GATT -> discover services -> remember one
 * user-selected characteristic. No data is written to or read from it yet.
 *
 * All callbacks are delivered on the main thread.
 */
@SuppressLint("MissingPermission")
public final class BleConnectionManager {
    private static final long RSSI_POLL_INTERVAL_MS = 2000L;
    private static final long NORMAL_WRITE_GAP_MS = 20L;
    /** Mouse frames may use Write Without Response and a shorter radio-friendly gap. */
    private static final long FAST_WRITE_GAP_MS = 8L;
    /** Do not start a slow RSSI read during active mouse motion. */
    private static final long FAST_INPUT_QUIET_MS = 1500L;
    private static final int MAX_QUEUED_FRAMES = 256;

    private static final class WriteRequest {
        final byte[] data;
        final boolean mousePriority;

        WriteRequest(byte[] data, boolean mousePriority) {
            this.data = data;
            this.mousePriority = mousePriority;
        }
    }

    public interface Listener {
        void onScanStarted();

        void onDeviceFound(BleDeviceItem device, boolean isNew);

        void onScanFailed(int errorCode);

        void onConnecting(BleDeviceItem device);

        void onConnectedDiscovering(BleDeviceItem device);

        void onServicesDiscovered(BleDeviceItem device, List<BleServiceGroup> groups);

        void onRssiUpdated(BleDeviceItem device, int rssi);

        void onMtuChanged(int mtu);

        void onCharacteristicWriteCompleted(byte[] data, boolean success, String detail);

        void onConnectionFailed(BleDeviceItem device, String reason);

        void onDisconnected(BleDeviceItem device, String reason);
    }

    private final Context context;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final BluetoothAdapter adapter;
    private final Map<String, BleDeviceItem> scanResults = new LinkedHashMap<>();
    private final ArrayDeque<WriteRequest> writeQueue = new ArrayDeque<>();

    private Listener listener;
    private boolean scanning;
    private volatile BluetoothGatt gatt;
    private volatile BleDeviceItem activeDevice;
    private volatile boolean servicesReady;
    private volatile UUID selectedServiceUuid;
    private volatile UUID selectedCharacteristicUuid;
    private volatile BluetoothGattCharacteristic selectedCharacteristicObject;
    private volatile List<BleServiceGroup> discoveredGroups = Collections.emptyList();
    private boolean writeInFlight;
    private boolean rssiReadInFlight;
    private byte[] currentWriteData;
    private boolean currentWriteFast;
    private long lastWriteFinishedMs;
    private long lastWriteGapMs = NORMAL_WRITE_GAP_MS;
    private long lastFastWriteRequestMs;
    private volatile int negotiatedMtu = 23;
    /**
     * Incremented for every new connection attempt and every explicit release.
     * Late "connection failed/disconnected" notifications from an abandoned
     * attempt must not be delivered to the current attempt.
     */
    private int connectionGeneration;

    private final Runnable rssiPollRunnable = new Runnable() {
        @Override
        public void run() {
            BluetoothGatt current = gatt;
            if (current == null || !servicesReady) {
                return;
            }
            // RSSI read is also a GATT operation. Never start it while a write is
            // queued/in flight, and stay out of the way during active mouse use.
            boolean recentlyMoving = SystemClock.uptimeMillis() - lastFastWriteRequestMs
                    < FAST_INPUT_QUIET_MS;
            if (!recentlyMoving && !writeInFlight && writeQueue.isEmpty() && !rssiReadInFlight) {
                try {
                    rssiReadInFlight = current.readRemoteRssi();
                } catch (RuntimeException ignored) {
                    rssiReadInFlight = false;
                }
            }
            mainHandler.postDelayed(this, RSSI_POLL_INTERVAL_MS);
        }
    };

    public BleConnectionManager(Context context, Listener listener) {
        this.context = context.getApplicationContext();
        this.listener = listener;
        BluetoothManager manager =
                (BluetoothManager) this.context.getSystemService(Context.BLUETOOTH_SERVICE);
        adapter = manager == null ? null : manager.getAdapter();
    }

    public BluetoothAdapter getAdapter() {
        return adapter;
    }

    public boolean isScanning() {
        return scanning;
    }

    public boolean hasGatt() {
        return gatt != null;
    }

    public boolean isReady() {
        return gatt != null && servicesReady;
    }

    public BleDeviceItem getActiveDevice() {
        return activeDevice;
    }

    public List<BleServiceGroup> getDiscoveredGroups() {
        return discoveredGroups;
    }

    public UUID getSelectedServiceUuid() {
        return selectedServiceUuid;
    }

    public UUID getSelectedCharacteristicUuid() {
        return selectedCharacteristicUuid;
    }

    public BluetoothGatt getGatt() {
        return gatt;
    }

    public BluetoothGattCharacteristic getSelectedCharacteristicObject() {
        return selectedCharacteristicObject;
    }

    public int getNegotiatedMtu() {
        return negotiatedMtu;
    }

    public int getSelectedProperties() {
        BluetoothGattCharacteristic characteristic = selectedCharacteristicObject;
        return characteristic == null ? 0 : characteristic.getProperties();
    }

    public int pendingWriteCount() {
        return writeQueue.size() + (writeInFlight ? 1 : 0);
    }

    public void startScan() {
        if (scanning) {
            return;
        }
        if (adapter == null || !adapter.isEnabled()) {
            notifyScanFailed(-2);
            return;
        }
        try {
            BluetoothLeScanner scanner = adapter.getBluetoothLeScanner();
            if (scanner == null) {
                notifyScanFailed(-3);
                return;
            }
            scanResults.clear();
            ScanSettings settings = new ScanSettings.Builder()
                    .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                    .setReportDelay(0L)
                    .build();
            scanning = true;
            // No ScanFilter: report every BLE advertiser the system exposes.
            scanner.startScan(null, settings, scanCallback);
            mainHandler.post(() -> {
                Listener current = listener;
                if (current != null && scanning) {
                    current.onScanStarted();
                }
            });
        } catch (SecurityException | IllegalStateException e) {
            scanning = false;
            notifyScanFailed(-4);
        }
    }

    public void stopScan() {
        if (!scanning) {
            return;
        }
        scanning = false;
        try {
            if (adapter != null && adapter.isEnabled()) {
                BluetoothLeScanner scanner = adapter.getBluetoothLeScanner();
                if (scanner != null) {
                    scanner.stopScan(scanCallback);
                }
            }
        } catch (SecurityException | IllegalStateException ignored) {
            // Bluetooth was switched off or permission was revoked mid-scan.
        }
    }

    /** Stop scanning, release any old GATT, then connect to the selected advertiser. */
    public void connect(BleDeviceItem item) {
        if (item == null || item.device == null) {
            return;
        }
        stopScan();
        releaseGattSilently();
        connectionGeneration++;
        activeDevice = item;
        servicesReady = false;
        selectedServiceUuid = null;
        selectedCharacteristicUuid = null;
        selectedCharacteristicObject = null;
        discoveredGroups = Collections.emptyList();
        negotiatedMtu = 23;

        Listener current = listener;
        if (current != null) {
            current.onConnecting(item);
        }
        try {
            BluetoothGatt newGatt = item.device.connectGatt(
                    context, false, gattCallback, BluetoothDevice.TRANSPORT_LE);
            if (newGatt == null) {
                activeDevice = null;
                notifyConnectionFailed(item, "connectGatt 返回空");
                return;
            }
            gatt = newGatt;
        } catch (SecurityException | IllegalStateException e) {
            activeDevice = null;
            notifyConnectionFailed(item, "无法发起连接：" + e.getClass().getSimpleName());
        }
    }

    /** User explicitly closes the picker/connection; no disconnect callback is emitted. */
    public void disconnect() {
        releaseGattSilently();
    }

    public boolean selectCharacteristic(UUID serviceUuid, UUID characteristicUuid) {
        BluetoothGatt currentGatt = gatt;
        if (currentGatt == null || !servicesReady
                || serviceUuid == null || characteristicUuid == null) {
            return false;
        }
        BluetoothGattService service = currentGatt.getService(serviceUuid);
        if (service == null) {
            return false;
        }
        BluetoothGattCharacteristic characteristic =
                service.getCharacteristic(characteristicUuid);
        if (characteristic == null || !isWritableProperties(characteristic.getProperties())) {
            return false;
        }
        clearWriteQueue();
        selectedServiceUuid = serviceUuid;
        selectedCharacteristicUuid = characteristicUuid;
        selectedCharacteristicObject = characteristic;
        return true;
    }

    /** Looks up a remembered characteristic on the currently connected GATT. */
    public BluetoothGattCharacteristic findCharacteristic(UUID serviceUuid,
                                                           UUID characteristicUuid) {
        BluetoothGatt currentGatt = gatt;
        if (currentGatt == null || !servicesReady
                || serviceUuid == null || characteristicUuid == null) {
            return null;
        }
        try {
            BluetoothGattService service = currentGatt.getService(serviceUuid);
            return service == null ? null : service.getCharacteristic(characteristicUuid);
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    public static boolean isWritableProperties(int properties) {
        return (properties & (BluetoothGattCharacteristic.PROPERTY_WRITE
                | BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE)) != 0;
    }

    /**
     * Queue one reliable frame (keyboard / mouse buttons). Uses Write With
     * Response when the selected characteristic supports it.
     */
    public boolean queueFrame(byte[] frame) {
        return enqueueFrame(frame, false);
    }

    /**
     * Queue a latency-sensitive mouse frame. When the characteristic supports
     * Write Without Response, this skips waiting for an ATT response and uses
     * the shorter fast-frame gap.
     */
    public boolean queueMouseFrame(byte[] frame) {
        lastFastWriteRequestMs = SystemClock.uptimeMillis();
        return enqueueFrame(frame, true);
    }

    private boolean enqueueFrame(byte[] frame, boolean mousePriority) {
        if (frame == null || gatt == null || !servicesReady
                || selectedCharacteristicObject == null
                || !isWritableProperties(selectedCharacteristicObject.getProperties())) {
            return false;
        }
        if (writeQueue.size() >= MAX_QUEUED_FRAMES) {
            return false;
        }
        writeQueue.addLast(new WriteRequest(frame.clone(), mousePriority));
        drainWriteQueue();
        return true;
    }

    /** Backward-compatible keyboard-only alias. */
    public boolean queueKeyboardFrame(byte[] frame) {
        return queueFrame(frame);
    }

    private void drainWriteQueue() {
        if (writeInFlight || gatt == null || !servicesReady) {
            return;
        }
        BluetoothGattCharacteristic characteristic = selectedCharacteristicObject;
        if (characteristic == null) {
            writeQueue.clear();
            return;
        }
        if (rssiReadInFlight) {
            // onReadRemoteRssi will call drainWriteQueue again when it completes.
            return;
        }
        long now = SystemClock.uptimeMillis();
        long earliestNext = lastWriteFinishedMs + lastWriteGapMs;
        if (lastWriteFinishedMs > 0L && now < earliestNext) {
            mainHandler.postDelayed(this::drainWriteQueue, earliestNext - now);
            return;
        }
        WriteRequest request = writeQueue.pollFirst();
        if (request == null) {
            return;
        }
        byte[] next = request.data;
        int properties = characteristic.getProperties();
        boolean supportsNoResponse =
                (properties & BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0;
        boolean supportsWithResponse =
                (properties & BluetoothGattCharacteristic.PROPERTY_WRITE) != 0;
        boolean useNoResponse = supportsNoResponse
                && (request.mousePriority || !supportsWithResponse);
        int writeType = useNoResponse
                ? BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
                : BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT;
        characteristic.setWriteType(writeType);
        characteristic.setValue(next);
        writeInFlight = true;
        currentWriteData = next;
        currentWriteFast = useNoResponse;
        lastWriteGapMs = useNoResponse ? FAST_WRITE_GAP_MS : NORMAL_WRITE_GAP_MS;
        boolean started;
        try {
            started = gatt.writeCharacteristic(characteristic);
        } catch (RuntimeException e) {
            started = false;
        }
        if (!started) {
            writeInFlight = false;
            currentWriteData = null;
            currentWriteFast = false;
            lastWriteFinishedMs = SystemClock.uptimeMillis();
            notifyWriteResult(next, false, "writeCharacteristic 未能发起");
            mainHandler.postDelayed(this::drainWriteQueue, lastWriteGapMs);
        }
    }

    private void clearWriteQueue() {
        writeQueue.clear();
        writeInFlight = false;
        currentWriteData = null;
        currentWriteFast = false;
        lastWriteFinishedMs = 0L;
        lastWriteGapMs = NORMAL_WRITE_GAP_MS;
    }

    private void notifyWriteResult(byte[] data, boolean success, String detail) {
        Listener current = listener;
        if (current != null) {
            current.onCharacteristicWriteCompleted(data == null ? new byte[0] : data.clone(),
                    success, detail);
        }
    }

    public void close() {
        stopScan();
        releaseGattSilently();
        listener = null;
    }

    private void releaseGattSilently() {
        BluetoothGatt old = gatt;
        connectionGeneration++;
        mainHandler.removeCallbacks(rssiPollRunnable);
        clearWriteQueue();
        rssiReadInFlight = false;
        gatt = null;
        activeDevice = null;
        servicesReady = false;
        selectedServiceUuid = null;
        selectedCharacteristicUuid = null;
        selectedCharacteristicObject = null;
        discoveredGroups = Collections.emptyList();
        negotiatedMtu = 23;
        if (old != null) {
            try {
                old.disconnect();
            } catch (RuntimeException ignored) {
                // Best effort when the controller is already gone.
            }
            try {
                old.close();
            } catch (RuntimeException ignored) {
                // Already closed.
            }
        }
    }

    private void notifyScanFailed(int code) {
        mainHandler.post(() -> {
            Listener current = listener;
            if (current != null) {
                current.onScanFailed(code);
            }
        });
    }

    private void notifyConnectionFailed(BleDeviceItem device, String reason) {
        mainHandler.post(() -> {
            Listener current = listener;
            if (current != null) {
                current.onConnectionFailed(device, reason);
            }
        });
    }

    private void handleScanResult(ScanResult result) {
        if (!scanning || result == null || result.getDevice() == null) {
            return;
        }
        BluetoothDevice device = result.getDevice();
        String address;
        try {
            address = device.getAddress();
        } catch (SecurityException e) {
            return;
        }
        String name = null;
        ScanRecord record = result.getScanRecord();
        if (record != null) {
            name = record.getDeviceName();
        }
        if (name == null || name.trim().isEmpty()) {
            try {
                name = device.getName();
            } catch (SecurityException ignored) {
                // Address is still enough to list the advertiser.
            }
        }
        BleDeviceItem existing = scanResults.get(address);
        boolean isNew = existing == null;
        if (isNew) {
            existing = new BleDeviceItem(device, address, name, result.getRssi());
            scanResults.put(address, existing);
        } else {
            existing.update(name, result.getRssi());
        }
        Listener current = listener;
        if (current != null) {
            current.onDeviceFound(existing, isNew);
        }
    }

    private final ScanCallback scanCallback = new ScanCallback() {
        @Override
        public void onScanResult(int callbackType, ScanResult result) {
            mainHandler.post(() -> handleScanResult(result));
        }

        @Override
        public void onBatchScanResults(List<ScanResult> results) {
            if (results == null) {
                return;
            }
            for (ScanResult result : results) {
                mainHandler.post(() -> handleScanResult(result));
            }
        }

        @Override
        public void onScanFailed(int errorCode) {
            mainHandler.post(() -> {
                scanning = false;
                Listener current = listener;
                if (current != null) {
                    current.onScanFailed(errorCode);
                }
            });
        }
    };

    private final BluetoothGattCallback gattCallback = new BluetoothGattCallback() {
        @Override
        public void onConnectionStateChange(BluetoothGatt callbackGatt, int status, int newState) {
            if (callbackGatt != gatt) {
                try {
                    callbackGatt.close();
                } catch (RuntimeException ignored) {
                }
                return;
            }
            if (status != BluetoothGatt.GATT_SUCCESS
                    || newState == BluetoothProfile.STATE_DISCONNECTED) {
                boolean wasReady = servicesReady;
                BleDeviceItem device = activeDevice;
                String reason = status == BluetoothGatt.GATT_SUCCESS
                        ? "连接已断开"
                        : String.format(Locale.ROOT, "GATT 状态 0x%02X", status);
                finishCurrentGatt(callbackGatt, wasReady, device, reason);
                return;
            }
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                Listener current = listener;
                BleDeviceItem device = activeDevice;
                if (current != null) {
                    mainHandler.post(() -> {
                        Listener latest = listener;
                        if (latest != null) {
                            latest.onConnectedDiscovering(device);
                        }
                    });
                }
                boolean started;
                try {
                    started = callbackGatt.discoverServices();
                } catch (RuntimeException e) {
                    started = false;
                }
                if (!started) {
                    finishCurrentGatt(callbackGatt, false, device, "无法开始发现服务");
                } else {
                    mainHandler.removeCallbacks(rssiPollRunnable);
                    mainHandler.postDelayed(rssiPollRunnable, RSSI_POLL_INTERVAL_MS);
                }
            }
        }

        @Override
        public void onServicesDiscovered(BluetoothGatt callbackGatt, int status) {
            if (callbackGatt != gatt) {
                return;
            }
            if (status != BluetoothGatt.GATT_SUCCESS) {
                finishCurrentGatt(callbackGatt, false, activeDevice,
                        String.format(Locale.ROOT, "发现服务失败（0x%02X）", status));
                return;
            }
            List<BleServiceGroup> groups = new ArrayList<>();
            try {
                for (BluetoothGattService service : callbackGatt.getServices()) {
                    List<BleCharacteristicItem> characteristics = new ArrayList<>();
                    for (BluetoothGattCharacteristic characteristic
                            : service.getCharacteristics()) {
                        characteristics.add(new BleCharacteristicItem(
                                characteristic.getUuid(), characteristic.getProperties()));
                    }
                    groups.add(new BleServiceGroup(
                            service.getUuid(), service.getType(), characteristics));
                }
            } catch (RuntimeException e) {
                finishCurrentGatt(callbackGatt, false, activeDevice, "读取服务列表失败");
                return;
            }
            discoveredGroups = Collections.unmodifiableList(groups);
            servicesReady = true;
            try {
                // Low-latency keyboard/mouse link; the peripheral/stack may accept
                // a shorter connection interval when supported.
                callbackGatt.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_HIGH);
            } catch (RuntimeException ignored) {
                // Best effort; the existing connection interval still works.
            }
            // Services are available: take an immediate RSSI reading, then repeat.
            mainHandler.removeCallbacks(rssiPollRunnable);
            mainHandler.post(rssiPollRunnable);
            BleDeviceItem device = activeDevice;
            mainHandler.post(() -> {
                Listener current = listener;
                if (current != null && gatt == callbackGatt) {
                    current.onServicesDiscovered(device, discoveredGroups);
                }
            });
        }

        @Override
        public void onReadRemoteRssi(BluetoothGatt callbackGatt, int rssi, int status) {
            if (callbackGatt != gatt) {
                return;
            }
            mainHandler.post(() -> {
                if (callbackGatt != gatt) {
                    return;
                }
                rssiReadInFlight = false;
                BleDeviceItem device = activeDevice;
                if (status == BluetoothGatt.GATT_SUCCESS && device != null) {
                    device.update(null, rssi);
                    Listener current = listener;
                    if (current != null) {
                        current.onRssiUpdated(device, rssi);
                    }
                }
                // An RSSI operation temporarily owns the GATT client; resume writes.
                drainWriteQueue();
            });
        }

        @Override
        public void onCharacteristicWrite(BluetoothGatt callbackGatt,
                                          BluetoothGattCharacteristic characteristic, int status) {
            mainHandler.post(() -> {
                if (callbackGatt != gatt || !writeInFlight
                        || characteristic != selectedCharacteristicObject) {
                    return;
                }
                byte[] completed = currentWriteData;
                long gap = currentWriteFast ? FAST_WRITE_GAP_MS : NORMAL_WRITE_GAP_MS;
                writeInFlight = false;
                currentWriteData = null;
                currentWriteFast = false;
                lastWriteFinishedMs = SystemClock.uptimeMillis();
                lastWriteGapMs = gap;
                boolean success = status == BluetoothGatt.GATT_SUCCESS;
                String detail = success
                        ? "OK"
                        : String.format(Locale.ROOT, "GATT 写入状态 0x%02X", status);
                notifyWriteResult(completed, success, detail);
                mainHandler.postDelayed(BleConnectionManager.this::drainWriteQueue, gap);
            });
        }

        @Override
        public void onMtuChanged(BluetoothGatt callbackGatt, int mtu, int status) {
            if (callbackGatt != gatt || status != BluetoothGatt.GATT_SUCCESS) {
                return;
            }
            negotiatedMtu = mtu;
            mainHandler.post(() -> {
                Listener current = listener;
                if (current != null && callbackGatt == gatt) {
                    current.onMtuChanged(mtu);
                }
            });
        }
    };

    private void finishCurrentGatt(BluetoothGatt callbackGatt, boolean wasReady,
                                   BleDeviceItem device, String reason) {
        final int finishedGeneration = connectionGeneration;
        mainHandler.removeCallbacks(rssiPollRunnable);
        clearWriteQueue();
        rssiReadInFlight = false;
        if (gatt == callbackGatt) {
            gatt = null;
            activeDevice = null;
            servicesReady = false;
            selectedServiceUuid = null;
            selectedCharacteristicUuid = null;
            selectedCharacteristicObject = null;
            discoveredGroups = Collections.emptyList();
            negotiatedMtu = 23;
        }
        try {
            callbackGatt.disconnect();
        } catch (RuntimeException ignored) {
        }
        try {
            callbackGatt.close();
        } catch (RuntimeException ignored) {
        }
        mainHandler.post(() -> {
            if (finishedGeneration != connectionGeneration) {
                return;
            }
            Listener current = listener;
            if (current == null) {
                return;
            }
            if (wasReady) {
                current.onDisconnected(device, reason);
            } else {
                current.onConnectionFailed(device, reason);
            }
        });
    }
}
