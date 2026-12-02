package dev.vibecoder.debugport;

import android.Manifest;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.service.quicksettings.TileService;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.Arrays;
import java.util.Collections;
import java.util.Enumeration;

public final class AdbSettingsHelper {

    public static final String SETTING_ADB_WIFI_ENABLED = "adb_wifi_enabled";
    public static final String SETTING_ADB_ALLOWED_CONNECTION_TIME = "adb_allowed_connection_time";
    private static final long DEFAULT_ADB_AUTH_TIMEOUT_MS = 604_800_000L;

    private AdbSettingsHelper() {
    }

    public static boolean hasSecureSettingsPermission(Context context) {
        if (context == null) return false;
        return context.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS)
                == PackageManager.PERMISSION_GRANTED;
    }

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
        if (enabled) {
            AutoDisableManager.cancelNotification(context);
        }
        requestUsbTileUpdate(context);
    }

    public static void requestUsbTileUpdate(Context context) {
        if (context == null) return;
        try {
            TileService.requestListeningState(
                    context,
                    new ComponentName(context, UsbDebugTileService.class)
            );
        } catch (Exception ignored) {
        }
    }

    public static boolean isWirelessAdbSupported() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.R;
    }

    public static boolean isWirelessAdbEnabled(Context context) {
        if (context == null || !isWirelessAdbSupported()) return false;
        return Settings.Global.getInt(
                context.getContentResolver(),
                SETTING_ADB_WIFI_ENABLED,
                0
        ) == 1;
    }

    public static void setWirelessAdbEnabled(Context context, boolean enabled) throws SecurityException {
        if (context == null || !isWirelessAdbSupported()) return;
        if (enabled) {
            ensureAdbAuthTimeoutDisabled(context);
        }
        Settings.Global.putInt(
                context.getContentResolver(),
                SETTING_ADB_WIFI_ENABLED,
                enabled ? 1 : 0
        );
        if (enabled) {
            WirelessAutoDisableManager.cancelNotification(context);
        }
        requestWirelessTileUpdate(context);
    }

    public static void requestWirelessTileUpdate(Context context) {
        if (context == null) return;
        try {
            TileService.requestListeningState(
                    context,
                    new ComponentName(context, WirelessDebugTileService.class)
            );
        } catch (Exception ignored) {
        }
    }

    /**
     * Checks all active networks for TRANSPORT_WIFI or TRANSPORT_ETHERNET (excluding VPN tunnels) so local-only developer routers
     * or Ethernet docks without upstream internet are still properly recognized even when mobile data is active.
     */
    public static boolean isWifiConnected(Context context) {
        if (context == null) return false;
        try {
            ConnectivityManager cm = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return false;
            Network[] networks = cm.getAllNetworks();
            if (networks != null) {
                for (Network network : networks) {
                    NetworkCapabilities caps = cm.getNetworkCapabilities(network);
                    if (caps != null
                            && (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                                || caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))
                            && !caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) {
                        return true;
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return false;
    }

    public static String getWifiIpv4Address(Context context) {
        if (context == null) return null;
        try {
            ConnectivityManager cm = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return null;
            Network[] networks = cm.getAllNetworks();
            if (networks != null) {
                for (Network network : networks) {
                    NetworkCapabilities caps = cm.getNetworkCapabilities(network);
                    if (caps != null
                            && (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                                || caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))
                            && !caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) {
                        LinkProperties lp = cm.getLinkProperties(network);
                        if (lp != null) {
                            for (LinkAddress la : lp.getLinkAddresses()) {
                                InetAddress addr = la.getAddress();
                                if (addr instanceof Inet4Address && !addr.isLoopbackAddress()) {
                                    return addr.getHostAddress();
                                }
                            }
                        }
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    /**
     * Resolves the device's active Wi-Fi IP address, preferring IPv4 and falling back to
     * global IPv6 on IPv6-only developer networks (NAT64/DNS64).
     */
    public static String getWifiIpAddress(Context context) {
        if (context == null) return null;
        String ipv4 = getWifiIpv4Address(context);
        if (ipv4 != null) {
            return ipv4;
        }
        try {
            ConnectivityManager cm = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return null;
            Network[] networks = cm.getAllNetworks();
            if (networks != null) {
                for (Network network : networks) {
                    NetworkCapabilities caps = cm.getNetworkCapabilities(network);
                    if (caps != null
                            && (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                                || caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))
                            && !caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) {
                        LinkProperties lp = cm.getLinkProperties(network);
                        if (lp != null) {
                            for (LinkAddress la : lp.getLinkAddresses()) {
                                InetAddress addr = la.getAddress();
                                if (addr != null && !addr.isLoopbackAddress() && !addr.isLinkLocalAddress()) {
                                    return AutoLockUtils.formatHostAddress(addr.getHostAddress());
                                }
                            }
                        }
                    }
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

        try {
            ConnectivityManager cm = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm != null) {
                for (Network network : cm.getAllNetworks()) {
                    NetworkCapabilities caps = cm.getNetworkCapabilities(network);
                    if (caps != null && (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                            || caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))) {
                        LinkProperties lp = cm.getLinkProperties(network);
                        if (lp != null) {
                            for (LinkAddress la : lp.getLinkAddresses()) {
                                InetAddress addr = la.getAddress();
                                if (addr != null && (candidate.equals(addr) || Arrays.equals(candidateBytes, addr.getAddress()))) {
                                    return true;
                                }
                            }
                        }
                    }
                }
            }
        } catch (Exception ignored) {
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

    public static void openWirelessDebuggingSettings(Context context) {
        if (context == null) return;
        // 1. Direct jump into WirelessDebuggingFragment via Android 12+ QS_TILE_PREFERENCES gateway.
        // Samsung One UI uses AdbWirelessDebuggingDevelopmentTile; Pixel/AOSP uses DevelopmentTiles$WirelessDebugging.
        String[] candidateTiles = new String[]{
                "com.android.settings.development.qstile.AdbWirelessDebuggingDevelopmentTile",
                "com.android.settings.development.qstile.DevelopmentTiles$WirelessDebugging"
        };

        PackageManager pm = context.getPackageManager();
        if (pm != null) {
            for (String tileClass : candidateTiles) {
                ComponentName tileCn = new ComponentName("com.android.settings", tileClass);
                try {
                    pm.getServiceInfo(tileCn, PackageManager.MATCH_DISABLED_COMPONENTS);
                    Intent directIntent = new Intent(TileService.ACTION_QS_TILE_PREFERENCES);
                    directIntent.setPackage("com.android.settings");
                    directIntent.putExtra(Intent.EXTRA_COMPONENT_NAME, tileCn);
                    directIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    context.startActivity(directIntent);
                    return;
                } catch (Exception ignored) {
                }
            }
        }

        // 2. Fallback (Android 11 or custom OEM Settings): highlight row inside Developer Options
        try {
            Intent intent = new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            intent.putExtra(":settings:fragment_args_key", "toggle_adb_wireless");
            Bundle bundle = new Bundle();
            bundle.putString(":settings:fragment_args_key", "toggle_adb_wireless");
            intent.putExtra(":settings:show_fragment_args", bundle);
            context.startActivity(intent);
            return;
        } catch (Exception ignored) {
        }

        try {
            Intent fallback = new Intent(Settings.ACTION_SETTINGS);
            fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(fallback);
        } catch (Exception ignored) {
        }
    }

    public static void openWifiSettings(Context context) {
        if (context == null) return;
        try {
            Intent panelIntent = new Intent(Settings.Panel.ACTION_WIFI);
            panelIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(panelIntent);
            return;
        } catch (Exception ignored) {
        }
        try {
            Intent wifiIntent = new Intent(Settings.ACTION_WIFI_SETTINGS);
            wifiIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(wifiIntent);
        } catch (Exception ignored) {
        }
    }
}
