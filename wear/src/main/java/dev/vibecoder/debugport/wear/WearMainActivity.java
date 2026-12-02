package dev.vibecoder.debugport.wear;

import android.Manifest;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.database.ContentObserver;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.View;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import dev.vibecoder.debugport.shared.WatchState;
import dev.vibecoder.debugport.wear.databinding.ActivityWearMainBinding;

/**
 * Minimal Wear OS activity for verifying WRITE_SECURE_SETTINGS, Wi-Fi state,
 * and local Wireless Debugging toggling on real watch hardware.
 */
public class WearMainActivity extends AppCompatActivity {

    private static final long ENABLE_VERIFY_DELAY_MS = 700L;
    private static final String PREF_KEY_NOTIF_REQUESTED = "key_watch_notif_requested";
    public static final String EXTRA_REQUEST_MISSING_PERMS = "extra_request_missing_perms";

    private ActivityWearMainBinding binding;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ActivityResultLauncher<String> notificationPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), isGranted -> refreshStatus());
    private Runnable pendingVerifyRunnable;
    private WatchEndpointResolver endpointResolver;
    private String resolvedIp = null;
    private int resolvedPort = -1;

    private ContentObserver settingsObserver;
    private boolean isSettingsObserverRegistered = false;
    private boolean isWifiCallbackRegistered = false;

    private final ConnectivityManager.NetworkCallback wifiCallback =
            new ConnectivityManager.NetworkCallback() {
                @Override
                public void onAvailable(@NonNull Network network) {
                    mainHandler.post(() -> refreshStatus());
                }

                @Override
                public void onLost(@NonNull Network network) {
                    mainHandler.post(() -> refreshStatus());
                }

                @Override
                public void onCapabilitiesChanged(
                        @NonNull Network network,
                        @NonNull NetworkCapabilities networkCapabilities
                ) {
                    mainHandler.post(() -> refreshStatus());
                }
            };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityWearMainBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        // Allow rotating bezel / crown scrolling immediately on round Wear OS watches.
        binding.wearScrollView.requestFocus();

        binding.btnToggleWireless.setOnClickListener(v -> onToggleWirelessClicked());
        binding.btnRestartWireless.setOnClickListener(v -> onRestartWirelessClicked());
        binding.btnFixWatchPerms.setOnClickListener(v -> onFixWatchPermsClicked());
        binding.rowPermission.setOnClickListener(v -> {
            if (!WatchAdbHelper.hasSecureSettingsPermission(this)) {
                showBanner(getString(R.string.wear_hint_grant_cmd));
            } else {
                clearBanner();
            }
        });
        binding.rowWifi.setOnClickListener(v -> WatchAdbHelper.openWifiSettings(this));
        binding.rowKeepWifi.setOnClickListener(v -> onToggleKeepWifiClicked());
        binding.rowAutoRecover.setOnClickListener(v -> onToggleAutoRecoverClicked());
        binding.rowBatteryOpt.setOnClickListener(v -> WatchAdbHelper.requestIgnoreBatteryOptimizations(this));
        binding.rowNotifications.setOnClickListener(v -> promptNotificationPermission());
        binding.rowUsbAdb.setOnClickListener(v -> onToggleUsbAdbClicked());
        binding.btnWifiSettings.setOnClickListener(v -> WatchAdbHelper.openWifiSettings(this));
        binding.btnDevOptions.setOnClickListener(v -> WatchAdbHelper.openWirelessDebuggingSettings(this));

        endpointResolver = new WatchEndpointResolver(this, (ip, port) -> {
            resolvedIp = ip;
            resolvedPort = port;
            WatchWifiWakeManager.onEndpointResolved();
            updateEndpointRow(
                    WatchAdbHelper.isWirelessAdbEnabled(this)
                            || WatchAdbCycleHelper.isRestarting()
                            || WatchWifiWakeManager.isPendingWifiEnable(),
                    WatchAdbHelper.isWifiConnected(this),
                    WatchAdbHelper.getWifiIpAddress(this)
            );
            WatchStateSyncHelper.syncStateToPhone(this, false, null);
        });

        handleIncomingIntent(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIncomingIntent(intent);
        refreshStatus();
    }

    private void handleIncomingIntent(Intent intent) {
        if (intent == null) return;
        if (intent.getBooleanExtra(EXTRA_REQUEST_MISSING_PERMS, false)) {
            intent.removeExtra(EXTRA_REQUEST_MISSING_PERMS);
            mainHandler.post(this::onFixWatchPermsClicked);
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        registerObservers();
        syncEndpointDiscovery();
        refreshStatus();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshStatus();
    }

    @Override
    protected void onStop() {
        cancelEnableVerification();
        if (endpointResolver != null) {
            endpointResolver.stop();
        }
        unregisterObservers();
        super.onStop();
    }

    private void onToggleWirelessClicked() {
        if (!WatchAdbHelper.hasSecureSettingsPermission(this)) {
            showBanner(getString(R.string.wear_hint_grant_cmd));
            refreshStatus();
            return;
        }

        boolean currentlyActive = WatchAdbHelper.isWirelessAdbEnabled(this)
                || WatchAdbCycleHelper.isRestarting()
                || WatchWifiWakeManager.isPendingWifiEnable();
        boolean targetState = !currentlyActive;
        cancelEnableVerification();
        WatchAdbCycleHelper.cancelRestart();
        WatchWifiWakeManager.cancelPendingWifiEnable();
        clearBanner();
        if (!targetState) {
            WatchEndpointResolver.stopActiveProbe();
            WatchEndpointResolver.clearCache();
            resolvedPort = -1;
            WatchWifiWakeManager.onExplicitDisable(this);
            WatchWifiWakeService.syncServiceState(this);
            WatchAutoDisableManager.cancelTimeout(this);
        } else if (!WatchAdbHelper.isWifiConnected(this) && WatchWifiWakeManager.isKeepWifiAwakeEnabled(this)) {
            requestNotificationPermissionIfNeeded();
            WatchWifiWakeManager.beginPendingWifiEnable(this, null, () -> runOnUiThread(() -> refreshStatus(true)));
            syncEndpointDiscovery();
            refreshStatus(true);
            return;
        }

        try {
            WatchAdbHelper.setWirelessAdbEnabled(this, targetState);
        } catch (SecurityException e) {
            showBanner(getString(R.string.wear_hint_grant_cmd));
            refreshStatus();
            return;
        } catch (Exception e) {
            showBanner(getString(R.string.wear_hint_toggle_error, e.getMessage()));
            refreshStatus();
            return;
        }

        if (targetState) {
            if (WatchWifiWakeManager.isKeepWifiAwakeEnabled(this)) {
                requestNotificationPermissionIfNeeded();
            }
            WatchWifiWakeManager.resetProbeRecoveryCounter();
            WatchWifiWakeManager.onWirelessAdbIntendedOn(this);
            WatchWifiWakeService.syncServiceState(this);
            WatchAutoDisableManager.updateAutoDisableState(this, true);
        }
        syncEndpointDiscovery();
        refreshStatus();

        if (targetState) {
            if (WatchAdbHelper.isWifiConnected(this)) {
                WatchWifiWakeManager.probeAndRecoverIfNeeded(this, null);
            }
            pendingVerifyRunnable = () -> {
                boolean reverted = WatchAdbHelper.didEnableRevert(
                        true,
                        WatchAdbHelper.isWirelessAdbEnabled(this)
                );
                if (reverted) {
                    showBanner(getString(R.string.wear_hint_reverted));
                    WatchWifiWakeManager.onExplicitDisable(this);
                    WatchWifiWakeService.syncServiceState(this);
                    WatchAutoDisableManager.cancelTimeout(this);
                }
                refreshStatus(!reverted);
                if (reverted) {
                    WatchStateSyncHelper.syncStateToPhone(this, true, null);
                }
            };
            mainHandler.postDelayed(pendingVerifyRunnable, ENABLE_VERIFY_DELAY_MS);
        }
    }

    private void onRestartWirelessClicked() {
        if (!WatchAdbHelper.hasSecureSettingsPermission(this)) {
            showBanner(getString(R.string.wear_hint_grant_cmd));
            refreshStatus();
            return;
        }
        cancelEnableVerification();
        clearBanner();
        resolvedPort = -1;
        WatchWifiWakeManager.resetProbeRecoveryCounter();
        WatchAdbCycleHelper.restartWirelessAdb(this, null, () -> refreshStatus(false));
        refreshStatus(false);
    }

    private void onFixWatchPermsClicked() {
        if (!WatchAdbHelper.isIgnoringBatteryOptimizations(this)) {
            WatchAdbHelper.requestIgnoreBatteryOptimizations(this);
            return;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && !WatchAdbHelper.hasNotificationPermission(this)) {
            promptNotificationPermission();
        }
    }

    private void promptNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (!WatchAdbHelper.hasNotificationPermission(this)) {
                boolean alreadyRequested = getSharedPreferences("debugport_watch_prefs", Context.MODE_PRIVATE)
                        .getBoolean(PREF_KEY_NOTIF_REQUESTED, false);
                if (!alreadyRequested || shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)) {
                    getSharedPreferences("debugport_watch_prefs", Context.MODE_PRIVATE)
                            .edit()
                            .putBoolean(PREF_KEY_NOTIF_REQUESTED, true)
                            .apply();
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS);
                } else {
                    WatchAdbHelper.openAppNotificationSettings(this);
                }
            } else {
                WatchAdbHelper.openAppNotificationSettings(this);
            }
        }
    }

    private void onToggleKeepWifiClicked() {
        boolean nextKeepWifi = !WatchWifiWakeManager.isKeepWifiAwakeEnabled(this);
        boolean autoRecover = WatchWifiWakeManager.isAutoRecoverAdbEnabled(this);
        if (nextKeepWifi) {
            requestNotificationPermissionIfNeeded();
        }
        WatchWifiWakeManager.setConfig(this, nextKeepWifi, autoRecover);
        refreshStatus();
    }

    private void onToggleAutoRecoverClicked() {
        boolean keepWifi = WatchWifiWakeManager.isKeepWifiAwakeEnabled(this);
        boolean nextAutoRecover = !WatchWifiWakeManager.isAutoRecoverAdbEnabled(this);
        WatchWifiWakeManager.setConfig(this, keepWifi, nextAutoRecover);
        refreshStatus();
    }

    private void requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                boolean alreadyRequested = getSharedPreferences("debugport_watch_prefs", Context.MODE_PRIVATE)
                        .getBoolean(PREF_KEY_NOTIF_REQUESTED, false);
                if (!alreadyRequested || shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)) {
                    getSharedPreferences("debugport_watch_prefs", Context.MODE_PRIVATE)
                            .edit()
                            .putBoolean(PREF_KEY_NOTIF_REQUESTED, true)
                            .apply();
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS);
                }
            }
        }
    }

    private void onToggleUsbAdbClicked() {
        if (!WatchAdbHelper.hasSecureSettingsPermission(this)) {
            showBanner(getString(R.string.wear_hint_grant_cmd));
            return;
        }
        boolean targetState = !WatchAdbHelper.isUsbAdbEnabled(this);
        try {
            WatchAdbHelper.setUsbAdbEnabled(this, targetState);
        } catch (SecurityException e) {
            showBanner(getString(R.string.wear_hint_grant_cmd));
        }
        refreshStatus();
    }

    private void cancelEnableVerification() {
        if (pendingVerifyRunnable != null) {
            mainHandler.removeCallbacks(pendingVerifyRunnable);
            pendingVerifyRunnable = null;
        }
    }

    private void showBanner(String message) {
        binding.txtDiagnosticBanner.setText(message);
        binding.txtDiagnosticBanner.setVisibility(View.VISIBLE);
    }

    private void clearBanner() {
        binding.txtDiagnosticBanner.setText("");
        binding.txtDiagnosticBanner.setVisibility(View.GONE);
    }

    private void refreshStatus() {
        refreshStatus(true);
    }

    private void syncEndpointDiscovery() {
        if (endpointResolver == null) return;
        if (WatchAdbHelper.isWirelessAdbEnabled(this) && WatchAdbHelper.isWifiConnected(this)) {
            String currentIp = WatchAdbHelper.getWifiIpAddress(this);
            resolvedIp = currentIp;
            int cachedPort = WatchEndpointResolver.getCachedPort();
            resolvedPort = (cachedPort > 0 && currentIp != null && currentIp.equals(WatchEndpointResolver.getCachedIp()))
                    ? cachedPort
                    : -1;
            endpointResolver.start();
        } else {
            endpointResolver.stop();
            WatchEndpointResolver.clearCache();
            resolvedIp = WatchAdbHelper.getWifiIpAddress(this);
            resolvedPort = -1;
        }
    }

    private void refreshStatus(boolean syncToPhone) {
        boolean hasPermission = WatchAdbHelper.hasSecureSettingsPermission(this);
        boolean restarting = WatchAdbCycleHelper.isRestarting();
        boolean pendingWifiEnable = WatchWifiWakeManager.isPendingWifiEnable();
        boolean wirelessEnabled = WatchAdbHelper.isWirelessAdbEnabled(this) || restarting || pendingWifiEnable;
        boolean usbAdbEnabled = WatchAdbHelper.isUsbAdbEnabled(this);
        boolean wifiConnected = WatchAdbHelper.isWifiConnected(this);
        String wifiIp = wifiConnected ? WatchAdbHelper.getWifiIpAddress(this) : null;
        boolean keepWifiAwake = WatchWifiWakeManager.isKeepWifiAwakeEnabled(this);
        boolean autoRecoverAdb = WatchWifiWakeManager.isAutoRecoverAdbEnabled(this);
        boolean ignoringBatteryOpt = WatchAdbHelper.isIgnoringBatteryOptimizations(this);
        boolean hasNotifPerm = WatchAdbHelper.hasNotificationPermission(this);

        if (ignoringBatteryOpt && hasNotifPerm) {
            try {
                NotificationManager nm = getSystemService(NotificationManager.class);
                if (nm != null) {
                    nm.cancel(WatchDataLayerListenerService.NOTIFICATION_ID_SETUP);
                }
            } catch (Exception ignored) {
            }
        }

        if (wirelessEnabled && !restarting && !pendingWifiEnable) {
            WatchWifiWakeManager.onWirelessAdbIntendedOn(this);
            WatchWifiWakeService.syncServiceState(this);
        }

        syncEndpointDiscovery();
        updateToggleButton(hasPermission, wirelessEnabled);
        updateEndpointRow(wirelessEnabled, wifiConnected, wifiIp);
        binding.btnRestartWireless.setVisibility(wirelessEnabled && hasPermission ? View.VISIBLE : View.GONE);
        binding.btnRestartWireless.setEnabled(!restarting && !pendingWifiEnable);
        updateFixPermsButton(ignoringBatteryOpt, hasNotifPerm);
        updatePermissionRow(hasPermission);
        updateWifiRow(wifiConnected, wifiIp);
        updateKeepWifiRows(keepWifiAwake, autoRecoverAdb);
        updateBatteryOptRow(ignoringBatteryOpt);
        updateNotificationsRow(hasNotifPerm);
        updateUsbAdbRow(usbAdbEnabled);
        if (syncToPhone) {
            WatchStateSyncHelper.syncStateToPhone(this, false, null);
        }
    }

    private void updateFixPermsButton(boolean ignoringBatteryOpt, boolean hasNotifPerm) {
        if (!ignoringBatteryOpt) {
            binding.btnFixWatchPerms.setText(R.string.wear_btn_fix_battery);
            binding.btnFixWatchPerms.setVisibility(View.VISIBLE);
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasNotifPerm) {
            binding.btnFixWatchPerms.setText(R.string.wear_btn_fix_notifications);
            binding.btnFixWatchPerms.setVisibility(View.VISIBLE);
        } else {
            binding.btnFixWatchPerms.setVisibility(View.GONE);
        }
    }

    private void updateNotificationsRow(boolean hasNotifPerm) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            binding.rowNotifications.setVisibility(View.GONE);
            return;
        }
        binding.rowNotifications.setVisibility(View.VISIBLE);
        binding.txtNotificationsStatus.setText(
                hasNotifPerm ? R.string.wear_notif_allowed : R.string.wear_notif_blocked
        );
        binding.txtNotificationsStatus.setTextColor(ContextCompat.getColor(
                this,
                hasNotifPerm ? R.color.status_ok : R.color.status_warn
        ));
    }

    private void updateKeepWifiRows(boolean keepWifiAwake, boolean autoRecoverAdb) {
        binding.txtKeepWifiStatus.setText(keepWifiAwake ? R.string.wear_state_on : R.string.wear_state_off);
        binding.txtKeepWifiStatus.setTextColor(ContextCompat.getColor(
                this,
                keepWifiAwake ? R.color.status_ok : R.color.status_off
        ));

        binding.rowAutoRecover.setVisibility(keepWifiAwake ? View.VISIBLE : View.GONE);
        binding.txtAutoRecoverStatus.setText(autoRecoverAdb ? R.string.wear_state_on : R.string.wear_state_off);
        binding.txtAutoRecoverStatus.setTextColor(ContextCompat.getColor(
                this,
                autoRecoverAdb ? R.color.status_ok : R.color.status_off
        ));
    }

    private void updateBatteryOptRow(boolean ignoringBatteryOpt) {
        binding.txtBatteryOptStatus.setText(
                ignoringBatteryOpt ? R.string.wear_battery_unrestricted : R.string.wear_battery_restricted
        );
        binding.txtBatteryOptStatus.setTextColor(ContextCompat.getColor(
                this,
                ignoringBatteryOpt ? R.color.status_ok : R.color.status_warn
        ));
    }

    private void updateEndpointRow(boolean wirelessEnabled, boolean wifiConnected, String currentIp) {
        if (!wirelessEnabled) {
            binding.txtEndpoint.setVisibility(View.GONE);
            return;
        }
        binding.txtEndpoint.setVisibility(View.VISIBLE);
        String ip = currentIp != null ? currentIp : resolvedIp;
        if (!wifiConnected || ip == null || ip.trim().isEmpty()) {
            binding.txtEndpoint.setText(WatchWifiWakeManager.isPendingWifiEnable()
                    ? R.string.wear_endpoint_waking_wifi
                    : R.string.wear_endpoint_waiting_ip);
            return;
        }
        String formattedIp = WatchState.formatHostAddress(ip);
        if (resolvedPort > 0) {
            binding.txtEndpoint.setText(formattedIp + ":" + resolvedPort);
        } else {
            binding.txtEndpoint.setText(getString(R.string.wear_endpoint_resolving, formattedIp));
        }
    }

    private void updateToggleButton(boolean hasPermission, boolean wirelessEnabled) {
        if (!hasPermission) {
            binding.btnToggleWireless.setText(R.string.wear_toggle_setup);
            applyButtonColors(R.color.status_warn_container, R.color.status_warn);
        } else if (wirelessEnabled) {
            binding.btnToggleWireless.setText(R.string.wear_toggle_on);
            applyButtonColors(R.color.wireless_accent_container, R.color.on_wireless_accent_container);
        } else {
            binding.btnToggleWireless.setText(R.string.wear_toggle_off);
            applyButtonColors(R.color.wear_surface, R.color.wear_text_primary);
        }
    }

    private void applyButtonColors(int bgColorRes, int fgColorRes) {
        int bgColor = ContextCompat.getColor(this, bgColorRes);
        int fgColor = ContextCompat.getColor(this, fgColorRes);
        binding.btnToggleWireless.setBackgroundTintList(ColorStateList.valueOf(bgColor));
        binding.btnToggleWireless.setTextColor(fgColor);
        binding.btnToggleWireless.setIconTint(ColorStateList.valueOf(fgColor));
    }

    private void updatePermissionRow(boolean hasPermission) {
        if (hasPermission) {
            binding.txtPermissionStatus.setText(R.string.wear_perm_granted);
            binding.txtPermissionStatus.setTextColor(ContextCompat.getColor(this, R.color.status_ok));
        } else {
            binding.txtPermissionStatus.setText(R.string.wear_perm_missing);
            binding.txtPermissionStatus.setTextColor(ContextCompat.getColor(this, R.color.status_warn));
        }
    }

    private void updateWifiRow(boolean wifiConnected, String wifiIp) {
        if (wifiConnected) {
            String text = (wifiIp != null && !wifiIp.isEmpty())
                    ? getString(R.string.wear_wifi_connected_ip, wifiIp)
                    : getString(R.string.wear_wifi_connected);
            binding.txtWifiStatus.setText(text);
            binding.txtWifiStatus.setTextColor(ContextCompat.getColor(this, R.color.status_ok));
        } else {
            binding.txtWifiStatus.setText(R.string.wear_wifi_disconnected);
            binding.txtWifiStatus.setTextColor(ContextCompat.getColor(this, R.color.status_warn));
        }
    }

    private void updateUsbAdbRow(boolean usbAdbEnabled) {
        binding.txtUsbAdbStatus.setText(usbAdbEnabled ? R.string.wear_state_on : R.string.wear_state_off);
        binding.txtUsbAdbStatus.setTextColor(ContextCompat.getColor(
                this,
                usbAdbEnabled ? R.color.status_ok : R.color.status_off
        ));
    }

    private void registerObservers() {
        if (!isSettingsObserverRegistered) {
            if (settingsObserver == null) {
                settingsObserver = new ContentObserver(mainHandler) {
                    @Override
                    public void onChange(boolean selfChange, Uri uri) {
                        refreshStatus();
                    }
                };
            }
            try {
                getContentResolver().registerContentObserver(
                        Settings.Global.getUriFor(WatchAdbHelper.SETTING_ADB_WIFI_ENABLED),
                        false,
                        settingsObserver
                );
                getContentResolver().registerContentObserver(
                        Settings.Global.getUriFor(Settings.Global.ADB_ENABLED),
                        false,
                        settingsObserver
                );
                isSettingsObserverRegistered = true;
            } catch (Exception ignored) {
            }
        }

        if (!isWifiCallbackRegistered) {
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
    }

    private void unregisterObservers() {
        if (isSettingsObserverRegistered && settingsObserver != null) {
            try {
                getContentResolver().unregisterContentObserver(settingsObserver);
            } catch (Exception ignored) {
            }
            isSettingsObserverRegistered = false;
        }
        if (isWifiCallbackRegistered) {
            try {
                ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
                if (cm != null) {
                    cm.unregisterNetworkCallback(wifiCallback);
                }
            } catch (Exception ignored) {
            }
            isWifiCallbackRegistered = false;
        }
    }
}
