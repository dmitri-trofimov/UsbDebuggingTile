package dev.vibecoder.debugport.wear;

import android.content.Context;
import android.content.res.ColorStateList;
import android.database.ContentObserver;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.View;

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

    private ActivityWearMainBinding binding;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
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
        binding.rowWifi.setOnClickListener(v -> WatchAdbHelper.openWifiSettings(this));
        binding.rowUsbAdb.setOnClickListener(v -> onToggleUsbAdbClicked());
        binding.btnWifiSettings.setOnClickListener(v -> WatchAdbHelper.openWifiSettings(this));
        binding.btnDevOptions.setOnClickListener(v -> WatchAdbHelper.openWirelessDebuggingSettings(this));

        endpointResolver = new WatchEndpointResolver(this, (ip, port) -> {
            resolvedIp = ip;
            resolvedPort = port;
            updateEndpointRow(
                    WatchAdbHelper.isWirelessAdbEnabled(this),
                    WatchAdbHelper.isWifiConnected(this),
                    WatchAdbHelper.getWifiIpAddress(this)
            );
            WatchStateSyncHelper.syncStateToPhone(this, false, null);
        });
    }

    @Override
    protected void onStart() {
        super.onStart();
        registerObservers();
        syncEndpointDiscovery();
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

        boolean targetState = !WatchAdbHelper.isWirelessAdbEnabled(this);
        cancelEnableVerification();
        clearBanner();
        if (!targetState) {
            WatchEndpointResolver.clearCache();
            resolvedPort = -1;
            WatchWifiWakeManager.release(this);
            WatchAutoDisableManager.cancelTimeout(this);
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
            WatchWifiWakeManager.acquire(this);
            WatchAutoDisableManager.updateAutoDisableState(this, true);
        }
        syncEndpointDiscovery();
        refreshStatus();

        if (targetState) {
            pendingVerifyRunnable = () -> {
                boolean reverted = WatchAdbHelper.didEnableRevert(
                        true,
                        WatchAdbHelper.isWirelessAdbEnabled(this)
                );
                if (reverted) {
                    showBanner(getString(R.string.wear_hint_reverted));
                    WatchWifiWakeManager.release(this);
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
        boolean wirelessEnabled = WatchAdbHelper.isWirelessAdbEnabled(this);
        boolean usbAdbEnabled = WatchAdbHelper.isUsbAdbEnabled(this);
        boolean wifiConnected = WatchAdbHelper.isWifiConnected(this);
        String wifiIp = wifiConnected ? WatchAdbHelper.getWifiIpAddress(this) : null;

        syncEndpointDiscovery();
        updateToggleButton(hasPermission, wirelessEnabled);
        updateEndpointRow(wirelessEnabled, wifiConnected, wifiIp);
        updatePermissionRow(hasPermission);
        updateWifiRow(wifiConnected, wifiIp);
        updateUsbAdbRow(usbAdbEnabled);
        if (syncToPhone) {
            WatchStateSyncHelper.syncStateToPhone(this, false, null);
        }
    }

    private void updateEndpointRow(boolean wirelessEnabled, boolean wifiConnected, String currentIp) {
        if (!wirelessEnabled) {
            binding.txtEndpoint.setVisibility(View.GONE);
            return;
        }
        binding.txtEndpoint.setVisibility(View.VISIBLE);
        String ip = currentIp != null ? currentIp : resolvedIp;
        if (!wifiConnected || ip == null || ip.trim().isEmpty()) {
            binding.txtEndpoint.setText(R.string.wear_endpoint_waiting_ip);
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
