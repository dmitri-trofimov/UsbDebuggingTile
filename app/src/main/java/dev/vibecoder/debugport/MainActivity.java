package dev.vibecoder.debugport;

import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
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
import android.os.SystemClock;
import android.provider.Settings;
import android.service.quicksettings.TileService;
import android.view.View;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.core.widget.NestedScrollView;
import androidx.lifecycle.Lifecycle;

import com.android.billingclient.api.ProductDetails;
import com.android.billingclient.api.Purchase;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.color.DynamicColors;
import com.google.android.material.snackbar.Snackbar;

import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import dev.vibecoder.debugport.shared.WatchState;

public class MainActivity extends AppCompatActivity {

    // Backward-compatible constant aliases
    public static final String CMD_FREEZE = SamsungBlockerHelper.CMD_FREEZE;
    public static final String CMD_GRANT = SetupScriptExporter.CMD_GRANT;
    public static final String BAT_GRANT_SCRIPT = SetupScriptExporter.BAT_GRANT_SCRIPT;
    public static final String BAT_SETUP_SCRIPT = SetupScriptExporter.BAT_SETUP_SCRIPT;
    public static final String SH_GRANT_SCRIPT = SetupScriptExporter.SH_GRANT_SCRIPT;
    public static final String SH_SETUP_SCRIPT = SetupScriptExporter.SH_SETUP_SCRIPT;

    public static final int AUTO_BLOCKER_NOT_SUPPORTED = SamsungBlockerHelper.AUTO_BLOCKER_NOT_SUPPORTED;
    public static final int AUTO_BLOCKER_FROZEN = SamsungBlockerHelper.AUTO_BLOCKER_FROZEN;
    public static final int AUTO_BLOCKER_OFF_SETTINGS = SamsungBlockerHelper.AUTO_BLOCKER_OFF_SETTINGS;
    public static final int AUTO_BLOCKER_ACTIVE = SamsungBlockerHelper.AUTO_BLOCKER_ACTIVE;

    public static boolean isAutoBlockerSupported(Context context) {
        return SamsungBlockerHelper.isAutoBlockerSupported(context);
    }

    public static int getAutoBlockerState(Context context) {
        return SamsungBlockerHelper.getAutoBlockerState(context);
    }

    public static boolean isAutoBlockerActive(Context context) {
        return SamsungBlockerHelper.isAutoBlockerActive(context);
    }

    private NestedScrollView nestedScrollView;

    // Modular section controllers
    private UsbSectionController usbController;
    private WirelessSectionController wirelessController;
    private WatchSectionController watchController;
    private DeviceStatusSectionController statusController;
    private WatchBridgeClient watchBridgeClient;
    private long pendingWatchEnableAtMs = 0L;

    private ContentObserver adbObserver;
    private ContentObserver wirelessAdbObserver;
    private ContentObserver autoBlockerObserver;
    private BottomSheetDialog permissionBottomSheet;
    private BottomSheetDialog supportBottomSheet;
    private AlertDialog untrustedWifiDialog;
    private AlertDialog infoDialog;
    private BillingManager billingManager;

    private WirelessEndpointResolver endpointResolver;
    private boolean isAdbObserverRegistered = false;
    private boolean isWirelessAdbObserverRegistered = false;
    private boolean isAutoBlockerObserverRegistered = false;
    private boolean isWifiCallbackRegistered = false;
    private boolean isUsbReceiverRegistered = false;
    private boolean pendingScrollToWireless = false;
    private boolean pendingScrollToWatch = false;

    private static final String STATE_PERM_CMD_EXPANDED = "state_perm_cmd_expanded";
    private static final String STATE_BLOCKER_CMD_EXPANDED = "state_blocker_cmd_expanded";
    private static final String STATE_PENDING_SCROLL_WIRELESS = "state_pending_scroll_wireless";
    private static final String STATE_PENDING_SCROLL_WATCH = "state_pending_scroll_watch";
    private static final String PREF_KEY_NOTIF_REQUESTED = "pref_notif_permission_requested";

