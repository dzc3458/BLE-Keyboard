package com.dzc.keyboard.ble;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.UUID;

public class BleFormatTest {
    @Test
    public void bluetoothSigUuidsUseShortUppercaseForm() {
        assertEquals("FFE0", BleFormat.shortUuid(
                UUID.fromString("0000ffe0-0000-1000-8000-00805f9b34fb")));
        assertEquals("FFE1", BleFormat.shortUuid(
                UUID.fromString("0000ffe1-0000-1000-8000-00805f9b34fb")));
        assertEquals("1800", BleFormat.shortUuid(
                UUID.fromString("00001800-0000-1000-8000-00805f9b34fb")));
    }

    @Test
    public void custom128BitUuidStaysFullUppercase() {
        UUID uuid = UUID.fromString("6e400001-b5a3-f393-e0a9-e50e24dcca9e");
        assertEquals("6E400001-B5A3-F393-E0A9-E50E24DCCA9E", BleFormat.shortUuid(uuid));
    }

    @Test
    public void characteristicPropertiesAreReadable() {
        assertEquals("WRITE | WRITE_NO_RESPONSE | NOTIFY", BleFormat.properties(0x08 | 0x04 | 0x10));
        assertEquals("READ | NOTIFY", BleFormat.properties(0x02 | 0x10));
        assertEquals("NONE", BleFormat.properties(0));
    }
}
