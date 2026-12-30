package com.dzc.keyboard.ble;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/** A discovered GATT service and its characteristics. */
public final class BleServiceGroup {
    public final UUID uuid;
    public final int type;
    public final List<BleCharacteristicItem> characteristics;

    public BleServiceGroup(UUID uuid, int type, List<BleCharacteristicItem> characteristics) {
        this.uuid = uuid;
        this.type = type;
        this.characteristics = Collections.unmodifiableList(new ArrayList<>(characteristics));
    }

    public String shortUuid() {
        return BleFormat.shortUuid(uuid);
    }
}
