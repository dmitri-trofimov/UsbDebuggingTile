package dev.vibecoder.debugport.shared;

/**
 * Shared Wearable Data Layer capability names, message paths, and payload keys
 * used by both :app (phone) and :wear (watch).
 */
public final class WatchBridgeContract {

    public static final String CAPABILITY_WATCH = "debugport_watch";
    public static final String CAPABILITY_PHONE = "debugport_phone";

    public static final String PATH_PREFIX = "/watch/wireless_adb";
    public static final String PATH_REQUEST_STATUS = "/watch/wireless_adb/status";
    public static final String PATH_TOGGLE_WIRELESS_ADB = "/watch/wireless_adb/toggle";
    public static final String PATH_SET_WIRELESS_ADB = "/watch/wireless_adb/set";
    public static final String PATH_SET_AUTO_DISABLE = "/watch/wireless_adb/auto_disable";
    public static final String PATH_SET_WIFI_KEEP_ALIVE = "/watch/wireless_adb/wifi_keep_alive";
    public static final String PATH_RESTART_WIRELESS_ADB = "/watch/wireless_adb/restart";
    public static final String PATH_REQUEST_PERMISSIONS = "/watch/wireless_adb/request_permissions";
    public static final String PATH_STATE_SYNC = "/watch/wireless_adb/state_sync";
    public static final String PATH_STATE_DATA = "/watch/wireless_adb/state";

    public static final int DEFAULT_AUTO_DISABLE_MINUTES = 30;
    public static final int[] AUTO_DISABLE_TIMEOUT_OPTIONS = {5, 15, 30, 60, 120, 240};
    public static final boolean DEFAULT_KEEP_WIFI_AWAKE = true;
    public static final boolean DEFAULT_AUTO_RECOVER_ADB = true;

    public static final String DATA_ITEM_KEY_PAYLOAD = "payload";

    private WatchBridgeContract() {
    }
}
