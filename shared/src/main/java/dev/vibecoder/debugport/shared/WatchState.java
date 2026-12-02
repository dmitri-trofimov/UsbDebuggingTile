package dev.vibecoder.debugport.shared;

import java.util.Objects;

/**
 * Immutable snapshot of the watch's Wireless Debugging readiness and active state.
 */
public final class WatchState {

    public final boolean permissionGranted;
    public final boolean wifiConnected;
    public final boolean wirelessAdbEnabled;
    public final boolean usbAdbEnabled;
    public final String wifiIpv4;
    public final int wifiPort;
    public final boolean enableReverted;
    public final long updatedAtMs;
    public final boolean autoDisableEnabled;
    public final int autoDisableMinutes;
    public final long autoDisableRemainingMs;
    public final boolean keepWifiAwakeEnabled;
    public final boolean autoRecoverAdbEnabled;
    public final boolean ignoringBatteryOptimizations;
    public final boolean notificationPermissionGranted;
    public final boolean wakeServiceBlocked;

    public WatchState(
            boolean permissionGranted,
            boolean wifiConnected,
            boolean wirelessAdbEnabled,
            boolean usbAdbEnabled,
            String wifiIpv4,
            int wifiPort,
            boolean enableReverted,
            long updatedAtMs
    ) {
        this(
                permissionGranted,
                wifiConnected,
                wirelessAdbEnabled,
                usbAdbEnabled,
                wifiIpv4,
                wifiPort,
                enableReverted,
                updatedAtMs,
                false,
                WatchBridgeContract.DEFAULT_AUTO_DISABLE_MINUTES,
                0L,
                false,
                false,
                false,
                false,
                false
        );
    }

    public WatchState(
            boolean permissionGranted,
            boolean wifiConnected,
            boolean wirelessAdbEnabled,
            boolean usbAdbEnabled,
            String wifiIpv4,
            int wifiPort,
            boolean enableReverted,
            long updatedAtMs,
            boolean autoDisableEnabled,
            int autoDisableMinutes,
            long autoDisableRemainingMs
    ) {
        this(
                permissionGranted,
                wifiConnected,
                wirelessAdbEnabled,
                usbAdbEnabled,
                wifiIpv4,
                wifiPort,
                enableReverted,
                updatedAtMs,
                autoDisableEnabled,
                autoDisableMinutes,
                autoDisableRemainingMs,
                false,
                false,
                false,
                false,
                false
        );
    }

    public WatchState(
            boolean permissionGranted,
            boolean wifiConnected,
            boolean wirelessAdbEnabled,
            boolean usbAdbEnabled,
            String wifiIpv4,
            int wifiPort,
            boolean enableReverted,
            long updatedAtMs,
            boolean autoDisableEnabled,
            int autoDisableMinutes,
            long autoDisableRemainingMs,
            boolean keepWifiAwakeEnabled,
            boolean autoRecoverAdbEnabled,
            boolean ignoringBatteryOptimizations
    ) {
        this(
                permissionGranted,
                wifiConnected,
                wirelessAdbEnabled,
                usbAdbEnabled,
                wifiIpv4,
                wifiPort,
                enableReverted,
                updatedAtMs,
                autoDisableEnabled,
                autoDisableMinutes,
                autoDisableRemainingMs,
                keepWifiAwakeEnabled,
                autoRecoverAdbEnabled,
                ignoringBatteryOptimizations,
                false,
                false
        );
    }

