package com.dzc.keyboard.ble;

import java.util.Locale;

/** One BLE target that was successfully connected and had a writable characteristic selected. */
public final class BleHistoryEntry {
    public final String address;
    public final String name;
    public final String serviceUuid;
    public final String characteristicUuid;
    public final long lastConnectedAt;

    public BleHistoryEntry(String address, String name, String serviceUuid,
                           String characteristicUuid, long lastConnectedAt) {
        this.address = address == null ? "" : address.trim().toUpperCase(Locale.ROOT);
        this.name = name == null ? "" : name.trim();
        this.serviceUuid = serviceUuid == null ? "" : serviceUuid.trim().toLowerCase(Locale.ROOT);
        this.characteristicUuid =
                characteristicUuid == null ? "" : characteristicUuid.trim().toLowerCase(Locale.ROOT);
        this.lastConnectedAt = lastConnectedAt;
    }

    public String displayName() {
        return name.isEmpty() ? "未命名设备" : name;
    }

    /** A record is only useful for automatic reconnect when it knows the characteristic to use. */
    public boolean isComplete() {
        return !address.isEmpty() && !serviceUuid.isEmpty() && !characteristicUuid.isEmpty();
    }
}
