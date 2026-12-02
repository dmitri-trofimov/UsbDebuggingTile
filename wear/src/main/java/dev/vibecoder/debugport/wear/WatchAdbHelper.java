package dev.vibecoder.debugport.wear;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.RouteInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.service.quicksettings.TileService;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.Arrays;
import java.util.Collections;
import java.util.Enumeration;

import dev.vibecoder.debugport.shared.WatchState;

/**
 * Helper for inspecting and toggling Wireless/USB ADB settings and Wi-Fi state on Wear OS.
 */
public final class WatchAdbHelper {

    public static final String SETTING_ADB_WIFI_ENABLED = "adb_wifi_enabled";
    public static final String SETTING_ADB_ALLOWED_CONNECTION_TIME = "adb_allowed_connection_time";
    private static final long DEFAULT_ADB_AUTH_TIMEOUT_MS = 604_800_000L;

    private WatchAdbHelper() {
    }

    public static boolean hasSecureSettingsPermission(Context context) {
        if (context == null) return false;
        return context.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS)
                == PackageManager.PERMISSION_GRANTED;
    }

    /**
     * Disables Android's 7-day automatic ADB pairing/key revocation ("Disable adb authorization
     * timeout") on Wear OS so paired workstations do not fail with CERTIFICATE_UNKNOWN a week later.
     */
    public static void ensureAdbAuthTimeoutDisabled(Context context) {
        if (context == null || !hasSecureSettingsPermission(context)) return;
        try {
            long current = Settings.Global.getLong(
                    context.getContentResolver(),
                    SETTING_ADB_ALLOWED_CONNECTION_TIME,
                    DEFAULT_ADB_AUTH_TIMEOUT_MS
            );
            if (current != 0L) {
                Settings.Global.putLong(
                        context.getContentResolver(),
                        SETTING_ADB_ALLOWED_CONNECTION_TIME,
                        0L
                );
            }
        } catch (Exception ignored) {
        }
    }

    public static boolean isWirelessAdbEnabled(Context context) {
        if (context == null) return false;
        return Settings.Global.getInt(
                context.getContentResolver(),
                SETTING_ADB_WIFI_ENABLED,
                0
        ) == 1;
    }

    public static void setWirelessAdbEnabled(Context context, boolean enabled) throws SecurityException {
        if (context == null) return;
        if (enabled) {
            ensureAdbAuthTimeoutDisabled(context);
        }
        Settings.Global.putInt(
                context.getContentResolver(),
                SETTING_ADB_WIFI_ENABLED,
                enabled ? 1 : 0
        );
    }

    public static boolean isUsbAdbEnabled(Context context) {
        if (context == null) return false;
        return Settings.Global.getInt(
                context.getContentResolver(),
                Settings.Global.ADB_ENABLED,
                0
        ) == 1;
    }

    public static void setUsbAdbEnabled(Context context, boolean enabled) throws SecurityException {
        if (context == null) return;
        if (enabled) {
            ensureAdbAuthTimeoutDisabled(context);
        }
        Settings.Global.putInt(
                context.getContentResolver(),
                Settings.Global.ADB_ENABLED,
                enabled ? 1 : 0
        );
    }

    public static boolean isWifiConnected(Context context) {
        ConnectivityManager cm = getConnectivityManager(context);
        return cm != null && findActiveWifiNetwork(cm) != null;
    }

    public static String getWifiIpv4Address(Context context) {
        ConnectivityManager cm = getConnectivityManager(context);
        if (cm == null) return null;
        Network wifiNetwork = findActiveWifiNetwork(cm);
        if (wifiNetwork == null) return null;

        try {
            LinkProperties lp = cm.getLinkProperties(wifiNetwork);
            if (lp == null) return null;
            for (LinkAddress la : lp.getLinkAddresses()) {
                InetAddress addr = la.getAddress();
                if (addr instanceof Inet4Address && !addr.isLoopbackAddress()) {
                    return addr.getHostAddress();
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    public static String getWifiIpAddress(Context context) {
        String ipv4 = getWifiIpv4Address(context);
        if (ipv4 != null) return ipv4;

        ConnectivityManager cm = getConnectivityManager(context);
        if (cm == null) return null;
        Network wifiNetwork = findActiveWifiNetwork(cm);
        if (wifiNetwork == null) return null;

        try {
            LinkProperties lp = cm.getLinkProperties(wifiNetwork);
            if (lp == null) return null;
            for (LinkAddress la : lp.getLinkAddresses()) {
                InetAddress addr = la.getAddress();
                if (addr != null && !addr.isLoopbackAddress() && !addr.isLinkLocalAddress()) {
                    return WatchState.formatHostAddress(addr.getHostAddress());
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    public static boolean isOwnDeviceAddress(Context context, InetAddress candidate) {
        if (context == null || candidate == null) return false;
        if (candidate.isLoopbackAddress()) return true;

        String candidateHost = candidate.getHostAddress();
        String wifiIpv4 = getWifiIpv4Address(context);
        if (wifiIpv4 != null && wifiIpv4.equals(candidateHost)) {
            return true;
        }

        byte[] candidateBytes = candidate.getAddress();
        ConnectivityManager cm = getConnectivityManager(context);
        if (cm != null) {
            Network wifiNetwork = findActiveWifiNetwork(cm);
            if (wifiNetwork != null) {
                try {
                    LinkProperties lp = cm.getLinkProperties(wifiNetwork);
                    if (lp != null) {
                        for (LinkAddress la : lp.getLinkAddresses()) {
                            InetAddress addr = la.getAddress();
                            if (addr != null && (candidate.equals(addr) || Arrays.equals(candidateBytes, addr.getAddress()))) {
                                return true;
                            }
                        }
                    }
                } catch (Exception ignored) {
                }
            }
        }

        try {
            Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
            if (interfaces != null) {
                for (NetworkInterface nif : Collections.list(interfaces)) {
                    for (InetAddress addr : Collections.list(nif.getInetAddresses())) {
                        if (candidate.equals(addr) || Arrays.equals(candidateBytes, addr.getAddress())) {
                            return true;
                        }
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return false;
    }

    private static ConnectivityManager getConnectivityManager(Context context) {
        if (context == null) return null;
        try {
            return (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
        } catch (Exception ignored) {
            return null;
        }
    }

    public static Network getActiveWifiNetwork(Context context) {
        ConnectivityManager cm = getConnectivityManager(context);
        return cm != null ? findActiveWifiNetwork(cm) : null;
    }

    public static InetAddress getWifiGatewayIpv4(Context context) {
        ConnectivityManager cm = getConnectivityManager(context);
        if (cm == null) return null;
        Network wifiNetwork = findActiveWifiNetwork(cm);
        if (wifiNetwork == null) return null;

        try {
            LinkProperties lp = cm.getLinkProperties(wifiNetwork);
            if (lp != null) {
                InetAddress nonDefaultCandidate = null;
                for (RouteInfo route : lp.getRoutes()) {
                    if (route == null) continue;
                    InetAddress gw = route.getGateway();
                    if (gw instanceof Inet4Address && !gw.isLoopbackAddress() && !gw.isAnyLocalAddress()) {
                        if (route.isDefaultRoute()) {
                            return gw;
                        }
                        if (nonDefaultCandidate == null) {
                            nonDefaultCandidate = gw;
                        }
                    }
                }
                if (nonDefaultCandidate != null) {
                    return nonDefaultCandidate;
                }
            }
        } catch (Exception ignored) {
        }

        String fallbackHost = deriveFallbackGatewayIpv4(getWifiIpv4Address(context));
        if (fallbackHost != null) {
            try {
                return InetAddress.getByName(fallbackHost);
            } catch (Exception ignored) {
            }
        }
        return null;
    }

    static String deriveFallbackGatewayIpv4(String ownIpv4) {
        if (ownIpv4 == null) return null;
        String trimmed = ownIpv4.trim();
        int lastDot = trimmed.lastIndexOf('.');
        if (lastDot <= 0 || lastDot >= trimmed.length() - 1) return null;
        String prefix = trimmed.substring(0, lastDot + 1);
        String hostOctet = trimmed.substring(lastDot + 1);
        try {
            int host = Integer.parseInt(hostOctet);
            if (host < 1 || host > 254) return null;
            return prefix + (host == 1 ? "254" : "1");
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static Network findActiveWifiNetwork(ConnectivityManager cm) {
        try {
            Network[] networks = cm.getAllNetworks();
            if (networks == null) return null;
            for (Network network : networks) {
                NetworkCapabilities caps = cm.getNetworkCapabilities(network);
                if (isDirectWifiOrEthernet(caps)) {
                    return network;
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    static boolean isDirectWifiOrEthernet(NetworkCapabilities caps) {
        return caps != null
                && (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                    || caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))
                && !caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN);
    }

    static boolean didEnableRevert(boolean intendedEnabled, boolean actualEnabled) {
        return intendedEnabled && !actualEnabled;
    }

    public static boolean isIgnoringBatteryOptimizations(Context context) {
        if (context == null) return false;
        try {
            PowerManager pm = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
            return pm != null && pm.isIgnoringBatteryOptimizations(context.getPackageName());
        } catch (Exception ignored) {
            return false;
        }
    }

    public static boolean hasNotificationPermission(Context context) {
        if (context == null) return false;
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return true;
        }
        return context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                == PackageManager.PERMISSION_GRANTED;
    }

    public static void openAppNotificationSettings(Context context) {
        if (context == null) return;
        Intent notifIntent = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
        notifIntent.putExtra(Settings.EXTRA_APP_PACKAGE, context.getPackageName());
        if (tryStartActivity(context, notifIntent)) {
            return;
        }
        Uri packageUri = Uri.parse("package:" + context.getPackageName());
        tryStartActivity(context, new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri));
    }

    @SuppressLint("BatteryLife")
    public static void requestIgnoreBatteryOptimizations(Context context) {
        if (context == null) return;
        Uri packageUri = Uri.parse("package:" + context.getPackageName());
        if (tryStartActivity(context, new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, packageUri))) {
            return;
        }
        if (tryStartActivity(context, new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))) {
            return;
        }
        tryStartActivity(context, new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri));
    }

    public static void openWifiSettings(Context context) {
        if (context == null) return;
        if (tryStartActivity(context, new Intent(Settings.ACTION_WIFI_SETTINGS))) return;
        tryStartActivity(context, new Intent(Settings.Panel.ACTION_WIFI));
    }

    public static void openWirelessDebuggingSettings(Context context) {
        if (context == null) return;

        // Try direct Wireless Debugging fragment gateway first (Android 12+ / One UI Watch).
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            String[] candidateTiles = new String[]{
                    "com.android.settings.development.qstile.AdbWirelessDebuggingDevelopmentTile",
                    "com.android.settings.development.qstile.DevelopmentTiles$WirelessDebugging"
            };
            PackageManager pm = context.getPackageManager();
            if (pm != null) {
                for (String tileClass : candidateTiles) {
                    Intent directIntent = new Intent(TileService.ACTION_QS_TILE_PREFERENCES);
                    directIntent.setPackage("com.android.settings");
                    directIntent.putExtra(
                            Intent.EXTRA_COMPONENT_NAME,
                            new ComponentName("com.android.settings", tileClass)
                    );
                    if (directIntent.resolveActivity(pm) != null && tryStartActivity(context, directIntent)) {
                        return;
                    }
                }
            }
        }

        // Fallback: open Developer Options with Wireless Debugging highlighted if supported.
        Intent devIntent = new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS);
        devIntent.putExtra(":settings:fragment_args_key", "toggle_adb_wireless");
        Bundle bundle = new Bundle();
        bundle.putString(":settings:fragment_args_key", "toggle_adb_wireless");
        devIntent.putExtra(":settings:show_fragment_args", bundle);
        if (tryStartActivity(context, devIntent)) return;

        tryStartActivity(context, new Intent(Settings.ACTION_SETTINGS));
    }

    private static boolean tryStartActivity(Context context, Intent intent) {
        try {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(intent);
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }
}