    public WatchState(
            boolean permissionGranted,
            boolean wifiConnected,
            boolean wirelessAdbEnabled,
            boolean usbAdbEnabled,
            String wifiIpv4,
            int wifiPort,
            boolean enableReverted,
            long updatedAtMs,
            boolean autoDisableEnabled,
            int autoDisableMinutes,
            long autoDisableRemainingMs,
            boolean keepWifiAwakeEnabled,
            boolean autoRecoverAdbEnabled,
            boolean ignoringBatteryOptimizations,
            boolean notificationPermissionGranted,
            boolean wakeServiceBlocked
    ) {
        this.permissionGranted = permissionGranted;
        this.wifiConnected = wifiConnected;
        this.wirelessAdbEnabled = wirelessAdbEnabled;
        this.usbAdbEnabled = usbAdbEnabled;
        this.wifiIpv4 = wifiIpv4 != null ? wifiIpv4 : "";
        this.wifiPort = wifiPort > 0 ? wifiPort : -1;
        this.enableReverted = enableReverted;
        this.updatedAtMs = updatedAtMs;
        this.autoDisableEnabled = autoDisableEnabled;
        this.autoDisableMinutes = autoDisableMinutes > 0
                ? autoDisableMinutes
                : WatchBridgeContract.DEFAULT_AUTO_DISABLE_MINUTES;
        this.autoDisableRemainingMs = Math.max(0L, autoDisableRemainingMs);
        this.keepWifiAwakeEnabled = keepWifiAwakeEnabled;
        this.autoRecoverAdbEnabled = autoRecoverAdbEnabled;
        this.ignoringBatteryOptimizations = ignoringBatteryOptimizations;
        this.notificationPermissionGranted = notificationPermissionGranted;
        this.wakeServiceBlocked = wakeServiceBlocked;
    }

    public boolean hasEndpoint() {
        return !wifiIpv4.trim().isEmpty() && wifiPort > 0;
    }

    public String getFormattedEndpoint() {
        if (!hasEndpoint()) return null;
        return formatHostAddress(wifiIpv4.trim()) + ":" + wifiPort;
    }

    public String getConnectCommand() {
        String endpoint = getFormattedEndpoint();
        return endpoint != null ? "adb connect " + endpoint : null;
    }

    public static String formatHostAddress(String rawHost) {
        if (rawHost == null) return "";
        String trimmed = rawHost.trim();
        int zoneIdx = trimmed.indexOf('%');
        if (zoneIdx > 0) {
            trimmed = trimmed.substring(0, zoneIdx);
        }
        if (trimmed.contains(":") && !trimmed.startsWith("[") && !trimmed.endsWith("]")) {
            return "[" + trimmed + "]";
        }
        return trimmed;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof WatchState)) return false;
        WatchState that = (WatchState) o;
        return permissionGranted == that.permissionGranted
                && wifiConnected == that.wifiConnected
                && wirelessAdbEnabled == that.wirelessAdbEnabled
                && usbAdbEnabled == that.usbAdbEnabled
                && wifiPort == that.wifiPort
                && enableReverted == that.enableReverted
                && updatedAtMs == that.updatedAtMs
                && autoDisableEnabled == that.autoDisableEnabled
                && autoDisableMinutes == that.autoDisableMinutes
                && autoDisableRemainingMs == that.autoDisableRemainingMs
                && keepWifiAwakeEnabled == that.keepWifiAwakeEnabled
                && autoRecoverAdbEnabled == that.autoRecoverAdbEnabled
                && ignoringBatteryOptimizations == that.ignoringBatteryOptimizations
                && notificationPermissionGranted == that.notificationPermissionGranted
                && wakeServiceBlocked == that.wakeServiceBlocked
                && Objects.equals(wifiIpv4, that.wifiIpv4);
    }

    @Override
    public int hashCode() {
        return Objects.hash(
                permissionGranted,
                wifiConnected,
                wirelessAdbEnabled,
                usbAdbEnabled,
                wifiIpv4,
                wifiPort,
                enableReverted,
                updatedAtMs,
                autoDisableEnabled,
                autoDisableMinutes,
                autoDisableRemainingMs,
                keepWifiAwakeEnabled,
                autoRecoverAdbEnabled,
                ignoringBatteryOptimizations,
                notificationPermissionGranted,
                wakeServiceBlocked
        );
    }
}
