package com.dzc.keyboard.ble;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class BleHistoryTest {
    private static final String SERVICE = "0000ffe0-0000-1000-8000-00805f9b34fb";
    private static final String CHAR = "0000ffe1-0000-1000-8000-00805f9b34fb";

    @Test
    public void serializationKeepsNameAddressAndExactCharacteristic() {
        BleHistoryEntry entry = new BleHistoryEntry(
                "aa:bb:cc:dd:ee:ff", "JDY-29 测试", SERVICE, CHAR, 123456789L);
        List<BleHistoryEntry> restored = BleHistory.decode(
                BleHistory.encode(Collections.singletonList(entry)));
        assertEquals(1, restored.size());
        BleHistoryEntry actual = restored.get(0);
        assertEquals("AA:BB:CC:DD:EE:FF", actual.address);
        assertEquals("JDY-29 测试", actual.name);
        assertEquals(SERVICE, actual.serviceUuid);
        assertEquals(CHAR, actual.characteristicUuid);
        assertEquals(123456789L, actual.lastConnectedAt);
    }

    @Test
    public void rememberDeduplicatesByAddressAndKeepsExactCharacteristic() {
        BleHistoryEntry old = new BleHistoryEntry(
                "AA:BB:CC:DD:EE:01", "旧设备", SERVICE, CHAR, 1L);
        BleHistoryEntry updated = new BleHistoryEntry(
                "aa:bb:cc:dd:ee:01", "新名字", SERVICE, "0000ffe2-0000-1000-8000-00805f9b34fb", 2L);
        BleHistoryEntry other = new BleHistoryEntry(
                "AA:BB:CC:DD:EE:02", "另一台", SERVICE, CHAR, 3L);
        List<BleHistoryEntry> result = BleHistory.remember(
                Arrays.asList(old, other), updated);
        assertEquals(2, result.size());
        assertEquals("AA:BB:CC:DD:EE:01", result.get(0).address);
        assertEquals("0000ffe2-0000-1000-8000-00805f9b34fb", result.get(0).characteristicUuid);
        assertEquals("另一台", result.get(1).displayName());
    }

    @Test
    public void rememberCapsAtSixEntries() {
        List<BleHistoryEntry> history = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            history = BleHistory.remember(history, new BleHistoryEntry(
                    "AA:BB:CC:DD:EE:0" + i, "D" + i, SERVICE, CHAR, i));
        }
        assertEquals(6, history.size());
        assertEquals("AA:BB:CC:DD:EE:07", history.get(0).address);
        assertEquals("AA:BB:CC:DD:EE:02", history.get(5).address);
    }

    @Test
    public void incompleteRecordIsNotRememberedForQuickConnect() {
        BleHistoryEntry incomplete = new BleHistoryEntry(
                "AA:BB:CC:DD:EE:FF", "JDY", "", CHAR, 1L);
        assertFalse(incomplete.isComplete());
        assertTrue(BleHistory.remember(Collections.emptyList(), incomplete).isEmpty());
        assertTrue(BleHistory.remember(
                Collections.singletonList(incomplete), incomplete).isEmpty());
    }

    @Test
    public void corruptHistoryLineIsSkipped() {
        BleHistoryEntry good = new BleHistoryEntry(
                "AA:BB:CC:DD:EE:01", "JDY", SERVICE, CHAR, 9L);
        List<BleHistoryEntry> restored = BleHistory.decode(
                "badline\n" + BleHistory.encode(Collections.singletonList(good)));
        assertEquals(1, restored.size());
        assertEquals("JDY", restored.get(0).displayName());
    }
}
