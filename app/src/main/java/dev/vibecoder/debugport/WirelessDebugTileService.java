package dev.vibecoder.debugport;

import android.annotation.SuppressLint;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.database.ContentObserver;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;
import android.util.Log;

import androidx.annotation.NonNull;

public class WirelessDebugTileService extends TileService {

    private static final String TAG = "WirelessDebugTileSvc";
    private static final int REQ_CODE_WIFI_TILE_PANEL = 210;
    private static final int REQ_CODE_WIFI_TILE_PERM = 211;
    private static final int REQ_CODE_WIFI_TILE_TRUST = 212;
    private static final int REQ_CODE_WIFI_TILE_OPEN = 213;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private ContentObserver wirelessAdbObserver;
    private boolean isWirelessAdbObserverRegistered = false;
    private boolean isWifiCallbackRegistered = false;
    private boolean isListening = false;

    private final ConnectivityManager.NetworkCallback wifiCallback = new ConnectivityManager.NetworkCallback() {
        @Override
        public void onAvailable(@NonNull Network network) {
            mainHandler.post(() -> updateTileState());
        }

        @Override
        public void onLost(@NonNull Network network) {
            mainHandler.post(() -> updateTileState());
        }

        @Override
        public void onCapabilitiesChanged(@NonNull Network network, @NonNull NetworkCapabilities networkCapabilities) {
            mainHandler.post(() -> updateTileState());
        }
    };

    @Override
    public void onStartListening() {
        super.onStartListening();
        isListening = true;
        WirelessAutoDisableManager.registerListeningTile(this);
        updateTileState();
        WirelessAutoDisableManager.updateAutoDisableState(this, false);

        if (AdbSettingsHelper.isWirelessAdbSupported() && !isWirelessAdbObserverRegistered) {
            if (wirelessAdbObserver == null) {
                wirelessAdbObserver = new ContentObserver(mainHandler) {
                    @Override
                    public void onChange(boolean selfChange, Uri uri) {
                        if (!AdbSettingsHelper.isWirelessAdbEnabled(WirelessDebugTileService.this)) {
                            WirelessEndpointResolver.clearCache();
                        }
                        updateTileState();
                        WirelessAutoDisableManager.updateAutoDisableState(WirelessDebugTileService.this, false);
                    }
                };
            }
            try {
                getContentResolver().registerContentObserver(
                        Settings.Global.getUriFor(AdbSettingsHelper.SETTING_ADB_WIFI_ENABLED),
                        false,
                        wirelessAdbObserver
                );
                isWirelessAdbObserverRegistered = true;
            } catch (Exception ignored) {
            }
        }

        registerWifiCallback();
    }

    @Override
    public void onStopListening() {
        super.onStopListening();
        isListening = false;
        mainHandler.removeCallbacksAndMessages(null);
        WirelessAutoDisableManager.unregisterListeningTile(this);
        if (isWirelessAdbObserverRegistered && wirelessAdbObserver != null) {
            try {
                getContentResolver().unregisterContentObserver(wirelessAdbObserver);
            } catch (Exception ignored) {
            }
            isWirelessAdbObserverRegistered = false;
        }
        unregisterWifiCallback();
    }

    @Override
    public void onDestroy() {
        onStopListening();
        wirelessAdbObserver = null;
        super.onDestroy();
    }

    boolean isTileListening() {
        return isListening;
    }

    void refreshTileState() {
        updateTileState();
    }

    void onEnableRevertedByOs() {
        updateTileState();
        openMainActivity(false, true);
    }

