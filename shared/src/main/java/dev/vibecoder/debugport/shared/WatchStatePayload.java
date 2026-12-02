package dev.vibecoder.debugport.shared;

import java.nio.charset.StandardCharsets;

/**
 * Zero-dependency UTF-8 key=value serializer/deserializer for {@link WatchState}.
 */
public final class WatchStatePayload {

    private static final String KEY_PERM = "perm";
    private static final String KEY_WIFI = "wifi";
    private static final String KEY_WIRELESS_ADB = "wireless";
    private static final String KEY_USB_ADB = "usb";
    private static final String KEY_IPV4 = "ipv4";
    private static final String KEY_PORT = "port";
    private static final String KEY_REVERTED = "reverted";
    private static final String KEY_UPDATED_AT = "ts";
    private static final String KEY_AUTO_DISABLE_ENABLED = "auto_off";
    private static final String KEY_AUTO_DISABLE_MINUTES = "auto_off_min";
    private static final String KEY_AUTO_DISABLE_REMAINING_MS = "auto_off_rem";
    private static final String KEY_KEEP_WIFI_AWAKE = "keep_wifi";
    private static final String KEY_AUTO_RECOVER_ADB = "auto_recover";
    private static final String KEY_IGNORING_BATTERY_OPT = "batt_unrestricted";
    private static final String KEY_NOTIF_PERM = "notif_perm";
    private static final String KEY_WAKE_SVC_BLOCKED = "wake_blocked";

    private WatchStatePayload() {
    }

    public static byte[] encode(WatchState state) {
        if (state == null) {
            return new byte[0];
        }
        String sanitizedIp = sanitizeValue(state.wifiIpv4);
        String payload = KEY_PERM + "=" + (state.permissionGranted ? "1" : "0") + "\n"
                + KEY_WIFI + "=" + (state.wifiConnected ? "1" : "0") + "\n"
                + KEY_WIRELESS_ADB + "=" + (state.wirelessAdbEnabled ? "1" : "0") + "\n"
                + KEY_USB_ADB + "=" + (state.usbAdbEnabled ? "1" : "0") + "\n"
                + KEY_IPV4 + "=" + sanitizedIp + "\n"
                + KEY_PORT + "=" + state.wifiPort + "\n"
                + KEY_REVERTED + "=" + (state.enableReverted ? "1" : "0") + "\n"
                + KEY_UPDATED_AT + "=" + state.updatedAtMs + "\n"
                + KEY_AUTO_DISABLE_ENABLED + "=" + (state.autoDisableEnabled ? "1" : "0") + "\n"
                + KEY_AUTO_DISABLE_MINUTES + "=" + state.autoDisableMinutes + "\n"
                + KEY_AUTO_DISABLE_REMAINING_MS + "=" + state.autoDisableRemainingMs + "\n"
                + KEY_KEEP_WIFI_AWAKE + "=" + (state.keepWifiAwakeEnabled ? "1" : "0") + "\n"
                + KEY_AUTO_RECOVER_ADB + "=" + (state.autoRecoverAdbEnabled ? "1" : "0") + "\n"
                + KEY_IGNORING_BATTERY_OPT + "=" + (state.ignoringBatteryOptimizations ? "1" : "0") + "\n"
                + KEY_NOTIF_PERM + "=" + (state.notificationPermissionGranted ? "1" : "0") + "\n"
                + KEY_WAKE_SVC_BLOCKED + "=" + (state.wakeServiceBlocked ? "1" : "0");
        return payload.getBytes(StandardCharsets.UTF_8);
    }

    public static WatchState decode(byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            return null;
        }
        String text = new String(bytes, StandardCharsets.UTF_8);
        String[] lines = text.split("\n");

