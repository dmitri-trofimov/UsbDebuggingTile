package dev.vibecoder.debugport;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.provider.Settings;

/**
 * Helper class for detecting and managing Samsung One UI Auto Blocker (com.samsung.android.rampart).
 */
public final class SamsungBlockerHelper {

    public static final String PACKAGE_RAMPART = "com.samsung.android.rampart";
    public static final String SETTING_RAMPART_MAIN_SWITCH = "rampart_main_switch_enabled";
    public static final String CMD_FREEZE = "adb shell pm disable-user --user 0 " + PACKAGE_RAMPART;
    public static final String CMD_ENABLE = "adb shell pm enable " + PACKAGE_RAMPART;

    public static final int AUTO_BLOCKER_NOT_SUPPORTED = 0;
    public static final int AUTO_BLOCKER_FROZEN = 1;
    public static final int AUTO_BLOCKER_OFF_SETTINGS = 2;
    public static final int AUTO_BLOCKER_ACTIVE = 3;

    private SamsungBlockerHelper() {
    }

    public static boolean isAutoBlockerSupported(Context context) {
        return getAutoBlockerState(context) != AUTO_BLOCKER_NOT_SUPPORTED;
    }

    public static int getAutoBlockerState(Context context) {
        if (context == null) return AUTO_BLOCKER_NOT_SUPPORTED;
        try {
            PackageManager pm = context.getPackageManager();
            if (pm == null) return AUTO_BLOCKER_NOT_SUPPORTED;
            int matchFlags = PackageManager.MATCH_DISABLED_COMPONENTS | PackageManager.MATCH_UNINSTALLED_PACKAGES;
            ApplicationInfo appInfo = pm.getApplicationInfo(PACKAGE_RAMPART, matchFlags);
            int enabledSetting = pm.getApplicationEnabledSetting(PACKAGE_RAMPART);
            if (enabledSetting == PackageManager.COMPONENT_ENABLED_STATE_DISABLED
                    || enabledSetting == PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER
                    || !appInfo.enabled) {
                return AUTO_BLOCKER_FROZEN;
            }
        } catch (PackageManager.NameNotFoundException ignored) {
            return AUTO_BLOCKER_NOT_SUPPORTED;
        } catch (Exception ignored) {
            return AUTO_BLOCKER_NOT_SUPPORTED;
        }

        try {
            int switchState = Settings.Secure.getInt(
                    context.getContentResolver(),
                    SETTING_RAMPART_MAIN_SWITCH,
                    -1
            );
            if (switchState == 0) {
                return AUTO_BLOCKER_OFF_SETTINGS;
            } else if (switchState == 1) {
                return AUTO_BLOCKER_ACTIVE;
            }
        } catch (Exception ignored) {
        }

        return AUTO_BLOCKER_ACTIVE;
    }

    public static boolean isAutoBlockerActive(Context context) {
        return getAutoBlockerState(context) == AUTO_BLOCKER_ACTIVE;
    }
}