    private void registerWifiCallback() {
        if (isWifiCallbackRegistered || !AdbSettingsHelper.isWirelessAdbSupported()) return;
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm != null) {
                NetworkRequest request = new NetworkRequest.Builder()
                        .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                        .addTransportType(NetworkCapabilities.TRANSPORT_ETHERNET)
                        .build();
                cm.registerNetworkCallback(request, wifiCallback);
                isWifiCallbackRegistered = true;
            }
        } catch (Exception ignored) {
        }
    }

    private void unregisterWifiCallback() {
        if (!isWifiCallbackRegistered) return;
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm != null) {
                cm.unregisterNetworkCallback(wifiCallback);
            }
        } catch (Exception ignored) {
        }
        isWifiCallbackRegistered = false;
    }

    @Override
    public void onClick() {
        super.onClick();

        if (!AdbSettingsHelper.isWirelessAdbSupported()) {
            updateTileState();
            return;
        }

        if (!AdbSettingsHelper.hasSecureSettingsPermission(this)) {
            openMainActivity(true, false);
            updateTileState();
            return;
        }

        if (isLocked()) {
            unlockAndRun(this::performToggle);
            return;
        }

        performToggle();
    }

    private void performToggle() {
        boolean isWirelessOn = AdbSettingsHelper.isWirelessAdbEnabled(this);

        if (!isWirelessOn && !AdbSettingsHelper.isWifiConnected(this)) {
            openWifiPanelAndCollapse();
            updateTileState();
            return;
        }

        boolean targetState = !isWirelessOn;
        WirelessAutoDisableManager.cancelEnableVerification();
        WirelessAdbCycleHelper.cancelRestart();

        try {
            AdbSettingsHelper.setWirelessAdbEnabled(this, targetState);
            if (targetState) {
                WirelessKeepAliveManager.onWirelessAdbIntendedOn(this);
            } else {
                WirelessEndpointResolver.clearCache();
                WirelessKeepAliveManager.onExplicitDisable(this);
            }
            WirelessAutoDisableManager.updateAutoDisableState(this, targetState);
            WirelessKeepAliveService.syncServiceState(this);
            if (targetState) {
                WirelessKeepAliveManager.probeAndRecoverIfNeeded(this);
            }
        } catch (SecurityException e) {
            Log.e(TAG, "SecurityException while toggling Wireless ADB", e);
            openMainActivity(true, false);
            return;
        }

        updateTileState();

        // If enabling on an untrusted Wi-Fi SSID, AOSP may immediately revert adb_wifi_enabled back to 0.
        if (targetState) {
            WirelessAutoDisableManager.scheduleEnableVerification(this, true);
        }
    }

    private void openWifiPanelAndCollapse() {
        Intent wifiIntent = new Intent(Settings.Panel.ACTION_WIFI);
        android.content.pm.PackageManager pm = getPackageManager();
        if (pm == null || wifiIntent.resolveActivity(pm) == null) {
            wifiIntent = new Intent(Settings.ACTION_WIFI_SETTINGS);
        }
        wifiIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (!collapseAndStart(wifiIntent, REQ_CODE_WIFI_TILE_PANEL)) {
            WirelessAutoDisableManager.showWifiRequiredNotification(this);
        }
    }

    private void openMainActivity(boolean showPermissionModal, boolean showWifiTrustPrompt) {
        Intent intent = new Intent(this, MainActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        intent.putExtra("FOCUS_SECTION", "wireless");
        int requestCode = REQ_CODE_WIFI_TILE_OPEN;
        if (showPermissionModal) {
            intent.putExtra("SHOW_PERMISSION_MODAL", true);
            requestCode = REQ_CODE_WIFI_TILE_PERM;
        } else if (showWifiTrustPrompt) {
            intent.putExtra("SHOW_WIFI_TRUST_PROMPT", true);
            requestCode = REQ_CODE_WIFI_TILE_TRUST;
        }
        if (!collapseAndStart(intent, requestCode)) {
            if (showPermissionModal) {
                WirelessAutoDisableManager.showPermissionMissingNotification(this);
            } else if (showWifiTrustPrompt) {
                WirelessAutoDisableManager.showUntrustedWifiNotification(this);
            }
        }
    }

    private boolean collapseAndStart(Intent intent, int requestCode) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                PendingIntent pendingIntent = PendingIntent.getActivity(
                        this,
                        requestCode,
                        intent,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
                );
                startActivityAndCollapse(pendingIntent);
            } else {
                startActivityAndCollapseLegacy(intent);
            }
            return true;
        } catch (Exception e) {
            Log.e(TAG, "Failed to startActivityAndCollapse", e);
            return false;
        }
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    @SuppressWarnings("deprecation")
    private void startActivityAndCollapseLegacy(Intent intent) {
        startActivityAndCollapse(intent);
    }

    private void updateTileState() {
        Tile tile = getQsTile();
        if (tile == null) return;

        tile.setLabel(getString(R.string.wireless_tile_label));

        if (!AdbSettingsHelper.isWirelessAdbSupported()) {
            tile.setState(Tile.STATE_UNAVAILABLE);
            tile.setSubtitle("Android 11+");
            tile.updateTile();
            return;
        }

        if (!AdbSettingsHelper.hasSecureSettingsPermission(this)) {
            tile.setState(Tile.STATE_UNAVAILABLE);
            tile.setSubtitle("Setup required");
            tile.updateTile();
            return;
        }

        boolean isWirelessOn = AdbSettingsHelper.isWirelessAdbEnabled(this);
        if (isWirelessOn) {
            tile.setState(Tile.STATE_ACTIVE);
            // Intentionally keep subtitle clean (no port number on QS tile)
            tile.setSubtitle(null);
        } else {
            tile.setState(Tile.STATE_INACTIVE);
            tile.setSubtitle(AdbSettingsHelper.isWifiConnected(this) ? null : "No Wi-Fi");
        }

        tile.updateTile();
    }
}