        boolean perm = false;
        boolean wifi = false;
        boolean wireless = false;
        boolean usb = false;
        String ipv4 = "";
        int port = -1;
        boolean reverted = false;
        long ts = 0L;
        boolean autoDisableEnabled = false;
        int autoDisableMinutes = WatchBridgeContract.DEFAULT_AUTO_DISABLE_MINUTES;
        long autoDisableRemainingMs = 0L;
        boolean keepWifiAwake = false;
        boolean autoRecoverAdb = false;
        boolean ignoringBatteryOpt = false;
        boolean notificationPerm = false;
        boolean wakeServiceBlocked = false;
        boolean hasAnyKnownKey = false;

        for (String line : lines) {
            int eq = line.indexOf('=');
            if (eq <= 0) continue;
            String key = line.substring(0, eq).trim();
            String val = line.substring(eq + 1).trim();
            switch (key) {
                case KEY_PERM:
                    perm = "1".equals(val);
                    hasAnyKnownKey = true;
                    break;
                case KEY_WIFI:
                    wifi = "1".equals(val);
                    hasAnyKnownKey = true;
                    break;
                case KEY_WIRELESS_ADB:
                    wireless = "1".equals(val);
                    hasAnyKnownKey = true;
                    break;
                case KEY_USB_ADB:
                    usb = "1".equals(val);
                    hasAnyKnownKey = true;
                    break;
                case KEY_IPV4:
                    ipv4 = val;
                    hasAnyKnownKey = true;
                    break;
                case KEY_PORT:
                    port = parseIntSafe(val, -1);
                    hasAnyKnownKey = true;
                    break;
                case KEY_REVERTED:
                    reverted = "1".equals(val);
                    hasAnyKnownKey = true;
                    break;
                case KEY_UPDATED_AT:
                    ts = parseLongSafe(val, 0L);
                    hasAnyKnownKey = true;
                    break;
                case KEY_AUTO_DISABLE_ENABLED:
                    autoDisableEnabled = "1".equals(val);
                    hasAnyKnownKey = true;
                    break;
                case KEY_AUTO_DISABLE_MINUTES:
                    autoDisableMinutes = parseIntSafe(val, WatchBridgeContract.DEFAULT_AUTO_DISABLE_MINUTES);
                    hasAnyKnownKey = true;
                    break;
                case KEY_AUTO_DISABLE_REMAINING_MS:
                    autoDisableRemainingMs = parseLongSafe(val, 0L);
                    hasAnyKnownKey = true;
                    break;
                case KEY_KEEP_WIFI_AWAKE:
                    keepWifiAwake = "1".equals(val);
                    hasAnyKnownKey = true;
                    break;
                case KEY_AUTO_RECOVER_ADB:
                    autoRecoverAdb = "1".equals(val);
                    hasAnyKnownKey = true;
                    break;
                case KEY_IGNORING_BATTERY_OPT:
                    ignoringBatteryOpt = "1".equals(val);
                    hasAnyKnownKey = true;
                    break;
                case KEY_NOTIF_PERM:
                    notificationPerm = "1".equals(val);
                    hasAnyKnownKey = true;
                    break;
                case KEY_WAKE_SVC_BLOCKED:
                    wakeServiceBlocked = "1".equals(val);
                    hasAnyKnownKey = true;
                    break;
                default:
                    break;
            }
        }

        if (!hasAnyKnownKey) {
            return null;
        }
        return new WatchState(
                perm,
                wifi,
                wireless,
                usb,
                ipv4,
                port,
                reverted,
                ts,
                autoDisableEnabled,
                autoDisableMinutes,
                autoDisableRemainingMs,
                keepWifiAwake,
                autoRecoverAdb,
                ignoringBatteryOpt,
                notificationPerm,
                wakeServiceBlocked
        );
    }

    private static String sanitizeValue(String raw) {
        if (raw == null) return "";
        return raw.replace("\n", "").replace("\r", "").trim();
    }

    private static int parseIntSafe(String val, int fallback) {
        try {
            return Integer.parseInt(val);
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    private static long parseLongSafe(String val, long fallback) {
        try {
            return Long.parseLong(val);
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }
}
