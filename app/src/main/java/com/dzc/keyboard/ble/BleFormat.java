package com.dzc.keyboard.ble;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** Pure formatting helpers shared by the BLE picker and its unit tests. */
public final class BleFormat {
    private static final String BASE_UUID_SUFFIX = "-0000-1000-8000-00805f9b34fb";

    private static final int PROPERTY_BROADCAST = 0x01;
    private static final int PROPERTY_READ = 0x02;
    private static final int PROPERTY_WRITE_NO_RESPONSE = 0x04;
    private static final int PROPERTY_WRITE = 0x08;
    private static final int PROPERTY_NOTIFY = 0x10;
    private static final int PROPERTY_INDICATE = 0x20;
    private static final int PROPERTY_SIGNED_WRITE = 0x40;
    private static final int PROPERTY_EXTENDED_PROPS = 0x80;

    private BleFormat() {
    }

    /** Returns "FFE0" for a Bluetooth SIG 16-bit UUID, otherwise the full uppercase UUID. */
    public static String shortUuid(UUID uuid) {
        if (uuid == null) {
            return "";
        }
        String text = uuid.toString().toLowerCase(Locale.ROOT);
        if (text.endsWith(BASE_UUID_SUFFIX)) {
            return text.substring(4, 8).toUpperCase(Locale.ROOT);
        }
        return text.toUpperCase(Locale.ROOT);
    }

    /** Human-readable GATT characteristic properties bit mask. */
    public static String properties(int properties) {
        List<String> names = new ArrayList<>();
        if ((properties & PROPERTY_READ) != 0) names.add("READ");
        if ((properties & PROPERTY_WRITE) != 0) names.add("WRITE");
        if ((properties & PROPERTY_WRITE_NO_RESPONSE) != 0) names.add("WRITE_NO_RESPONSE");
        if ((properties & PROPERTY_NOTIFY) != 0) names.add("NOTIFY");
        if ((properties & PROPERTY_INDICATE) != 0) names.add("INDICATE");
        if ((properties & PROPERTY_SIGNED_WRITE) != 0) names.add("SIGNED_WRITE");
        if ((properties & PROPERTY_BROADCAST) != 0) names.add("BROADCAST");
        if ((properties & PROPERTY_EXTENDED_PROPS) != 0) names.add("EXTENDED_PROPS");
        if (names.isEmpty()) {
            return "NONE";
        }
        return String.join(" | ", names);
    }
}
