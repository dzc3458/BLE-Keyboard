package com.dzc.keyboard.ble;

import android.bluetooth.BluetoothDevice;

/** One unique BLE advertising device discovered during the current scan. */
public final class BleDeviceItem {
    public final BluetoothDevice device;
    public final String address;
    private String name;
    private int rssi;

    public BleDeviceItem(BluetoothDevice device, String address, String name, int rssi) {
        this.device = device;
        this.address = address;
        this.name = name;
        this.rssi = rssi;
    }

    public void update(String latestName, int latestRssi) {
        if (latestName != null && !latestName.trim().isEmpty()) {
            name = latestName.trim();
        }
        rssi = latestRssi;
    }

    public String displayName() {
        return name == null || name.trim().isEmpty() ? "未命名设备" : name;
    }

    public int rssi() {
        return rssi;
    }
}
