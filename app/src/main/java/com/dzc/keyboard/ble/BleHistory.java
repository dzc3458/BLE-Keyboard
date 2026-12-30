package com.dzc.keyboard.ble;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

/**
 * Recency ordering and simple persistence codec for the quick-connect history.
 * Pure Java so it can be covered by local JVM unit tests.
 */
public final class BleHistory {
    public static final int MAX_ENTRIES = 6;
    private static final int FIELD_COUNT = 5;

    private BleHistory() {
    }

    /** Returns a new list with newest first, replacing any earlier record for the same address. */
    public static List<BleHistoryEntry> remember(List<BleHistoryEntry> existing,
                                                 BleHistoryEntry newest) {
        List<BleHistoryEntry> result = new ArrayList<>();
        if (newest != null && newest.isComplete()) {
            result.add(newest);
        }
        if (existing != null) {
            for (BleHistoryEntry entry : existing) {
                if (entry == null || !entry.isComplete()) {
                    continue;
                }
                boolean sameAddress = false;
                for (BleHistoryEntry kept : result) {
                    if (kept.address.equalsIgnoreCase(entry.address)) {
                        sameAddress = true;
                        break;
                    }
                }
                if (sameAddress) {
                    continue;
                }
                if (result.size() >= MAX_ENTRIES) {
                    break;
                }
                result.add(entry);
            }
        }
        return result;
    }

    public static String encode(List<BleHistoryEntry> entries) {
        if (entries == null || entries.isEmpty()) {
            return "";
        }
        StringBuilder out = new StringBuilder();
        for (BleHistoryEntry entry : entries) {
            if (entry == null || !entry.isComplete()) {
                continue;
            }
            if (out.length() > 0) {
                out.append('\n');
            }
            out.append(entry.lastConnectedAt).append(';')
                    .append(field(entry.name)).append(';')
                    .append(field(entry.address)).append(';')
                    .append(field(entry.serviceUuid)).append(';')
                    .append(field(entry.characteristicUuid));
        }
        return out.toString();
    }

    public static List<BleHistoryEntry> decode(String raw) {
        List<BleHistoryEntry> result = new ArrayList<>();
        if (raw == null || raw.isEmpty()) {
            return result;
        }
        for (String line : raw.split("\n")) {
            if (line.isEmpty()) {
                continue;
            }
            String[] parts = line.split(";", -1);
            if (parts.length != FIELD_COUNT) {
                continue;
            }
            try {
                long timestamp = Long.parseLong(parts[0]);
                BleHistoryEntry entry = new BleHistoryEntry(
                        unfield(parts[2]), unfield(parts[1]),
                        unfield(parts[3]), unfield(parts[4]), timestamp);
                if (!entry.isComplete() || containsAddress(result, entry.address)) {
                    continue;
                }
                if (result.size() < MAX_ENTRIES) {
                    result.add(entry);
                }
            } catch (IllegalArgumentException ignored) {
                // Skip one corrupt line without losing the remaining history.
            }
        }
        return result;
    }

    private static boolean containsAddress(List<BleHistoryEntry> entries, String address) {
        for (BleHistoryEntry entry : entries) {
            if (entry.address.equalsIgnoreCase(address)) {
                return true;
            }
        }
        return false;
    }

    private static String field(String value) {
        String safe = value == null ? "" : value;
        return Base64.getUrlEncoder().withoutPadding()
                .encodeToString(safe.getBytes(StandardCharsets.UTF_8));
    }

    private static String unfield(String value) {
        return new String(Base64.getUrlDecoder().decode(value), StandardCharsets.UTF_8);
    }
}
