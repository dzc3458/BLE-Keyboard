package com.dzc.keyboard.ble;

import java.util.UUID;

/** Snapshot of one GATT characteristic shown in the picker. */
public final class BleCharacteristicItem {
    public final UUID uuid;
    public final int properties;

    public BleCharacteristicItem(UUID uuid, int properties) {
        this.uuid = uuid;
        this.properties = properties;
    }

    public String shortUuid() {
        return BleFormat.shortUuid(uuid);
    }

    public String propertiesLabel() {
        return BleFormat.properties(properties);
    }

    public boolean isWritable() {
        return (properties & (0x08 | 0x04)) != 0;
    }
}