    private final ActivityResultLauncher<String> notificationPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), isGranted -> updateUi());

    private final ExecutorService exportExecutor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private final DebugPortDialogHelper.DialogActionListener dialogActionListener =
            new DebugPortDialogHelper.DialogActionListener() {
                @Override
                public void onCopyToClipboard(String text, String message) {
                    copyToClipboard(text, message);
                }

                @Override
                public void onShareText(String text, String title) {
                    shareText(text, title);
                }

                @Override
                public void onExportScriptRequested() {
                    triggerExportBatchScript(null);
                }

                @Override
                public void onPermissionHelpRequested() {
                    showPermissionHelpDialog();
                }
            };

    private final Runnable countdownRunnable = new Runnable() {
        @Override
        public void run() {
            if (usbController != null) usbController.updateCountdown();
            if (wirelessController != null) wirelessController.updateCountdown();
            if (watchController != null) watchController.updateCountdown();
            scheduleNextCountdownTickIfNeeded();
        }
    };

    private void scheduleNextCountdownTickIfNeeded() {
        mainHandler.removeCallbacks(countdownRunnable);
        boolean usbCounting = AutoDisableManager.isAutoDisableEnabled(this)
                && AdbSettingsHelper.isUsbAdbEnabled(this)
                && !AutoDisableManager.isUsbConnected(this);
        boolean wifiCounting = WirelessAutoDisableManager.isAutoDisableEnabled(this)
                && AdbSettingsHelper.isWirelessAdbEnabled(this);

        if (usbCounting || wifiCounting) {
            mainHandler.postDelayed(countdownRunnable, 1000);
        }
    }

    private final BroadcastReceiver usbHardwareReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null) return;
            String action = intent.getAction();
            if ("android.hardware.usb.action.USB_STATE".equals(action)
                    || Intent.ACTION_POWER_CONNECTED.equals(action)
                    || Intent.ACTION_POWER_DISCONNECTED.equals(action)) {
                AutoDisableManager.updateAutoDisableState(context);
                updateUi();
                scheduleNextCountdownTickIfNeeded();
            }
        }
    };

    private final ConnectivityManager.NetworkCallback wifiNetworkCallback = new ConnectivityManager.NetworkCallback() {
        @Override
        public void onAvailable(@NonNull Network network) {
            mainHandler.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                syncEndpointDiscovery();
                updateUi();
                scheduleNextCountdownTickIfNeeded();
            });
        }

        @Override
        public void onLost(@NonNull Network network) {
            mainHandler.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (!AdbSettingsHelper.isWifiConnected(MainActivity.this)) {
                    WirelessEndpointResolver.clearCache();
                    if (wirelessController != null) {
                        wirelessController.setEndpoint(null, -1);
                    }
                }
                syncEndpointDiscovery();
                updateUi();
                scheduleNextCountdownTickIfNeeded();
            });
        }

        @Override
        public void onCapabilitiesChanged(@NonNull Network network, @NonNull NetworkCapabilities networkCapabilities) {
            mainHandler.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                syncEndpointDiscovery();
                updateUi();
                scheduleNextCountdownTickIfNeeded();
            });
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        DynamicColors.applyToActivityIfAvailable(this);
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        boolean isNightMode = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        WindowInsetsControllerCompat insetsController = WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        if (insetsController != null) {
            insetsController.setAppearanceLightStatusBars(!isNightMode);
            insetsController.setAppearanceLightNavigationBars(!isNightMode);
        }

        nestedScrollView = findViewById(R.id.nestedScrollView);
        View root = findViewById(R.id.coordinatorLayout);

        ViewCompat.setOnApplyWindowInsetsListener(root, (v, windowInsets) -> {
            Insets insets = windowInsets.getInsets(
                    WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout()
            );
            View toolbar = findViewById(R.id.toolbar);
            if (toolbar != null) {
                toolbar.setPadding(insets.left, insets.top, insets.right, 0);
            }
            if (nestedScrollView != null) {
                nestedScrollView.setPadding(
                        insets.left,
                        nestedScrollView.getPaddingTop(),
                        insets.right,
                        insets.bottom + (int) (32 * getResources().getDisplayMetrics().density)
                );
            }
            return WindowInsetsCompat.CONSUMED;
        });

        initControllers(root);
        initToolbarMenu();
        initSupportFooter();
        initBilling();

        if (savedInstanceState != null) {
            if (statusController != null) {
                statusController.setPermissionCmdExpanded(savedInstanceState.getBoolean(STATE_PERM_CMD_EXPANDED, false));
                statusController.setAutoBlockerCmdExpanded(savedInstanceState.getBoolean(STATE_BLOCKER_CMD_EXPANDED, false));
            }
            pendingScrollToWireless = savedInstanceState.getBoolean(STATE_PENDING_SCROLL_WIRELESS, false);
            pendingScrollToWatch = savedInstanceState.getBoolean(STATE_PENDING_SCROLL_WATCH, false);
        }

        // Endpoint mDNS Resolver (foreground UI display)
        endpointResolver = new WirelessEndpointResolver(this, (ipAddress, port) -> {
            if (port > 0) {
                WirelessKeepAliveManager.onEndpointResolved();
            }
            if (wirelessController != null) {
                wirelessController.setEndpoint(ipAddress, port);
            }
        });

        watchBridgeClient = new WatchBridgeClient(this, this::handleWatchSnapshotUpdated);

        // Content Observers
        adbObserver = new ContentObserver(mainHandler) {
            @Override
            public void onChange(boolean selfChange, Uri uri) {
                AutoDisableManager.updateAutoDisableState(MainActivity.this);
                updateUi();
            }
        };

        wirelessAdbObserver = new ContentObserver(mainHandler) {
            @Override
            public void onChange(boolean selfChange, Uri uri) {
                if (WirelessAdbCycleHelper.isRestarting()) {
                    return;
                }
                boolean on = AdbSettingsHelper.isWirelessAdbEnabled(MainActivity.this);
                if (on) {
                    WirelessKeepAliveManager.onWirelessAdbIntendedOn(MainActivity.this);
                } else {
                    WirelessEndpointResolver.clearCache();
                    if (wirelessController != null) {
                        wirelessController.setEndpoint(null, -1);
                    }
                    if (!AdbSettingsHelper.isWifiConnected(MainActivity.this)) {
                        WirelessKeepAliveManager.onExternalDisableWhileWifiDown(MainActivity.this);
                    }
                    if (!WirelessKeepAliveManager.isWaitingForWifiReconnect()) {
                        WirelessKeepAliveManager.onExplicitDisable(MainActivity.this);
                    }
                }
                WirelessAutoDisableManager.updateAutoDisableState(MainActivity.this, false);
                WirelessKeepAliveService.syncServiceState(MainActivity.this);
                syncEndpointDiscovery();
                updateUi();
            }
        };

        autoBlockerObserver = new ContentObserver(mainHandler) {
            @Override
            public void onChange(boolean selfChange, Uri uri) {
                updateUi();
            }
        };

        handleIncomingIntent(getIntent());
    }

    private void initControllers(View root) {
        usbController = new UsbSectionController(root, new UsbSectionController.Listener() {
            @Override
            public void onUsbToggleRequested() {
                handleUsbToggleClick();
            }

            @Override
            public void onRequestNotificationPermission() {
                requestNotificationPermissionIfNeeded();
            }

            @Override
            public void onStateChanged() {
                updateUi();
            }
        });

        wirelessController = new WirelessSectionController(root, new WirelessSectionController.Listener() {
            @Override
            public void onWirelessToggleRequested() {
                handleWirelessToggleClick();
            }

            @Override
            public void onRequestNotificationPermission() {
                requestNotificationPermissionIfNeeded();
            }

            @Override
            public void onOpenWirelessSettingsRequested() {
                AdbSettingsHelper.openWirelessDebuggingSettings(MainActivity.this);
            }

            @Override
            public void onShowAutoLockHelpRequested() {
                showWirelessAutoLockHelpDialog();
            }

            @Override
            public void onCopyToClipboard(String text, String message) {
                copyToClipboard(text, message);
            }

            @Override
            public void onShareText(String text, String title) {
                shareText(text, title);
            }

            @Override
            public void onShowSnackbar(String message) {
                showSnackbar(message);
            }

            @Override
            public void onStateChanged() {
                updateUi();
            }
        });

        watchController = new WatchSectionController(root, new WatchSectionController.Listener() {
            @Override
            public void onWatchToggleRequested(@NonNull WatchBridgeClient.Snapshot snapshot) {
                handleWatchToggleClick(snapshot);
            }

            @Override
            public void onWatchRefreshRequested() {
                if (watchBridgeClient != null) {
                    watchBridgeClient.refresh();
                }
            }

            @Override
            public void onWatchSetupGuideRequested() {
                showWatchSetupDialog();
            }

            @Override
            public void onWatchFixPermissionsRequested() {
                if (watchBridgeClient != null) {
                    showSnackbar(getString(R.string.watch_msg_perm_prompt_sent));
                    watchBridgeClient.requestWatchPermissions(() ->
                            showSnackbar(getString(R.string.watch_msg_send_failed)));
                }
            }

            @Override
            public void onWatchAutoDisableChanged(boolean enabled, int timeoutMinutes) {
                if (watchBridgeClient != null) {
                    watchBridgeClient.setWatchAutoDisableConfig(enabled, timeoutMinutes, () ->
                            showSnackbar(getString(R.string.watch_msg_send_failed)));
                }
            }

            @Override
            public void onWatchAutoLockHelpRequested() {
                showWirelessAutoLockHelpDialog();
            }

            @Override
            public void onWatchRestartAdbRequested(@NonNull WatchBridgeClient.Snapshot snapshot) {
                handleWatchRestartClick(snapshot);
            }

            @Override
            public void onWatchWifiKeepAliveChanged(boolean keepWifiAwake, boolean autoRecoverAdb) {
                if (watchBridgeClient != null) {
                    watchBridgeClient.setWatchWifiKeepAliveConfig(keepWifiAwake, autoRecoverAdb, () ->
                            showSnackbar(getString(R.string.watch_msg_send_failed)));
                }
            }

            @Override
            public void onCopyToClipboard(@NonNull String text, @NonNull String message) {
                copyToClipboard(text, message);
            }

            @Override
            public void onShareText(@NonNull String text, @NonNull String title) {
                shareText(text, title);
            }

            @Override
            public void onShowSnackbar(@NonNull String message) {
                showSnackbar(message);
            }
        });

        statusController = new DeviceStatusSectionController(root, new DeviceStatusSectionController.Listener() {
            @Override
            public void onPermissionHelpRequested() {
                showPermissionHelpDialog();
            }

            @Override
            public void onAutoBlockerHelpRequested() {
                showAutoBlockerHelpDialog();
            }

            @Override
            public void onScriptHelpRequested() {
                showScriptHelpDialog();
            }

            @Override
            public void onExportScriptRequested(View anchor) {
                triggerExportBatchScript(anchor);
            }

            @Override
            public void onNotificationCardClicked() {
                handleNotificationCardClicked();
            }

            @Override
            public void onCopyToClipboard(String text, String message) {
                copyToClipboard(text, message);
            }

            @Override
            public void onShareText(String text, String title) {
                shareText(text, title);
            }
        });
    }

    private void triggerExportBatchScript(@Nullable View anchorView) {
        boolean blockerSupported = SamsungBlockerHelper.isAutoBlockerSupported(this);
        SetupScriptExporter.exportSetupScripts(this, exportExecutor, mainHandler, blockerSupported, anchorView);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIncomingIntent(intent);
        updateUi();
        scrollToWirelessIfPending();
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        if (statusController != null) {
            outState.putBoolean(STATE_PERM_CMD_EXPANDED, statusController.isPermissionCmdExpanded());
            outState.putBoolean(STATE_BLOCKER_CMD_EXPANDED, statusController.isAutoBlockerCmdExpanded());
        }
        outState.putBoolean(STATE_PENDING_SCROLL_WIRELESS, pendingScrollToWireless);
        outState.putBoolean(STATE_PENDING_SCROLL_WATCH, pendingScrollToWatch);
    }

    private void handleIncomingIntent(Intent intent) {
        if (intent == null) return;

        if (intent.getBooleanExtra("SHOW_PERMISSION_MODAL", false)) {
            intent.removeExtra("SHOW_PERMISSION_MODAL");
            if (!AdbSettingsHelper.hasSecureSettingsPermission(this)) {
                showPermissionBottomSheet();
            }
        }

        if (intent.getBooleanExtra("SHOW_WIFI_TRUST_PROMPT", false)) {
            intent.removeExtra("SHOW_WIFI_TRUST_PROMPT");
            showUntrustedWifiDialog();
        }

        if (intent.getBooleanExtra("SHOW_WATCH_SETUP", false)) {
            intent.removeExtra("SHOW_WATCH_SETUP");
            showWatchSetupDialog();
        }

        String focusSection = intent.getStringExtra("FOCUS_SECTION");
        intent.removeExtra("FOCUS_SECTION");
        boolean focusWireless = "wireless".equals(focusSection);
        boolean focusWatch = "watch".equals(focusSection);

        if (!focusWireless && !focusWatch && TileService.ACTION_QS_TILE_PREFERENCES.equals(intent.getAction())) {
            ComponentName cn = null;
            try {
                cn = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                        ? intent.getParcelableExtra(Intent.EXTRA_COMPONENT_NAME, ComponentName.class)
                        : intent.getParcelableExtra(Intent.EXTRA_COMPONENT_NAME);
            } catch (Exception ignored) {
            }
            if (cn != null) {
                if (WirelessDebugTileService.class.getName().equals(cn.getClassName())) {
                    focusWireless = true;
                } else if (WatchWirelessDebugTileService.class.getName().equals(cn.getClassName())) {
                    focusWatch = true;
                }
            }
        }

        if (focusWireless) {
            pendingScrollToWireless = true;
        }
        if (focusWatch) {
            pendingScrollToWatch = true;
        }
    }

    private void scrollToWirelessIfPending() {
        if (pendingScrollToWatch) {
            pendingScrollToWatch = false;
            pendingScrollToWireless = false;
            View target = watchController != null ? watchController.getCardWatchHero() : null;
            scrollToHeroView(target);
            return;
        }
        if (!pendingScrollToWireless) return;
        pendingScrollToWireless = false;
        View target = wirelessController != null ? wirelessController.getCardWirelessHero() : null;
        scrollToHeroView(target);
    }

    private void scrollToHeroView(@Nullable View hero) {
        if (nestedScrollView == null || hero == null) return;
        final int offsetPx = Math.round(24 * getResources().getDisplayMetrics().density);
        if (hero.isLaidOut() && hero.getTop() > 0) {
            nestedScrollView.smoothScrollTo(0, Math.max(0, hero.getTop() - offsetPx));
        } else {
            hero.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                nestedScrollView.smoothScrollTo(0, Math.max(0, hero.getTop() - offsetPx));
            });
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        WirelessAutoDisableManager.registerResumedActivity(this);
        try {
            if (!isAdbObserverRegistered) {
                getContentResolver().registerContentObserver(
                        Settings.Global.getUriFor(Settings.Global.ADB_ENABLED),
                        false,
                        adbObserver
                );
                isAdbObserverRegistered = true;
            }
        } catch (Exception ignored) {
        }
        if (AdbSettingsHelper.isWirelessAdbSupported()) {
            try {
                if (!isWirelessAdbObserverRegistered) {
                    getContentResolver().registerContentObserver(
                            Settings.Global.getUriFor(AdbSettingsHelper.SETTING_ADB_WIFI_ENABLED),
                            false,
                            wirelessAdbObserver
                    );
                    isWirelessAdbObserverRegistered = true;
                }
            } catch (Exception ignored) {
            }
        }
        if (SamsungBlockerHelper.isAutoBlockerSupported(this)) {
            try {
                if (!isAutoBlockerObserverRegistered) {
                    getContentResolver().registerContentObserver(
                            Settings.Secure.getUriFor(SamsungBlockerHelper.SETTING_RAMPART_MAIN_SWITCH),
                            false,
                            autoBlockerObserver
                    );
                    isAutoBlockerObserverRegistered = true;
                }
            } catch (Exception ignored) {
            }
        }

        registerUsbReceiver();

        registerWifiCallback();
        WirelessKeepAliveService.syncServiceState(this);
        syncEndpointDiscovery();

        if (watchBridgeClient != null) {
            watchBridgeClient.startListening();
            if (watchController != null && watchBridgeClient.isHydrated()) {
                watchController.updateUi(watchBridgeClient.getSnapshot());
            }
        }

        AdbControlProvider.setTimerResetListener(() -> {
            if (usbController != null) usbController.updateCountdown();
            if (wirelessController != null) wirelessController.updateCountdown();
            if (watchController != null) watchController.updateCountdown();
            scheduleNextCountdownTickIfNeeded();
        });

        updateUi();
        scheduleNextCountdownTickIfNeeded();
        scrollToWirelessIfPending();

        if (permissionBottomSheet != null && permissionBottomSheet.isShowing()
                && AdbSettingsHelper.hasSecureSettingsPermission(this)) {
            permissionBottomSheet.dismiss();
        }
    }

    @Override
    protected void onDestroy() {
        mainHandler.removeCallbacksAndMessages(null);
        exportExecutor.shutdown();
        AdbControlProvider.setTimerResetListener(null);
        if (permissionBottomSheet != null && permissionBottomSheet.isShowing()) {
            permissionBottomSheet.dismiss();
        }
        permissionBottomSheet = null;
        if (supportBottomSheet != null && supportBottomSheet.isShowing()) {
            supportBottomSheet.dismiss();
        }
        supportBottomSheet = null;
        if (billingManager != null) {
            billingManager.destroy();
            billingManager = null;
        }
        if (untrustedWifiDialog != null && untrustedWifiDialog.isShowing()) {
            untrustedWifiDialog.dismiss();
        }
        untrustedWifiDialog = null;
        if (infoDialog != null && infoDialog.isShowing()) {
            infoDialog.dismiss();
        }
        infoDialog = null;
        if (endpointResolver != null) {
            endpointResolver.stop();
        }
        if (watchBridgeClient != null) {
            watchBridgeClient.stopListening();
        }
        unregisterWifiCallback();
        unregisterUsbReceiver();
        super.onDestroy();
    }

    @Override
    protected void onPause() {
        super.onPause();
        WirelessAutoDisableManager.unregisterResumedActivity(this);
        if (isAdbObserverRegistered) {
            try {
                getContentResolver().unregisterContentObserver(adbObserver);
            } catch (Exception ignored) {
            }
            isAdbObserverRegistered = false;
        }
        if (isWirelessAdbObserverRegistered) {
            try {
                getContentResolver().unregisterContentObserver(wirelessAdbObserver);
            } catch (Exception ignored) {
            }
            isWirelessAdbObserverRegistered = false;
        }
        if (isAutoBlockerObserverRegistered) {
            try {
                getContentResolver().unregisterContentObserver(autoBlockerObserver);
            } catch (Exception ignored) {
            }
            isAutoBlockerObserverRegistered = false;
        }

        mainHandler.removeCallbacks(countdownRunnable);
        AdbControlProvider.setTimerResetListener(null);

        if (endpointResolver != null) {
            endpointResolver.stop();
        }
        if (watchBridgeClient != null) {
            watchBridgeClient.stopListening();
        }

        unregisterWifiCallback();
        unregisterUsbReceiver();
    }

    private void registerWifiCallback() {
        if (isWifiCallbackRegistered) return;
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm != null) {
                NetworkRequest request = new NetworkRequest.Builder()
                        .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                        .addTransportType(NetworkCapabilities.TRANSPORT_ETHERNET)
                        .build();
                cm.registerNetworkCallback(request, wifiNetworkCallback);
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
                cm.unregisterNetworkCallback(wifiNetworkCallback);
            }
        } catch (Exception ignored) {
        }
        isWifiCallbackRegistered = false;
    }

    private void registerUsbReceiver() {
        if (isUsbReceiverRegistered) return;
        IntentFilter filter = new IntentFilter();
        filter.addAction(Intent.ACTION_POWER_CONNECTED);
        filter.addAction(Intent.ACTION_POWER_DISCONNECTED);
        filter.addAction("android.hardware.usb.action.USB_STATE");
        try {
            ContextCompat.registerReceiver(this, usbHardwareReceiver, filter, ContextCompat.RECEIVER_EXPORTED);
            isUsbReceiverRegistered = true;
        } catch (Exception ignored) {
        }
    }

    private void unregisterUsbReceiver() {
        if (!isUsbReceiverRegistered) return;
        try {
            unregisterReceiver(usbHardwareReceiver);
        } catch (Exception ignored) {
        }
        isUsbReceiverRegistered = false;
    }

    private void syncEndpointDiscovery() {
        if (endpointResolver == null) return;
        if (AdbSettingsHelper.isWirelessAdbEnabled(this) && AdbSettingsHelper.isWifiConnected(this)) {
            String currentWifiIp = AdbSettingsHelper.getWifiIpAddress(this);
            int cachedPort = WirelessEndpointResolver.getCachedPort();
            int currentWifiPort = -1;
            if (cachedPort > 0 && currentWifiIp != null && currentWifiIp.equals(WirelessEndpointResolver.getCachedIp())) {
                currentWifiPort = cachedPort;
            }
            if (wirelessController != null) {
                wirelessController.setEndpoint(currentWifiIp, currentWifiPort);
            }
            endpointResolver.start();
        } else {
            endpointResolver.stop();
            if (wirelessController != null) {
                wirelessController.setEndpoint(AdbSettingsHelper.getWifiIpAddress(this), -1);
            }
        }
    }

    private void handleUsbToggleClick() {
        if (!AdbSettingsHelper.hasSecureSettingsPermission(this)) {
            showPermissionBottomSheet();
            return;
        }

        boolean isAdbOn = AdbSettingsHelper.isUsbAdbEnabled(this);
        boolean targetState = !isAdbOn;

        try {
            AdbSettingsHelper.setUsbAdbEnabled(this, targetState);
            showSnackbar(targetState ? "USB Debugging Enabled" : "USB Debugging Disabled");
            AutoDisableManager.updateAutoDisableState(this);
        } catch (SecurityException e) {
            showPermissionBottomSheet();
        }

        updateUi();
    }

    private void handleWirelessToggleClick() {
        if (!AdbSettingsHelper.isWirelessAdbSupported()) {
            showSnackbar("Wireless Debugging requires Android 11 or newer");
            return;
        }

        if (!AdbSettingsHelper.hasSecureSettingsPermission(this)) {
            showPermissionBottomSheet();
            return;
        }

        boolean isWirelessOn = AdbSettingsHelper.isWirelessAdbEnabled(this);

        if (!isWirelessOn && !AdbSettingsHelper.isWifiConnected(this)) {
            View root = findViewById(R.id.coordinatorLayout);
            if (root == null) root = findViewById(android.R.id.content);
            if (root != null) {
                Snackbar.make(root, getString(R.string.msg_connect_wifi_first), Snackbar.LENGTH_LONG)
                        .setAction("WI-FI", v -> AdbSettingsHelper.openWifiSettings(this))
                        .show();
            }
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
                if (wirelessController != null) {
                    wirelessController.setEndpoint(null, -1);
                }
            }
            WirelessAutoDisableManager.updateAutoDisableState(this, targetState);
            WirelessKeepAliveService.syncServiceState(this);
            syncEndpointDiscovery();
            showSnackbar(targetState ? "Wireless Debugging Enabled" : "Wireless Debugging Disabled");
        } catch (SecurityException e) {
            showPermissionBottomSheet();
            return;
        }

        if (targetState && WirelessKeepAliveManager.isKeepAliveEnabled(this)) {
            requestNotificationPermissionIfNeeded();
        }

        updateUi();

        if (targetState) {
            WirelessAutoDisableManager.scheduleEnableVerification(this, false);
        }
    }

    public void onWirelessEnableRevertedByOs() {
        WirelessAdbCycleHelper.cancelRestart();
        WirelessKeepAliveManager.onExplicitDisable(this);
        WirelessKeepAliveService.syncServiceState(this);
        WirelessEndpointResolver.clearCache();
        if (wirelessController != null) {
            wirelessController.setEndpoint(null, -1);
        }
        syncEndpointDiscovery();
        updateUi();
        showUntrustedWifiDialog();
    }

    private void handleWatchToggleClick(@NonNull WatchBridgeClient.Snapshot snapshot) {
        if (!snapshot.anyWatchConnected) {
            showSnackbar(getString(R.string.hero_watch_offline));
            return;
        }
        if (!snapshot.watchAppInstalled) {
            showWatchSetupDialog();
            return;
        }
        WatchState state = snapshot.watchState;
        if (state == null) {
            if (watchBridgeClient != null) {
                watchBridgeClient.refresh();
            }
            showSnackbar(getString(R.string.hero_watch_syncing));
            return;
        }
        if (!state.permissionGranted) {
            showWatchSetupDialog();
            return;
        }

        boolean targetState = !state.wirelessAdbEnabled;
        pendingWatchEnableAtMs = targetState ? SystemClock.elapsedRealtime() : 0L;
        showSnackbar(getString(
                targetState ? R.string.watch_msg_toggle_sent_on : R.string.watch_msg_toggle_sent_off
        ));
        if (watchBridgeClient != null) {
            watchBridgeClient.setWatchWirelessAdbEnabled(
                    targetState,
                    () -> {
                        pendingWatchEnableAtMs = 0L;
                        showSnackbar(getString(R.string.watch_msg_send_failed));
                    }
            );
        }
    }

    private void handleWatchRestartClick(@NonNull WatchBridgeClient.Snapshot snapshot) {
        if (!snapshot.anyWatchConnected) {
            showSnackbar(getString(R.string.hero_watch_offline));
            return;
        }
        if (!snapshot.watchAppInstalled) {
            showWatchSetupDialog();
            return;
        }
        WatchState state = snapshot.watchState;
        if (state == null) {
            if (watchBridgeClient != null) {
                watchBridgeClient.refresh();
            }
            showSnackbar(getString(R.string.hero_watch_syncing));
            return;
        }
        if (!state.permissionGranted) {
            showWatchSetupDialog();
            return;
        }

        pendingWatchEnableAtMs = SystemClock.elapsedRealtime();
        showSnackbar(getString(R.string.watch_msg_restarting_adb));
        if (watchBridgeClient != null) {
            watchBridgeClient.restartWatchWirelessAdb(() -> {
                pendingWatchEnableAtMs = 0L;
                showSnackbar(getString(R.string.watch_msg_send_failed));
            });
        }
    }

    private void handleWatchSnapshotUpdated(@NonNull WatchBridgeClient.Snapshot snapshot) {
        if (isFinishing() || isDestroyed()) return;
        if (watchController != null) {
            watchController.updateUi(snapshot);
        }
        WatchWirelessDebugTileService.requestTileUpdate(this);
        WatchState state = snapshot.watchState;
        if (state != null
                && state.enableReverted
                && pendingWatchEnableAtMs > 0L
                && (SystemClock.elapsedRealtime() - pendingWatchEnableAtMs) < 5000L) {
            pendingWatchEnableAtMs = 0L;
            showSnackbar(getString(R.string.watch_msg_reverted));
        }
    }

    private void handleNotificationCardClicked() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            boolean alreadyPrompted = getPreferences(Context.MODE_PRIVATE)
                    .getBoolean(PREF_KEY_NOTIF_REQUESTED, false);
            boolean canShowRationale = shouldShowRequestPermissionRationale(android.Manifest.permission.POST_NOTIFICATIONS);

            if (!alreadyPrompted || canShowRationale) {
                getPreferences(Context.MODE_PRIVATE).edit().putBoolean(PREF_KEY_NOTIF_REQUESTED, true).apply();
                notificationPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS);
            } else {
                openAppNotificationSettings();
            }
        } else {
            openAppNotificationSettings();
        }
    }

    private void openAppNotificationSettings() {
        try {
            Intent intent = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
            intent.putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName());
            startActivity(intent);
        } catch (Exception e) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                notificationPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS);
            } else {
                showSnackbar("Unable to open notification settings");
            }
        }
    }

    private void showUntrustedWifiDialog() {
        if (isFinishing() || isDestroyed()) return;
        if (untrustedWifiDialog != null && untrustedWifiDialog.isShowing()) {
            return;
        }
        untrustedWifiDialog = DebugPortDialogHelper.showUntrustedWifiDialog(this);
    }

    private void requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                getPreferences(Context.MODE_PRIVATE).edit().putBoolean(PREF_KEY_NOTIF_REQUESTED, true).apply();
                notificationPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS);
            }
        }
    }

    private void showPermissionBottomSheet() {
        if (permissionBottomSheet != null && permissionBottomSheet.isShowing()) {
            return;
        }
        permissionBottomSheet = DebugPortDialogHelper.createPermissionBottomSheet(
                this,
                SamsungBlockerHelper.isAutoBlockerSupported(this),
                dialogActionListener
        );
        if (permissionBottomSheet != null) {
            permissionBottomSheet.show();
        }
    }

    private void updateUi() {
        if (isFinishing() || isDestroyed()) return;
        boolean isUsbAdbOn = AdbSettingsHelper.isUsbAdbEnabled(this);
        boolean isWirelessAdbOn = AdbSettingsHelper.isWirelessAdbEnabled(this);
        boolean isWifiConnected = AdbSettingsHelper.isWifiConnected(this);
        boolean hasPermission = AdbSettingsHelper.hasSecureSettingsPermission(this);
        int blockerState = SamsungBlockerHelper.getAutoBlockerState(this);
        boolean isAutoBlockerOn = (blockerState == SamsungBlockerHelper.AUTO_BLOCKER_ACTIVE);
        boolean isUsbAutoLock = AutoDisableManager.isAutoDisableEnabled(this);
        boolean isWifiAutoLock = WirelessAutoDisableManager.isAutoDisableEnabled(this);
        boolean notificationsEnabled = NotificationManagerCompat.from(this).areNotificationsEnabled();
        boolean notificationWarningNeeded = (isUsbAutoLock || isWifiAutoLock) && !notificationsEnabled;
        boolean allSystemsReady = hasPermission && !isAutoBlockerOn && !notificationWarningNeeded;

        if (usbController != null) {
            usbController.updateUi(isUsbAdbOn, allSystemsReady);
        }
        if (wirelessController != null) {
            wirelessController.updateUi(isWirelessAdbOn, isWifiConnected, allSystemsReady);
        }
        if (statusController != null) {
            statusController.updateUi(hasPermission, blockerState, notificationWarningNeeded, allSystemsReady);
        }
        if (getLifecycle().getCurrentState().isAtLeast(Lifecycle.State.RESUMED)) {
            scheduleNextCountdownTickIfNeeded();
        }
    }

    private void copyToClipboard(@NonNull String text, String confirmationMessage) {
        ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard != null) {
            try {
                ClipData clip = ClipData.newPlainText("ADB Command", text);
                clipboard.setPrimaryClip(clip);
                // On Android 13+ (API 33+), the OS automatically renders a visual clipboard confirmation chip.
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                    showSnackbar(confirmationMessage);
                }
            } catch (Exception e) {
                showSnackbar("Failed to copy to clipboard");
            }
        }
    }

    private void shareText(@NonNull String text, String title) {
        Intent sendIntent = new Intent(Intent.ACTION_SEND);
        sendIntent.putExtra(Intent.EXTRA_TEXT, text);
        sendIntent.setType("text/plain");
        Intent shareIntent = Intent.createChooser(sendIntent, title);
        try {
            startActivity(shareIntent);
        } catch (ActivityNotFoundException e) {
            showSnackbar("No app available to share text");
        }
    }

    private void showSnackbar(String message) {
        View root = findViewById(R.id.coordinatorLayout);
        if (root == null) root = findViewById(android.R.id.content);
        if (root != null) {
            Snackbar.make(root, message, Snackbar.LENGTH_SHORT).show();
        }
    }

    private void showInfoDialog(@Nullable AlertDialog dialog) {
        if (dialog == null) return;
        if (infoDialog != null && infoDialog.isShowing()) {
            infoDialog.dismiss();
        }
        infoDialog = dialog;
    }

    private void showAutoBlockerHelpDialog() {
        showInfoDialog(DebugPortDialogHelper.showAutoBlockerHelpDialog(this));
    }

    private void showPermissionHelpDialog() {
        showInfoDialog(DebugPortDialogHelper.showPermissionHelpDialog(this));
    }

    private void showScriptHelpDialog() {
        showInfoDialog(DebugPortDialogHelper.showScriptHelpDialog(
                this,
                SamsungBlockerHelper.isAutoBlockerSupported(this)
        ));
    }

    private void showWirelessAutoLockHelpDialog() {
        showInfoDialog(DebugPortDialogHelper.showWirelessAutoLockHelpDialog(this, dialogActionListener));
    }

    private void showWatchSetupDialog() {
        showInfoDialog(DebugPortDialogHelper.showWatchSetupDialog(this, dialogActionListener));
    }

    private void initToolbarMenu() {
        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        if (toolbar != null) {
            toolbar.inflateMenu(R.menu.menu_main);
            toolbar.setOnMenuItemClickListener(item -> {
                if (item.getItemId() == R.id.action_support) {
                    showSupportBottomSheet();
                    return true;
                }
                return false;
            });
        }
    }

    private void initSupportFooter() {
        View cardFooter = findViewById(R.id.cardSupportFooter);
        if (cardFooter != null) {
            cardFooter.setOnClickListener(v -> showSupportBottomSheet());
        }
        View btnFooter = findViewById(R.id.btnSupportFooter);
        if (btnFooter != null) {
            btnFooter.setOnClickListener(v -> showSupportBottomSheet());
        }
    }

    private void initBilling() {
        billingManager = new BillingManager(this, new BillingManager.BillingCallback() {
            @Override
            public void onProductsLoaded(@NonNull Map<String, ProductDetails> products) {
                if (supportBottomSheet != null && supportBottomSheet.isShowing()) {
                    DebugPortDialogHelper.updateSupportBottomSheetPrices(supportBottomSheet, products);
                }
            }

            @Override
            public void onPurchaseSuccess(@NonNull Purchase purchase) {
                if (supportBottomSheet != null && supportBottomSheet.isShowing()) {
                    supportBottomSheet.dismiss();
                }
                DebugPortDialogHelper.showThankYouDialog(MainActivity.this);
            }

            @Override
            public void onPurchasePending(@NonNull Purchase purchase) {
                showSnackbar(getString(R.string.support_status_pending));
            }

            @Override
            public void onBillingError(int responseCode, @NonNull String message) {
                if (supportBottomSheet != null && supportBottomSheet.isShowing()) {
                    DebugPortDialogHelper.setSupportBottomSheetStatus(
                            supportBottomSheet,
                            getString(R.string.support_status_unavailable)
                    );
                }
            }
        });
        billingManager.startConnection();
    }

    private void showSupportBottomSheet() {
        if (supportBottomSheet != null && supportBottomSheet.isShowing()) return;
        supportBottomSheet = DebugPortDialogHelper.createSupportBottomSheet(
                this,
                billingManager,
                getString(R.string.github_repo_url)
        );
        if (supportBottomSheet != null) {
            supportBottomSheet.show();
        }
    }
}
