package dev.vibecoder.debugport;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Binder;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Locale;

/**
 * ADB-only control endpoint allowing authenticated `adb shell` sessions (such as AI coding agents
 * or build scripts) to query status or reset the active auto-lock countdown back to the user's
 * configured slider duration without allowing untrusted apps on the device to invoke it.
 *
 * Usage:
 *   adb shell content call --uri content://dev.vibecoder.debugport --method reset
 *   adb shell content call --uri content://dev.vibecoder.debugport --method reset --arg usb
 *   adb shell content call --uri content://dev.vibecoder.debugport --method reset --arg all
 *   adb shell content call --uri content://dev.vibecoder.debugport --method status
 */
public class AdbControlProvider extends ContentProvider {

    private static final String TAG = "AdbControlProvider";
    public static final String AUTHORITY = "dev.vibecoder.debugport";
    public static final String CMD_ADB_RESET =
            "adb shell content call --uri content://dev.vibecoder.debugport --method reset";
    public static final String CMD_ADB_STATUS =
            "adb shell content call --uri content://dev.vibecoder.debugport --method status";

    public interface TimerResetListener {
        void onTimerResetFromAdb();
    }

    private static volatile TimerResetListener resetListener;

    public static void setTimerResetListener(@Nullable TimerResetListener listener) {
        resetListener = listener;
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Nullable
    @Override
    public Bundle call(@NonNull String authority, @NonNull String method, @Nullable String arg, @Nullable Bundle extras) {
        return call(method, arg, extras);
    }

    @Nullable
    @Override
    public Bundle call(@NonNull String method, @Nullable String arg, @Nullable Bundle extras) {
        enforceAdbOrSystemCaller();

        final long token = Binder.clearCallingIdentity();
        try {
            Context context = getContext();
            Bundle result = new Bundle();
            if (context == null) {
                result.putBoolean("ok", false);
                result.putString("error", "Context unavailable");
                return result;
            }

            if (method == null || method.trim().isEmpty()) {
                result.putBoolean("ok", false);
                result.putString("error", "Missing method. Expected 'reset' or 'status'.");
                return result;
            }

            String normalized = method.trim().toLowerCase(Locale.US);

            switch (normalized) {
                case "reset":
                case "heartbeat":
                case "keepalive":
                    return handleReset(context, arg, extras, result);

                case "status":
                    return handleStatus(context, result);

                default:
                    result.putBoolean("ok", false);
                    result.putString("error", "Unknown method '" + method + "'. Expected 'reset' or 'status'.");
                    return result;
            }
        } finally {
            Binder.restoreCallingIdentity(token);
        }
    }

    static String resolveTarget(@Nullable String arg, @Nullable Bundle extras) {
        String extraTarget = null;
        String extraArg = null;
        if (extras != null) {
            if (extras.containsKey("target")) {
                extraTarget = extras.getString("target");
            }
            if (extras.containsKey("arg")) {
                extraArg = extras.getString("arg");
            }
        }
        return resolveTarget(arg, extraTarget, extraArg);
    }

    static String resolveTarget(@Nullable String arg, @Nullable String extraTarget, @Nullable String extraArg) {
        if (arg != null && !arg.trim().isEmpty()) {
            return arg.trim();
        }
        if (extraTarget != null && !extraTarget.trim().isEmpty()) {
            return extraTarget.trim();
        }
        if (extraArg != null && !extraArg.trim().isEmpty()) {
            return extraArg.trim();
        }
        return null;
    }

    private Bundle handleReset(Context context, @Nullable String arg, @Nullable Bundle extras, Bundle result) {
        String resolved = resolveTarget(arg, extras);
        String target = (resolved == null || resolved.isEmpty())
                ? "wireless"
                : resolved.toLowerCase(Locale.US);

        switch (target) {
            case "usb":
                return resetUsbTimer(context, result);

            case "wireless":
            case "wifi":
                return resetWirelessTimer(context, result);

            case "all":
            case "both":
                return resetAllTimers(context, result);

            default:
                result.putBoolean("ok", false);
                result.putString("error",
                        "Unknown target '" + (resolved != null ? resolved : arg) + "'. Expected 'wireless', 'usb', or 'all'.");
                return result;
        }
    }

    private Bundle resetUsbTimer(Context context, Bundle result) {
        boolean usbOn = AdbSettingsHelper.isUsbAdbEnabled(context);
        boolean usbAuto = AutoDisableManager.isAutoDisableEnabled(context);
        result.putBoolean("usb_adb", usbOn);
        result.putBoolean("auto_lock_enabled", usbAuto);

        if (!usbOn) {
            result.putBoolean("ok", false);
            result.putString("message", "USB debugging is currently off");
            return result;
        }
        int mins = AutoDisableManager.getTimeoutMinutes(context);
        result.putInt("timeout_minutes", mins);
        if (!usbAuto) {
            result.putBoolean("ok", true);
            result.putInt("remaining_seconds", -1);
            result.putString("message", "USB turn-off timer is disabled; port stays open");
            return result;
        }
        boolean usbConnected = AutoDisableManager.isUsbConnected(context);
        result.putBoolean("usb_connected", usbConnected);
        if (usbConnected) {
            result.putBoolean("ok", true);
            result.putInt("remaining_seconds", -1);
            result.putString("message", "USB cable is currently connected; unplug grace timer only runs while unplugged");
            return result;
        }
        AutoDisableManager.resetTimeout(context);
        notifyUiReset();
        Log.i(TAG, "USB unplug grace timer reset via ADB shell to " + mins + " min");
        result.putBoolean("ok", true);
        result.putInt("remaining_seconds", AutoDisableManager.getRemainingSeconds(context));
        result.putString("message", "USB turn-off timer reset to " + AutoDisableManager.formatTimeout(mins));
        return result;
    }

    private Bundle resetWirelessTimer(Context context, Bundle result) {
        boolean wirelessSupported = AdbSettingsHelper.isWirelessAdbSupported();
        if (!wirelessSupported) {
            result.putBoolean("ok", false);
            result.putString("message", "Wireless debugging requires Android 11+");
            return result;
        }

        boolean wirelessOn = AdbSettingsHelper.isWirelessAdbEnabled(context);
        boolean autoLockOn = WirelessAutoDisableManager.isAutoDisableEnabled(context);
        result.putBoolean("wireless_adb", wirelessOn);
        result.putBoolean("auto_lock_enabled", autoLockOn);

        if (!wirelessOn) {
            result.putBoolean("ok", false);
            result.putString("message", "Wireless debugging is currently off");
            return result;
        }

        if (!autoLockOn) {
            result.putBoolean("ok", true);
            result.putInt("remaining_seconds", -1);
            result.putString("message", "Session timeout is disabled; wireless debugging stays on");
            return result;
        }

        int timeoutMins = WirelessAutoDisableManager.getTimeoutMinutes(context);
        WirelessAutoDisableManager.resetTimeout(context);
        int remainingSec = WirelessAutoDisableManager.getRemainingSeconds(context);
        notifyUiReset();

        Log.i(TAG, "Wireless session timer reset via ADB shell to " + timeoutMins + " min");

        result.putBoolean("ok", true);
        result.putInt("timeout_minutes", timeoutMins);
        result.putInt("remaining_seconds", remainingSec);
        result.putString("message", "Wireless session timer reset to " + WirelessAutoDisableManager.formatTimeout(timeoutMins));
        return result;
    }

    private Bundle resetAllTimers(Context context, Bundle result) {
        boolean anyActiveSession = false;
        boolean didReset = false;

        if (AdbSettingsHelper.isUsbAdbEnabled(context)) {
            anyActiveSession = true;
            if (AutoDisableManager.isAutoDisableEnabled(context) && !AutoDisableManager.isUsbConnected(context)) {
                AutoDisableManager.resetTimeout(context);
                didReset = true;
            }
        }

        if (AdbSettingsHelper.isWirelessAdbSupported() && AdbSettingsHelper.isWirelessAdbEnabled(context)) {
            anyActiveSession = true;
            if (WirelessAutoDisableManager.isAutoDisableEnabled(context)) {
                WirelessAutoDisableManager.resetTimeout(context);
                didReset = true;
            }
        }

        if (didReset) {
            notifyUiReset();
        }

        handleStatus(context, result);
        result.putBoolean("ok", anyActiveSession);
        result.putString("message", !anyActiveSession
                ? "Neither USB nor Wireless debugging is currently active"
                : (didReset ? "Active timer(s) reset" : "No active countdown running (ports stay open)"));
        return result;
    }

    private Bundle handleStatus(Context context, Bundle result) {
        result.putBoolean("ok", true);

        boolean usbOn = AdbSettingsHelper.isUsbAdbEnabled(context);
        boolean usbAuto = AutoDisableManager.isAutoDisableEnabled(context);
        result.putBoolean("usb_adb", usbOn);
        result.putBoolean("usb_connected", AutoDisableManager.isUsbConnected(context));
        result.putBoolean("usb_auto_lock_enabled", usbAuto);
        result.putInt("usb_timeout_minutes", AutoDisableManager.getTimeoutMinutes(context));
        result.putInt("usb_remaining_seconds", AutoDisableManager.getRemainingSeconds(context));

        boolean wirelessSupported = AdbSettingsHelper.isWirelessAdbSupported();
        result.putBoolean("wireless_supported", wirelessSupported);
        boolean wirelessOn = AdbSettingsHelper.isWirelessAdbEnabled(context);
        boolean wirelessAuto = WirelessAutoDisableManager.isAutoDisableEnabled(context);
        result.putBoolean("wireless_adb", wirelessOn);
        result.putBoolean("wifi_connected", AdbSettingsHelper.isWifiConnected(context));
        result.putBoolean("wireless_auto_lock_enabled", wirelessAuto);
        result.putInt("wireless_timeout_minutes", WirelessAutoDisableManager.getTimeoutMinutes(context));
        result.putInt("wireless_remaining_seconds", WirelessAutoDisableManager.getRemainingSeconds(context));
        result.putBoolean("wireless_keep_alive_enabled", WirelessKeepAliveManager.isKeepAliveEnabled(context));
        result.putBoolean("wireless_auto_recover_enabled", WirelessKeepAliveManager.isAutoRecoverEnabled(context));
        result.putBoolean("wireless_keep_alive_running", WirelessKeepAliveService.isRunning());

        String ip = WirelessEndpointResolver.getCachedIp();
        if (ip == null && wirelessOn) {
            ip = AdbSettingsHelper.getWifiIpAddress(context);
        }
        int port = WirelessEndpointResolver.getCachedPort();
        result.putString("wireless_ip", ip != null ? ip : "");
        result.putInt("wireless_port", port);
        if (ip != null && !ip.trim().isEmpty() && port > 0) {
            result.putString("wireless_connect_cmd", "adb connect " + AutoLockUtils.formatHostAddress(ip) + ":" + port);
        }
        return result;
    }

    private void enforceAdbOrSystemCaller() {
        int uid = Binder.getCallingUid();
        if (uid != Process.SHELL_UID
                && uid != Process.ROOT_UID
                && uid != Process.SYSTEM_UID
                && uid != Process.myUid()) {
            throw new SecurityException("Access denied: AdbControlProvider is restricted to ADB shell (UID 2000)");
        }
    }

    private void notifyUiReset() {
        TimerResetListener listener = resetListener;
        if (listener != null) {
            new Handler(Looper.getMainLooper()).post(() -> {
                TimerResetListener current = resetListener;
                if (current != null) {
                    current.onTimerResetFromAdb();
                }
            });
        }
    }

    @Nullable
    @Override
    public Cursor query(@NonNull Uri uri, @Nullable String[] projection, @Nullable String selection,
                        @Nullable String[] selectionArgs, @Nullable String sortOrder) {
        enforceAdbOrSystemCaller();
        return null;
    }

    @Nullable
    @Override
    public String getType(@NonNull Uri uri) {
        enforceAdbOrSystemCaller();
        return null;
    }

    @Nullable
    @Override
    public Uri insert(@NonNull Uri uri, @Nullable ContentValues values) {
        enforceAdbOrSystemCaller();
        return null;
    }

    @Override
    public int delete(@NonNull Uri uri, @Nullable String selection, @Nullable String[] selectionArgs) {
        enforceAdbOrSystemCaller();
        return 0;
    }

    @Override
    public int update(@NonNull Uri uri, @Nullable ContentValues values, @Nullable String selection,
                      @Nullable String[] selectionArgs) {
        enforceAdbOrSystemCaller();
        return 0;
    }
}
