package dev.vibecoder.debugport;

import android.app.DownloadManager;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.database.ContentObserver;
import android.database.Cursor;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.provider.Settings;
import android.service.quicksettings.TileService;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.text.HtmlCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.core.widget.NestedScrollView;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.color.DynamicColors;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.shape.ShapeAppearanceModel;
import com.google.android.material.slider.Slider;
import com.google.android.material.snackbar.Snackbar;

import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends AppCompatActivity {

    public static final String CMD_FREEZE = "adb shell pm disable-user --user 0 com.samsung.android.rampart";
    public static final String CMD_GRANT = "adb shell pm grant dev.vibecoder.debugport android.permission.WRITE_SECURE_SETTINGS";

    public static final String BAT_GRANT_SCRIPT =
            "@echo off\r\n" +
            "title DebugPort - Grant Permission\r\n" +
            "echo ============================================================\r\n" +
            "echo   DebugPort: Grant WRITE_SECURE_SETTINGS Permission\r\n" +
            "echo ============================================================\r\n" +
            "echo.\r\n" +
            "set \"ADB_BIN=adb\"\r\n" +
            "where adb >nul 2>&1\r\n" +
            "if %ERRORLEVEL% NEQ 0 (\r\n" +
            "    if exist \"%LOCALAPPDATA%\\Android\\Sdk\\platform-tools\\adb.exe\" (\r\n" +
            "        set \"ADB_BIN=%LOCALAPPDATA%\\Android\\Sdk\\platform-tools\\adb.exe\"\r\n" +
            "    ) else (\r\n" +
            "        echo [ERROR] adb.exe was not found in PATH or standard Android SDK folder.\r\n" +
            "        echo Please make sure Android platform-tools is installed or added to PATH.\r\n" +
            "        echo.\r\n" +
            "        pause\r\n" +
            "        exit /b 1\r\n" +
            "    )\r\n" +
            ")\r\n" +
            "echo Using ADB from: %ADB_BIN%\r\n" +
            "echo.\r\n" +
            "echo Waiting for physical device via ADB...\r\n" +
            "\"%ADB_BIN%\" -d wait-for-device\r\n" +
            "if %ERRORLEVEL% NEQ 0 (\r\n" +
            "    echo [ERROR] Failed waiting for device via ADB.\r\n" +
            "    pause\r\n" +
            "    exit /b 1\r\n" +
            ")\r\n" +
            "echo Device detected!\r\n" +
            "echo.\r\n" +
            "echo Granting permission to dev.vibecoder.debugport...\r\n" +
            "\"%ADB_BIN%\" -d shell pm grant dev.vibecoder.debugport android.permission.WRITE_SECURE_SETTINGS\r\n" +
            "echo.\r\n" +
            "if %ERRORLEVEL% EQU 0 (\r\n" +
            "    echo ============================================================\r\n" +
            "    echo [SUCCESS] Permission granted successfully!\r\n" +
            "    echo You can now toggle USB and Wireless Debugging from Quick Settings.\r\n" +
            "    echo ============================================================\r\n" +
            ") else (\r\n" +
            "    echo ============================================================\r\n" +
            "    echo [ERROR] Failed to grant permission.\r\n" +
            "    echo Please make sure:\r\n" +
            "    echo   1. USB Debugging is turned ON in Developer Options.\r\n" +
            "    echo   2. Prompt 'Always allow from this computer' was accepted.\r\n" +
            "    echo ============================================================\r\n" +
            ")\r\n" +
            "echo.\r\n" +
            "pause\r\n";

    public static final String BAT_SETUP_SCRIPT =
            "@echo off\r\n" +
            "title DebugPort - 1-Click Setup\r\n" +
            "echo ============================================================\r\n" +
            "echo              DebugPort - 1-Click PC Setup\r\n" +
            "echo ============================================================\r\n" +
            "echo.\r\n" +
            "set \"ADB_BIN=adb\"\r\n" +
            "where adb >nul 2>&1\r\n" +
            "if %ERRORLEVEL% NEQ 0 (\r\n" +
            "    if exist \"%LOCALAPPDATA%\\Android\\Sdk\\platform-tools\\adb.exe\" (\r\n" +
            "        set \"ADB_BIN=%LOCALAPPDATA%\\Android\\Sdk\\platform-tools\\adb.exe\"\r\n" +
            "    ) else (\r\n" +
            "        echo [ERROR] adb.exe was not found in PATH or standard Android SDK folder.\r\n" +
            "        echo Please make sure Android platform-tools is installed or added to PATH.\r\n" +
            "        echo.\r\n" +
            "        pause\r\n" +
            "        exit /b 1\r\n" +
            ")\r\n" +
            "echo Using ADB from: %ADB_BIN%\r\n" +
            "echo.\r\n" +
            "echo Waiting for physical device via ADB...\r\n" +
            "\"%ADB_BIN%\" -d wait-for-device\r\n" +
            "if %ERRORLEVEL% NEQ 0 (\r\n" +
            "    echo [ERROR] Failed waiting for device via ADB.\r\n" +
            "    pause\r\n" +
            "    exit /b 1\r\n" +
            ")\r\n" +
            "echo Device detected!\r\n" +
            "echo.\r\n" +
            "echo [1/2] Checking Samsung Auto Blocker...\r\n" +
            "\"%ADB_BIN%\" -d shell pm path com.samsung.android.rampart >nul 2>&1\r\n" +
            "if %ERRORLEVEL% EQU 0 (\r\n" +
            "    echo Disabling Samsung Auto Blocker...\r\n" +
            "    \"%ADB_BIN%\" -d shell pm disable-user --user 0 com.samsung.android.rampart\r\n" +
            ") else (\r\n" +
            "    echo Samsung Auto Blocker not present on this device - skipping.\r\n" +
            ")\r\n" +
            "echo.\r\n" +
            "echo [2/2] Granting WRITE_SECURE_SETTINGS to DebugPort...\r\n" +
            "\"%ADB_BIN%\" -d shell pm grant dev.vibecoder.debugport android.permission.WRITE_SECURE_SETTINGS\r\n" +
            "echo.\r\n" +
            "if %ERRORLEVEL% EQU 0 (\r\n" +
            "    echo ============================================================\r\n" +
            "    echo [SUCCESS] Setup completed successfully!\r\n" +
            "    echo DebugPort is ready for 1-tap toggling in Quick Settings.\r\n" +
            "    echo ============================================================\r\n" +
            ") else (\r\n" +
            "    echo ============================================================\r\n" +
            "    echo [ERROR] Setup encountered an issue.\r\n" +
            "    echo Please ensure USB Debugging is ON and PC is authorized.\r\n" +
            "    echo ============================================================\r\n" +
            ")\r\n" +
            "echo.\r\n" +
            "pause\r\n";

    private NestedScrollView nestedScrollView;

    // USB Hero Card
    private MaterialCardView cardHero;
    private MaterialCardView cardIconSquircle;
    private ImageView iconHeroAdb;
    private TextView textHeroTitle;
    private TextView textHeroSubtitle;
    private MaterialSwitch switchHeroAdb;
    private View layoutHeroSubstrip;
    private ImageView iconHeroSubstrip;
    private TextView textHeroSubstrip;

    // USB Auto-Disable Views
    private MaterialCardView cardAutoDisableContainer;
    private MaterialCardView cardIconAutoDisable;
    private ImageView iconAutoDisable;
    private View layoutAutoDisableHeader;
    private MaterialSwitch switchAutoDisable;
    private View layoutAutoDisableDetails;
    private Slider sliderTimeout;
    private MaterialCardView badgeTimeoutValue;
    private TextView textTimeoutValue;
    private TextView textAutoDisableStatus;

    // Wireless Hero Card & Endpoint Segment
    private MaterialCardView cardWirelessHero;
    private MaterialCardView cardWirelessIconSquircle;
    private ImageView iconWirelessHeroAdb;
    private TextView textWirelessHeroTitle;
    private TextView textWirelessHeroSubtitle;
    private MaterialSwitch switchWirelessHeroAdb;
    private View layoutWirelessHeroSubstrip;
    private ImageView iconWirelessHeroSubstrip;
    private TextView textWirelessHeroSubstrip;

    private MaterialCardView cardWirelessEndpoint;
    private TextView textWirelessEndpoint;
    private TextView textWirelessEndpointSub;
    private View btnWirelessCopy;
    private View btnWirelessShare;
    private View btnWirelessPairSettings;

    // Wireless Session Auto-Disable Views
    private MaterialCardView cardWirelessAutoDisableContainer;
    private MaterialCardView cardIconWirelessAutoDisable;
    private ImageView iconWirelessAutoDisable;
    private View layoutWirelessAutoDisableHeader;
    private MaterialSwitch switchWirelessAutoDisable;
    private View layoutWirelessAutoDisableDetails;
    private Slider sliderWirelessTimeout;
    private MaterialCardView badgeWirelessTimeoutValue;
    private TextView textWirelessTimeoutValue;
    private TextView textWirelessAutoDisableStatus;

    // Shared Status Section
    private TextView textSectionStatus;
    private View badgeAllReady;
    private MaterialCardView cardPermissionContainer;
    private ImageView iconPermission;
    private TextView textPermissionStatus;
    private MaterialCardView badgePermission;
    private TextView textBadgePermission;

    private MaterialCardView cardAutoBlockerContainer;
    private ImageView iconAutoBlocker;
    private TextView textAutoBlockerStatus;
    private MaterialCardView badgeAutoBlocker;
    private TextView textBadgeAutoBlocker;

    private MaterialCardView cardNotificationContainer;
    private ImageView iconNotification;
    private TextView textNotificationStatus;
    private MaterialCardView badgeNotification;
    private TextView textBadgeNotification;

    // Dynamic Contextual Command Views
    private View layoutPermissionCommand;
    private View layoutAutoBlockerCommand;
    private View layoutExportScriptSection;
    private TextView textExportScriptLabel;

    // Joined Tonal Pill Action Buttons
    private View btnMainCopyFreeze;
    private View btnMainShareFreeze;
    private View btnMainHelpFreeze;
    private View btnMainCopyGrant;
    private View btnMainShareGrant;
    private View btnMainHelpGrant;

    private ContentObserver adbObserver;
    private ContentObserver wirelessAdbObserver;
    private ContentObserver autoBlockerObserver;
    private BottomSheetDialog permissionBottomSheet;
    private AlertDialog untrustedWifiDialog;
    private AlertDialog infoDialog;

    private WirelessEndpointResolver endpointResolver;
    private String currentWifiIp = null;
    private int currentWifiPort = -1;

    private boolean isSyncingSlider = false;
    private boolean isSyncingWirelessSlider = false;
    private boolean isWifiCallbackRegistered = false;
    private boolean isPermissionCmdExpandedByUser = false;
    private boolean isAutoBlockerCmdExpandedByUser = false;
    private boolean pendingScrollToWireless = false;

    private static final String STATE_PERM_CMD_EXPANDED = "state_perm_cmd_expanded";
    private static final String STATE_BLOCKER_CMD_EXPANDED = "state_blocker_cmd_expanded";

    private final ExecutorService exportExecutor = Executors.newSingleThreadExecutor();

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Runnable countdownRunnable = new Runnable() {
        @Override
        public void run() {
            updateAutoDisableCountdown();
            updateWirelessAutoDisableCountdown();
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
                syncEndpointDiscovery();
                updateUi();
                scheduleNextCountdownTickIfNeeded();
            });
        }

        @Override
        public void onLost(@NonNull Network network) {
            mainHandler.post(() -> {
                if (!AdbSettingsHelper.isWifiConnected(MainActivity.this)) {
                    WirelessEndpointResolver.clearCache();
                    currentWifiPort = -1;
                }
                syncEndpointDiscovery();
                updateUi();
                scheduleNextCountdownTickIfNeeded();
            });
        }

        @Override
        public void onCapabilitiesChanged(@NonNull Network network, @NonNull NetworkCapabilities networkCapabilities) {
            mainHandler.post(() -> {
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

        if (savedInstanceState != null) {
            isPermissionCmdExpandedByUser = savedInstanceState.getBoolean(STATE_PERM_CMD_EXPANDED, false);
            isAutoBlockerCmdExpandedByUser = savedInstanceState.getBoolean(STATE_BLOCKER_CMD_EXPANDED, false);
        }

        boolean isNightMode = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        WindowInsetsControllerCompat insetsController = WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        if (insetsController != null) {
            insetsController.setAppearanceLightStatusBars(!isNightMode);
            insetsController.setAppearanceLightNavigationBars(!isNightMode);
        }

        nestedScrollView = findViewById(R.id.nestedScrollView);

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.coordinatorLayout), (v, windowInsets) -> {
            Insets insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars());
            View toolbar = findViewById(R.id.toolbar);
            if (toolbar != null) {
                toolbar.setPadding(0, insets.top, 0, 0);
            }
            if (nestedScrollView != null) {
                nestedScrollView.setPadding(
                        nestedScrollView.getPaddingLeft(),
                        nestedScrollView.getPaddingTop(),
                        nestedScrollView.getPaddingRight(),
                        insets.bottom + (int) (32 * getResources().getDisplayMetrics().density)
                );
            }
            return WindowInsetsCompat.CONSUMED;
        });

        // Bind USB Views
        cardHero = findViewById(R.id.cardHero);
        cardIconSquircle = findViewById(R.id.cardIconSquircle);
        iconHeroAdb = findViewById(R.id.iconHeroAdb);
        textHeroTitle = findViewById(R.id.textHeroTitle);
        textHeroSubtitle = findViewById(R.id.textHeroSubtitle);
        switchHeroAdb = findViewById(R.id.switchHeroAdb);
        layoutHeroSubstrip = findViewById(R.id.layoutHeroSubstrip);
        iconHeroSubstrip = findViewById(R.id.iconHeroSubstrip);
        textHeroSubstrip = findViewById(R.id.textHeroSubstrip);

        cardAutoDisableContainer = findViewById(R.id.cardAutoDisableContainer);
        cardIconAutoDisable = findViewById(R.id.cardIconAutoDisable);
        iconAutoDisable = findViewById(R.id.iconAutoDisable);
        layoutAutoDisableHeader = findViewById(R.id.layoutAutoDisableHeader);
        switchAutoDisable = findViewById(R.id.switchAutoDisable);
        layoutAutoDisableDetails = findViewById(R.id.layoutAutoDisableDetails);
        sliderTimeout = findViewById(R.id.sliderTimeout);
        badgeTimeoutValue = findViewById(R.id.badgeTimeoutValue);
        textTimeoutValue = findViewById(R.id.textTimeoutValue);
        textAutoDisableStatus = findViewById(R.id.textAutoDisableStatus);

        // Bind Wireless Views
        cardWirelessHero = findViewById(R.id.cardWirelessHero);
        cardWirelessIconSquircle = findViewById(R.id.cardWirelessIconSquircle);
        iconWirelessHeroAdb = findViewById(R.id.iconWirelessHeroAdb);
        textWirelessHeroTitle = findViewById(R.id.textWirelessHeroTitle);
        textWirelessHeroSubtitle = findViewById(R.id.textWirelessHeroSubtitle);
        switchWirelessHeroAdb = findViewById(R.id.switchWirelessHeroAdb);
        layoutWirelessHeroSubstrip = findViewById(R.id.layoutWirelessHeroSubstrip);
        iconWirelessHeroSubstrip = findViewById(R.id.iconWirelessHeroSubstrip);
        textWirelessHeroSubstrip = findViewById(R.id.textWirelessHeroSubstrip);

        cardWirelessEndpoint = findViewById(R.id.cardWirelessEndpoint);
        textWirelessEndpoint = findViewById(R.id.textWirelessEndpoint);
        textWirelessEndpointSub = findViewById(R.id.textWirelessEndpointSub);
        btnWirelessCopy = findViewById(R.id.btnWirelessCopy);
        btnWirelessShare = findViewById(R.id.btnWirelessShare);
        btnWirelessPairSettings = findViewById(R.id.btnWirelessPairSettings);

        cardWirelessAutoDisableContainer = findViewById(R.id.cardWirelessAutoDisableContainer);
        cardIconWirelessAutoDisable = findViewById(R.id.cardIconWirelessAutoDisable);
        iconWirelessAutoDisable = findViewById(R.id.iconWirelessAutoDisable);
        layoutWirelessAutoDisableHeader = findViewById(R.id.layoutWirelessAutoDisableHeader);
        switchWirelessAutoDisable = findViewById(R.id.switchWirelessAutoDisable);
        layoutWirelessAutoDisableDetails = findViewById(R.id.layoutWirelessAutoDisableDetails);
        sliderWirelessTimeout = findViewById(R.id.sliderWirelessTimeout);
        badgeWirelessTimeoutValue = findViewById(R.id.badgeWirelessTimeoutValue);
        textWirelessTimeoutValue = findViewById(R.id.textWirelessTimeoutValue);
        textWirelessAutoDisableStatus = findViewById(R.id.textWirelessAutoDisableStatus);

        // Bind Shared Status Views
        textSectionStatus = findViewById(R.id.textSectionStatus);
        badgeAllReady = findViewById(R.id.badgeAllReady);
        iconPermission = findViewById(R.id.iconPermission);
        textPermissionStatus = findViewById(R.id.textPermissionStatus);
        badgePermission = findViewById(R.id.badgePermission);
        textBadgePermission = findViewById(R.id.textBadgePermission);

        iconAutoBlocker = findViewById(R.id.iconAutoBlocker);
        textAutoBlockerStatus = findViewById(R.id.textAutoBlockerStatus);
        badgeAutoBlocker = findViewById(R.id.badgeAutoBlocker);
        textBadgeAutoBlocker = findViewById(R.id.textBadgeAutoBlocker);

        cardNotificationContainer = findViewById(R.id.cardNotificationContainer);
        iconNotification = findViewById(R.id.iconNotification);
        textNotificationStatus = findViewById(R.id.textNotificationStatus);
        badgeNotification = findViewById(R.id.badgeNotification);
        textBadgeNotification = findViewById(R.id.textBadgeNotification);

        if (cardNotificationContainer != null) {
            cardNotificationContainer.setOnClickListener(v -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    if (shouldShowRequestPermissionRationale(android.Manifest.permission.POST_NOTIFICATIONS)) {
                        requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 101);
                    } else {
                        try {
                            Intent intent = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
                            intent.putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName());
                            startActivity(intent);
                        } catch (Exception e) {
                            requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 101);
                        }
                    }
                }
            });
        }

        layoutPermissionCommand = findViewById(R.id.layoutPermissionCommand);
        layoutAutoBlockerCommand = findViewById(R.id.layoutAutoBlockerCommand);
        layoutExportScriptSection = findViewById(R.id.layoutExportScriptSection);
        textExportScriptLabel = findViewById(R.id.textExportScriptLabel);

        btnMainCopyFreeze = findViewById(R.id.btnMainCopyFreeze);
        btnMainShareFreeze = findViewById(R.id.btnMainShareFreeze);
        btnMainHelpFreeze = findViewById(R.id.btnMainHelpFreeze);
        btnMainCopyGrant = findViewById(R.id.btnMainCopyGrant);
        btnMainShareGrant = findViewById(R.id.btnMainShareGrant);
        btnMainHelpGrant = findViewById(R.id.btnMainHelpGrant);

        if (switchHeroAdb != null) switchHeroAdb.setThumbIconDrawable(null);
        if (switchAutoDisable != null) switchAutoDisable.setThumbIconDrawable(null);
        if (switchWirelessHeroAdb != null) switchWirelessHeroAdb.setThumbIconDrawable(null);
        if (switchWirelessAutoDisable != null) switchWirelessAutoDisable.setThumbIconDrawable(null);

        applyHeroSwitchPalettes();

        // Optional tap on completed status cards to inspect commands
        cardPermissionContainer = findViewById(R.id.cardPermissionContainer);
        if (cardPermissionContainer != null) {
            cardPermissionContainer.setOnClickListener(v -> {
                if (AdbSettingsHelper.hasSecureSettingsPermission(this)) {
                    isPermissionCmdExpandedByUser = !isPermissionCmdExpandedByUser;
                    updateUi();
                }
            });
        }

        cardAutoBlockerContainer = findViewById(R.id.cardAutoBlockerContainer);
        if (cardAutoBlockerContainer != null) {
            cardAutoBlockerContainer.setOnClickListener(v -> {
                if (getAutoBlockerState(this) != AUTO_BLOCKER_ACTIVE) {
                    isAutoBlockerCmdExpandedByUser = !isAutoBlockerCmdExpandedByUser;
                    updateUi();
                }
            });
        }

        // USB Auto-Disable Listeners
        if (layoutAutoDisableHeader != null) {
            layoutAutoDisableHeader.setOnClickListener(v -> {
                if (switchAutoDisable != null) {
                    switchAutoDisable.toggle();
                }
            });
        }

        if (sliderTimeout != null) {
            sliderTimeout.setLabelFormatter(value -> {
                int idx = Math.round(value);
                int mins = AutoDisableManager.getTimeoutForIndex(idx);
                return AutoDisableManager.formatTimeoutShort(mins);
            });

            sliderTimeout.addOnChangeListener((slider, value, fromUser) -> {
                int idx = Math.round(value);
                int mins = AutoDisableManager.getTimeoutForIndex(idx);
                if (textTimeoutValue != null) {
                    textTimeoutValue.setText(AutoDisableManager.formatTimeout(mins));
                }
                if (fromUser && !isSyncingSlider) {
                    AutoDisableManager.setTimeoutMinutes(this, mins);
                    updateAutoDisableCountdown();
                }
            });
        }

        // Wireless Auto-Disable Listeners
        View btnWirelessAutoLockHelp = findViewById(R.id.btnWirelessAutoLockHelp);
        if (btnWirelessAutoLockHelp != null) {
            btnWirelessAutoLockHelp.setOnClickListener(v -> showWirelessAutoLockHelpDialog());
        }

        if (layoutWirelessAutoDisableHeader != null) {
            layoutWirelessAutoDisableHeader.setOnClickListener(v -> {
                if (switchWirelessAutoDisable != null && switchWirelessAutoDisable.isEnabled()) {
                    switchWirelessAutoDisable.toggle();
                }
            });
        }

        if (sliderWirelessTimeout != null) {
            sliderWirelessTimeout.setLabelFormatter(value -> {
                int idx = Math.round(value);
                int mins = WirelessAutoDisableManager.getTimeoutForIndex(idx);
                return WirelessAutoDisableManager.formatTimeoutShort(mins);
            });

            sliderWirelessTimeout.addOnChangeListener((slider, value, fromUser) -> {
                int idx = Math.round(value);
                int mins = WirelessAutoDisableManager.getTimeoutForIndex(idx);
                if (textWirelessTimeoutValue != null) {
                    textWirelessTimeoutValue.setText(WirelessAutoDisableManager.formatTimeout(mins));
                }
                if (fromUser && !isSyncingWirelessSlider) {
                    WirelessAutoDisableManager.setTimeoutMinutes(this, mins);
                    updateWirelessAutoDisableCountdown();
                }
            });
        }

        // Hero Master Switch Listeners
        if (cardHero != null) {
            cardHero.setOnClickListener(v -> handleUsbToggleClick());
        }
        if (cardWirelessHero != null) {
            cardWirelessHero.setOnClickListener(v -> handleWirelessToggleClick());
        }

        // Wireless Endpoint Action Pill [ Copy | Share | Pair/Settings ]
        if (btnWirelessCopy != null) {
            btnWirelessCopy.setOnClickListener(v -> {
                String cmd = getWirelessConnectCommand();
                if (cmd != null) {
                    copyToClipboard(cmd, "Copied: " + cmd);
                } else {
                    showSnackbar("Waiting for Wi-Fi IP address...");
                }
            });
        }

        if (btnWirelessShare != null) {
            btnWirelessShare.setOnClickListener(v -> {
                String cmd = getWirelessConnectCommand();
                if (cmd != null) {
                    shareText(cmd, "Share ADB Connect Command to PC");
                } else {
                    showSnackbar("Waiting for Wi-Fi IP address...");
                }
            });
        }

        if (btnWirelessPairSettings != null) {
            btnWirelessPairSettings.setOnClickListener(v -> AdbSettingsHelper.openWirelessDebuggingSettings(this));
        }

        // Setup Action Listeners
        btnMainCopyFreeze.setOnClickListener(v -> copyToClipboard(CMD_FREEZE, "Freeze command copied"));
        btnMainShareFreeze.setOnClickListener(v -> shareText(CMD_FREEZE, "Share Freeze Command to PC"));
        if (btnMainHelpFreeze != null) {
            btnMainHelpFreeze.setOnClickListener(v -> showAutoBlockerHelpDialog());
        }

        btnMainCopyGrant.setOnClickListener(v -> copyToClipboard(CMD_GRANT, "Grant command copied"));
        btnMainShareGrant.setOnClickListener(v -> shareText(CMD_GRANT, "Share Grant Command to PC"));
        if (btnMainHelpGrant != null) {
            btnMainHelpGrant.setOnClickListener(v -> showPermissionHelpDialog());
        }

        View btnMainExportScript = findViewById(R.id.btnMainExportScript);
        if (btnMainExportScript != null) {
            btnMainExportScript.setOnClickListener(v -> {
                if (isAutoBlockerSupported(this)) {
                    exportBatchFile("setup_debugport.bat", BAT_SETUP_SCRIPT, v);
                } else {
                    exportBatchFile("grant_permission.bat", BAT_GRANT_SCRIPT, v);
                }
            });
        }

        View btnMainExportScriptHelp = findViewById(R.id.btnMainExportScriptHelp);
        if (btnMainExportScriptHelp != null) {
            btnMainExportScriptHelp.setOnClickListener(v -> showScriptHelpDialog());
        }

        // Endpoint mDNS Resolver (foreground-only)
        endpointResolver = new WirelessEndpointResolver(this, (ipAddress, port) -> {
            currentWifiIp = ipAddress;
            currentWifiPort = port;
            updateWirelessEndpointUi();
        });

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
                boolean on = AdbSettingsHelper.isWirelessAdbEnabled(MainActivity.this);
                if (!on) {
                    currentWifiPort = -1;
                    WirelessEndpointResolver.clearCache();
                }
                WirelessAutoDisableManager.updateAutoDisableState(MainActivity.this, false);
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
        outState.putBoolean(STATE_PERM_CMD_EXPANDED, isPermissionCmdExpandedByUser);
        outState.putBoolean(STATE_BLOCKER_CMD_EXPANDED, isAutoBlockerCmdExpandedByUser);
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

        boolean focusWireless = "wireless".equals(intent.getStringExtra("FOCUS_SECTION"));
        intent.removeExtra("FOCUS_SECTION");
        if (!focusWireless && TileService.ACTION_QS_TILE_PREFERENCES.equals(intent.getAction())) {
            ComponentName cn = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                    ? intent.getParcelableExtra(Intent.EXTRA_COMPONENT_NAME, ComponentName.class)
                    : intent.getParcelableExtra(Intent.EXTRA_COMPONENT_NAME);
            if (cn != null && WirelessDebugTileService.class.getName().equals(cn.getClassName())) {
                focusWireless = true;
            }
        }

        if (focusWireless) {
            pendingScrollToWireless = true;
        }
    }

    private void scrollToWirelessIfPending() {
        if (!pendingScrollToWireless) return;
        pendingScrollToWireless = false;
        if (nestedScrollView != null && cardWirelessHero != null) {
            nestedScrollView.post(() ->
                    nestedScrollView.smoothScrollTo(0, Math.max(0, cardWirelessHero.getTop() - 24)));
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        WirelessAutoDisableManager.registerResumedActivity(this);
        getContentResolver().registerContentObserver(
                Settings.Global.getUriFor(Settings.Global.ADB_ENABLED),
                false,
                adbObserver
        );
        if (AdbSettingsHelper.isWirelessAdbSupported()) {
            getContentResolver().registerContentObserver(
                    Settings.Global.getUriFor(AdbSettingsHelper.SETTING_ADB_WIFI_ENABLED),
                    false,
                    wirelessAdbObserver
            );
        }
        getContentResolver().registerContentObserver(
                Settings.Secure.getUriFor("rampart_main_switch_enabled"),
                false,
                autoBlockerObserver
        );

        IntentFilter filter = new IntentFilter();
        filter.addAction(Intent.ACTION_POWER_CONNECTED);
        filter.addAction(Intent.ACTION_POWER_DISCONNECTED);
        filter.addAction("android.hardware.usb.action.USB_STATE");
        ContextCompat.registerReceiver(this, usbHardwareReceiver, filter, ContextCompat.RECEIVER_EXPORTED);

        registerWifiCallback();
        syncEndpointDiscovery();

        AdbControlProvider.setTimerResetListener(() -> mainHandler.post(() -> {
            updateAutoDisableCountdown();
            updateWirelessAutoDisableCountdown();
            scheduleNextCountdownTickIfNeeded();
        }));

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
        exportExecutor.shutdown();
        if (permissionBottomSheet != null && permissionBottomSheet.isShowing()) {
            permissionBottomSheet.dismiss();
        }
        permissionBottomSheet = null;
        if (untrustedWifiDialog != null && untrustedWifiDialog.isShowing()) {
            untrustedWifiDialog.dismiss();
        }
        untrustedWifiDialog = null;
        if (infoDialog != null && infoDialog.isShowing()) {
            infoDialog.dismiss();
        }
        infoDialog = null;
        super.onDestroy();
    }

    @Override
    protected void onPause() {
        super.onPause();
        WirelessAutoDisableManager.unregisterResumedActivity(this);
        getContentResolver().unregisterContentObserver(adbObserver);
        if (AdbSettingsHelper.isWirelessAdbSupported()) {
            getContentResolver().unregisterContentObserver(wirelessAdbObserver);
        }
        getContentResolver().unregisterContentObserver(autoBlockerObserver);

        mainHandler.removeCallbacks(countdownRunnable);
        AdbControlProvider.setTimerResetListener(null);

        if (endpointResolver != null) {
            endpointResolver.stop();
        }

        unregisterWifiCallback();

        try {
            unregisterReceiver(usbHardwareReceiver);
        } catch (Exception ignored) {
        }
    }

    private void registerWifiCallback() {
        if (isWifiCallbackRegistered) return;
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm != null) {
                NetworkRequest request = new NetworkRequest.Builder()
                        .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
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

    private void syncEndpointDiscovery() {
        if (endpointResolver == null) return;
        if (AdbSettingsHelper.isWirelessAdbEnabled(this) && AdbSettingsHelper.isWifiConnected(this)) {
            currentWifiIp = AdbSettingsHelper.getWifiIpv4Address(this);
            int cachedPort = WirelessEndpointResolver.getCachedPort();
            if (cachedPort > 0 && currentWifiIp != null && currentWifiIp.equals(WirelessEndpointResolver.getCachedIp())) {
                currentWifiPort = cachedPort;
            }
            endpointResolver.start();
        } else {
            endpointResolver.stop();
            currentWifiIp = AdbSettingsHelper.getWifiIpv4Address(this);
            currentWifiPort = -1;
        }
        updateWirelessEndpointUi();
    }

    private String getWirelessConnectCommand() {
        String ip = currentWifiIp != null ? currentWifiIp : AdbSettingsHelper.getWifiIpv4Address(this);
        if (ip == null) return null;
        if (ip.contains(":") && !ip.startsWith("[")) {
            int scopeIdx = ip.indexOf('%');
            if (scopeIdx > 0) ip = ip.substring(0, scopeIdx);
            ip = "[" + ip + "]";
        }
        if (currentWifiPort > 0) {
            return "adb connect " + ip + ":" + currentWifiPort;
        }
        return "adb connect " + ip;
    }

    private void applyHeroSwitchPalettes() {
        int colorSurfaceContainerHighest = MaterialColors.getColor(this, com.google.android.material.R.attr.colorSurfaceContainerHighest, 0);
        int colorOutline = MaterialColors.getColor(this, com.google.android.material.R.attr.colorOutline, 0);
        int colorOutlineVariant = MaterialColors.getColor(this, com.google.android.material.R.attr.colorOutlineVariant, 0);

        int usbAccent = ContextCompat.getColor(this, R.color.usb_accent);
        int onUsbAccent = ContextCompat.getColor(this, R.color.on_usb_accent);
        int wirelessAccent = ContextCompat.getColor(this, R.color.wireless_accent);
        int onWirelessAccent = ContextCompat.getColor(this, R.color.on_wireless_accent);

        applySwitchAccent(switchHeroAdb, usbAccent, onUsbAccent,
                colorSurfaceContainerHighest, colorOutlineVariant, colorOutline);
        applySwitchAccent(switchWirelessHeroAdb, wirelessAccent, onWirelessAccent,
                colorSurfaceContainerHighest, colorOutlineVariant, colorOutline);
    }

    private void applySwitchAccent(@androidx.annotation.Nullable MaterialSwitch sw,
                                   int accent, int onAccent,
                                   int surfaceHighest, int outlineVariant, int outline) {
        if (sw == null) return;
        int[][] switchStates = new int[][]{
                new int[]{android.R.attr.state_checked},
                new int[]{-android.R.attr.state_checked}
        };
        sw.setTrackTintList(new ColorStateList(switchStates, new int[]{accent, surfaceHighest}));
        sw.setTrackDecorationTintList(new ColorStateList(switchStates, new int[]{accent, outlineVariant}));
        sw.setThumbTintList(new ColorStateList(switchStates, new int[]{onAccent, outline}));
    }

    private void applySliderAccent(@androidx.annotation.Nullable Slider slider,
                                   int accent, int onAccent, int accentContainer) {
        if (slider == null) return;
        slider.setThumbTintList(ColorStateList.valueOf(accent));
        slider.setTrackActiveTintList(ColorStateList.valueOf(accent));
        slider.setTrackInactiveTintList(ColorStateList.valueOf(accentContainer));
        slider.setTickActiveTintList(ColorStateList.valueOf(onAccent));
        slider.setTickInactiveTintList(ColorStateList.valueOf(accent));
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
            Snackbar.make(findViewById(R.id.coordinatorLayout),
                            "Connect to a Wi-Fi network first", Snackbar.LENGTH_LONG)
                    .setAction("WI-FI", v -> AdbSettingsHelper.openWifiSettings(this))
                    .show();
            return;
        }

        boolean targetState = !isWirelessOn;
        WirelessAutoDisableManager.cancelEnableVerification();

        try {
            AdbSettingsHelper.setWirelessAdbEnabled(this, targetState);
            if (!targetState) {
                currentWifiPort = -1;
                WirelessEndpointResolver.clearCache();
            }
            WirelessAutoDisableManager.updateAutoDisableState(this, targetState);
            syncEndpointDiscovery();
            showSnackbar(targetState ? "Wireless Debugging Enabled" : "Wireless Debugging Disabled");
        } catch (SecurityException e) {
            showPermissionBottomSheet();
            return;
        }

        updateUi();

        if (targetState) {
            WirelessAutoDisableManager.scheduleEnableVerification(this, false);
        }
    }

    void onWirelessEnableRevertedByOs() {
        currentWifiPort = -1;
        syncEndpointDiscovery();
        updateUi();
        showUntrustedWifiDialog();
    }

    private void showUntrustedWifiDialog() {
        if (isFinishing() || isDestroyed()) return;
        if (untrustedWifiDialog != null && untrustedWifiDialog.isShowing()) {
            return;
        }

        CharSequence msg = HtmlCompat.fromHtml(
                "Android automatically turned Wireless Debugging back off because this Wi-Fi network has not been authorized yet.<br><br>" +
                "Open <b>System Wireless Debugging</b> once on this Wi-Fi network and tap <b>Allow</b> (check <i>Always allow on this network</i> for 1-tap Quick Settings toggling).",
                HtmlCompat.FROM_HTML_MODE_LEGACY
        );

        untrustedWifiDialog = new MaterialAlertDialogBuilder(this)
                .setIcon(R.drawable.ic_qs_wireless_adb)
                .setTitle("Authorize This Wi-Fi Network")
                .setMessage(msg)
                .setPositiveButton("Open Settings", (d, w) -> AdbSettingsHelper.openWirelessDebuggingSettings(this))
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 101);
            }
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == 101) {
            updateUi();
        }
    }

    private void showPermissionBottomSheet() {
        if (permissionBottomSheet != null && permissionBottomSheet.isShowing()) {
            return;
        }

        permissionBottomSheet = new BottomSheetDialog(this);
        permissionBottomSheet.setContentView(R.layout.bottom_sheet_permission);

        MaterialButton btnOpenDevSettings = permissionBottomSheet.findViewById(R.id.btnOpenDevSettings);
        View btnSheetCopy = permissionBottomSheet.findViewById(R.id.btnSheetCopy);
        View btnSheetShare = permissionBottomSheet.findViewById(R.id.btnSheetShare);
        View btnSheetHelp = permissionBottomSheet.findViewById(R.id.btnSheetHelp);
        MaterialButton btnSheetExportBat = permissionBottomSheet.findViewById(R.id.btnSheetExportBat);

        if (btnOpenDevSettings != null) {
            btnOpenDevSettings.setOnClickListener(v -> {
                openDeveloperOptions();
                permissionBottomSheet.dismiss();
            });
        }

        if (btnSheetCopy != null) {
            btnSheetCopy.setOnClickListener(v -> copyToClipboard(CMD_GRANT, "Grant command copied"));
        }

        if (btnSheetShare != null) {
            btnSheetShare.setOnClickListener(v -> shareText(CMD_GRANT, "Share ADB Command to PC"));
        }

        if (btnSheetHelp != null) {
            btnSheetHelp.setOnClickListener(v -> showPermissionHelpDialog());
        }

        if (btnSheetExportBat != null) {
            boolean autoBlockerSupported = isAutoBlockerSupported(this);
            btnSheetExportBat.setText(autoBlockerSupported
                    ? "Export setup_debugport.bat"
                    : "Export grant_permission.bat");
            btnSheetExportBat.setOnClickListener(v -> {
                permissionBottomSheet.dismiss();
                if (autoBlockerSupported) {
                    exportBatchFile("setup_debugport.bat", BAT_SETUP_SCRIPT, null);
                } else {
                    exportBatchFile("grant_permission.bat", BAT_GRANT_SCRIPT, null);
                }
            });
        }

        permissionBottomSheet.show();
    }

    private void openDeveloperOptions() {
        try {
            Intent intent = new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS);
            intent.putExtra(":settings:fragment_args_key", "enable_adb");
            Bundle bundle = new Bundle();
            bundle.putString(":settings:fragment_args_key", "enable_adb");
            intent.putExtra(":settings:show_fragment_args", bundle);
            startActivity(intent);
        } catch (Exception e) {
            try {
                startActivity(new Intent(Settings.ACTION_SETTINGS));
            } catch (Exception ignored) {
            }
        }
    }

    private void updateUi() {
        boolean isUsbAdbOn = AdbSettingsHelper.isUsbAdbEnabled(this);
        boolean isWirelessSupported = AdbSettingsHelper.isWirelessAdbSupported();
        boolean isWirelessAdbOn = AdbSettingsHelper.isWirelessAdbEnabled(this);
        boolean isWifiConnected = AdbSettingsHelper.isWifiConnected(this);
        boolean hasPermission = AdbSettingsHelper.hasSecureSettingsPermission(this);
        int blockerState = getAutoBlockerState(this);
        boolean autoBlockerSupported = (blockerState != AUTO_BLOCKER_NOT_SUPPORTED);
        boolean isAutoBlockerOn = (blockerState == AUTO_BLOCKER_ACTIVE);
        boolean isUsbAutoLock = AutoDisableManager.isAutoDisableEnabled(this);
        boolean isWifiAutoLock = WirelessAutoDisableManager.isAutoDisableEnabled(this);
        boolean notificationsEnabled = NotificationManagerCompat.from(this).areNotificationsEnabled();
        boolean notificationWarningNeeded = (isUsbAutoLock || isWifiAutoLock) && !notificationsEnabled;
        boolean allSystemsReady = hasPermission && !isAutoBlockerOn && !notificationWarningNeeded;

        // M3 System Tokens (Status & Calm Secondary Sub-Controls)
        int colorPrimary = MaterialColors.getColor(this, com.google.android.material.R.attr.colorPrimary, 0);
        int colorPrimaryContainer = MaterialColors.getColor(this, com.google.android.material.R.attr.colorPrimaryContainer, 0);
        int colorOnPrimaryContainer = MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnPrimaryContainer, 0);

        int colorSecondary = MaterialColors.getColor(this, com.google.android.material.R.attr.colorSecondary, 0);
        int colorOnSecondary = MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSecondary, 0);
        int colorSecondaryContainer = MaterialColors.getColor(this, com.google.android.material.R.attr.colorSecondaryContainer, 0);
        int colorOnSecondaryContainer = MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSecondaryContainer, 0);

        // Semantic Transport Palettes (Option D: USB-3.0 Cobalt Blue + RF Spectrum Violet)
        int usbAccent = ContextCompat.getColor(this, R.color.usb_accent);
        int onUsbAccent = ContextCompat.getColor(this, R.color.on_usb_accent);
        int usbAccentContainer = ContextCompat.getColor(this, R.color.usb_accent_container);
        int onUsbAccentContainer = ContextCompat.getColor(this, R.color.on_usb_accent_container);

        int wirelessAccent = ContextCompat.getColor(this, R.color.wireless_accent);
        int onWirelessAccent = ContextCompat.getColor(this, R.color.on_wireless_accent);
        int wirelessAccentContainer = ContextCompat.getColor(this, R.color.wireless_accent_container);
        int onWirelessAccentContainer = ContextCompat.getColor(this, R.color.on_wireless_accent_container);

        int colorSurfaceContainerHigh = MaterialColors.getColor(this, com.google.android.material.R.attr.colorSurfaceContainerHigh, 0);
        int colorSurfaceContainerHighest = MaterialColors.getColor(this, com.google.android.material.R.attr.colorSurfaceContainerHighest, 0);
        int colorOutline = MaterialColors.getColor(this, com.google.android.material.R.attr.colorOutline, 0);
        int colorOutlineVariant = MaterialColors.getColor(this, com.google.android.material.R.attr.colorOutlineVariant, 0);

        int colorOnSurface = MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurface, 0);
        int colorOnSurfaceVariant = MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurfaceVariant, 0);

        int colorError = MaterialColors.getColor(this, com.google.android.material.R.attr.colorError, 0);
        int colorErrorContainer = MaterialColors.getColor(this, com.google.android.material.R.attr.colorErrorContainer, 0);
        int colorOnErrorContainer = MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnErrorContainer, 0);

        // 1. USB Hero Card State (USB-3.0 Cobalt Blue Accent)
        if (switchHeroAdb != null) {
            switchHeroAdb.setChecked(isUsbAdbOn);
        }

        if (isUsbAdbOn) {
            cardHero.setCardBackgroundColor(usbAccentContainer);
            textHeroTitle.setTextColor(onUsbAccentContainer);
            textHeroSubtitle.setTextColor(onUsbAccentContainer);
            textHeroTitle.setText("USB Debugging");
            textHeroSubtitle.setText("On • Physical port open for ADB");

            cardIconSquircle.setCardBackgroundColor(usbAccent);
            iconHeroAdb.setColorFilter(onUsbAccent);

            if (layoutHeroSubstrip != null) {
                layoutHeroSubstrip.setVisibility(View.VISIBLE);
                if (allSystemsReady) {
                    iconHeroSubstrip.setImageResource(R.drawable.ic_check_circle);
                    iconHeroSubstrip.setColorFilter(onUsbAccentContainer);
                    textHeroSubstrip.setText("Tile is armed and ready in Quick Settings");
                    textHeroSubstrip.setTextColor(onUsbAccentContainer);
                } else {
                    iconHeroSubstrip.setImageResource(R.drawable.ic_error_outline);
                    iconHeroSubstrip.setColorFilter(onUsbAccentContainer);
                    textHeroSubstrip.setText("Action required before QS tile can work");
                    textHeroSubstrip.setTextColor(onUsbAccentContainer);
                }
            }
        } else {
            cardHero.setCardBackgroundColor(colorSurfaceContainerHigh);
            textHeroTitle.setTextColor(colorOnSurface);
            textHeroSubtitle.setTextColor(colorOnSurfaceVariant);
            textHeroTitle.setText("USB Debugging");
            textHeroSubtitle.setText("Off • Physical port is secure");

            cardIconSquircle.setCardBackgroundColor(colorSurfaceContainerHighest);
            iconHeroAdb.setColorFilter(colorOnSurfaceVariant);

            if (layoutHeroSubstrip != null) {
                layoutHeroSubstrip.setVisibility(View.VISIBLE);
                if (allSystemsReady) {
                    iconHeroSubstrip.setImageResource(R.drawable.ic_check_circle);
                    iconHeroSubstrip.setColorFilter(colorSecondary);
                    textHeroSubstrip.setText("Tap switch or QS tile to enable debugging");
                    textHeroSubstrip.setTextColor(colorOnSurfaceVariant);
                } else {
                    iconHeroSubstrip.setImageResource(R.drawable.ic_error_outline);
                    iconHeroSubstrip.setColorFilter(colorError);
                    textHeroSubstrip.setText("Setup required before enabling QS tile");
                    textHeroSubstrip.setTextColor(colorOnSurfaceVariant);
                }
            }
        }

        // 2. Wireless Hero Card & Endpoint Segment State (RF Spectrum Violet Accent)
        updateWirelessSectionUi(isWirelessSupported, isWirelessAdbOn, isWifiConnected, allSystemsReady,
                wirelessAccent, onWirelessAccent, wirelessAccentContainer, onWirelessAccentContainer,
                colorSecondary, colorSurfaceContainerHigh, colorSurfaceContainerHighest,
                colorOnSurface, colorOnSurfaceVariant, colorError, colorOnErrorContainer);

        // 3. Permission Status Item
        if (hasPermission) {
            iconPermission.setImageResource(R.drawable.ic_check_circle);
            iconPermission.setColorFilter(colorPrimary);
            textPermissionStatus.setText("Authorized for USB & Wireless tiles");
            badgePermission.setCardBackgroundColor(colorPrimaryContainer);
            textBadgePermission.setTextColor(colorOnPrimaryContainer);
            textBadgePermission.setText("Granted");
            if (cardPermissionContainer != null) {
                cardPermissionContainer.setClickable(true);
                cardPermissionContainer.setFocusable(true);
            }
            if (layoutPermissionCommand != null) {
                layoutPermissionCommand.setVisibility(isPermissionCmdExpandedByUser ? View.VISIBLE : View.GONE);
            }
        } else {
            isPermissionCmdExpandedByUser = false;
            iconPermission.setImageResource(R.drawable.ic_error_outline);
            iconPermission.setColorFilter(colorError);
            textPermissionStatus.setText("WRITE_SECURE_SETTINGS missing");
            badgePermission.setCardBackgroundColor(colorErrorContainer);
            textBadgePermission.setTextColor(colorOnErrorContainer);
            textBadgePermission.setText("Missing");
            if (cardPermissionContainer != null) {
                cardPermissionContainer.setClickable(false);
                cardPermissionContainer.setFocusable(false);
            }
            if (layoutPermissionCommand != null) {
                layoutPermissionCommand.setVisibility(View.VISIBLE);
            }
        }

        // 4. Samsung Auto Blocker Item & Notifications Warning
        boolean hasCardBelowPermission = autoBlockerSupported || notificationWarningNeeded;
        if (cardPermissionContainer != null) {
            int shapeOverlay = hasCardBelowPermission
                    ? R.style.ShapeAppearanceOverlay_DebugPort_SegmentTop
                    : R.style.ShapeAppearanceOverlay_DebugPort_SegmentSingle;
            cardPermissionContainer.setShapeAppearanceModel(
                    ShapeAppearanceModel.builder(this, 0, shapeOverlay).build()
            );
            ViewGroup.LayoutParams lp = cardPermissionContainer.getLayoutParams();
            if (lp instanceof ViewGroup.MarginLayoutParams) {
                float density = getResources().getDisplayMetrics().density;
                ((ViewGroup.MarginLayoutParams) lp).bottomMargin = Math.round((hasCardBelowPermission ? 2 : 12) * density);
                cardPermissionContainer.setLayoutParams(lp);
            }
        }

        if (textExportScriptLabel != null) {
            textExportScriptLabel.setText(autoBlockerSupported
                    ? "Export 1-Click Setup Script (.bat)"
                    : "Export Permission Script (.bat)");
        }

        if (!autoBlockerSupported) {
            if (cardAutoBlockerContainer != null) {
                cardAutoBlockerContainer.setVisibility(View.GONE);
            }
        } else {
            if (cardAutoBlockerContainer != null) {
                cardAutoBlockerContainer.setVisibility(View.VISIBLE);
                int blockerOverlay = notificationWarningNeeded
                        ? R.style.ShapeAppearanceOverlay_DebugPort_SegmentMiddle
                        : R.style.ShapeAppearanceOverlay_DebugPort_SegmentBottom;
                cardAutoBlockerContainer.setShapeAppearanceModel(
                        ShapeAppearanceModel.builder(this, 0, blockerOverlay).build()
                );
                ViewGroup.LayoutParams lp = cardAutoBlockerContainer.getLayoutParams();
                if (lp instanceof ViewGroup.MarginLayoutParams) {
                    float density = getResources().getDisplayMetrics().density;
                    ((ViewGroup.MarginLayoutParams) lp).bottomMargin = Math.round((notificationWarningNeeded ? 2 : 12) * density);
                    cardAutoBlockerContainer.setLayoutParams(lp);
                }
            }
            if (blockerState == AUTO_BLOCKER_ACTIVE) {
                isAutoBlockerCmdExpandedByUser = false;
                iconAutoBlocker.setImageResource(R.drawable.ic_error_outline);
                iconAutoBlocker.setColorFilter(colorError);
                textAutoBlockerStatus.setText("May block developer debugging");
                badgeAutoBlocker.setCardBackgroundColor(colorErrorContainer);
                textBadgeAutoBlocker.setTextColor(colorOnErrorContainer);
                textBadgeAutoBlocker.setText("Active");
                if (cardAutoBlockerContainer != null) {
                    cardAutoBlockerContainer.setClickable(false);
                    cardAutoBlockerContainer.setFocusable(false);
                }
                if (layoutAutoBlockerCommand != null) {
                    layoutAutoBlockerCommand.setVisibility(View.VISIBLE);
                }
            } else if (blockerState == AUTO_BLOCKER_OFF_SETTINGS) {
                iconAutoBlocker.setImageResource(R.drawable.ic_check_circle);
                iconAutoBlocker.setColorFilter(colorSecondary);
                textAutoBlockerStatus.setText("Safe for ADB debugging (Unfrozen)");
                badgeAutoBlocker.setCardBackgroundColor(colorSecondaryContainer);
                textBadgeAutoBlocker.setTextColor(colorOnSecondaryContainer);
                textBadgeAutoBlocker.setText("Off in Settings");
                if (cardAutoBlockerContainer != null) {
                    cardAutoBlockerContainer.setClickable(true);
                    cardAutoBlockerContainer.setFocusable(true);
                }
                if (layoutAutoBlockerCommand != null) {
                    layoutAutoBlockerCommand.setVisibility(isAutoBlockerCmdExpandedByUser ? View.VISIBLE : View.GONE);
                }
            } else {
                iconAutoBlocker.setImageResource(R.drawable.ic_check_circle);
                iconAutoBlocker.setColorFilter(colorPrimary);
                textAutoBlockerStatus.setText("Safe for ADB debugging (Frozen)");
                badgeAutoBlocker.setCardBackgroundColor(colorPrimaryContainer);
                textBadgeAutoBlocker.setTextColor(colorOnPrimaryContainer);
                textBadgeAutoBlocker.setText("Frozen");
                if (cardAutoBlockerContainer != null) {
                    cardAutoBlockerContainer.setClickable(true);
                    cardAutoBlockerContainer.setFocusable(true);
                }
                if (layoutAutoBlockerCommand != null) {
                    layoutAutoBlockerCommand.setVisibility(isAutoBlockerCmdExpandedByUser ? View.VISIBLE : View.GONE);
                }
            }
        }

        // 4B. Notification Permission Item
        if (cardNotificationContainer != null) {
            if (notificationWarningNeeded) {
                cardNotificationContainer.setVisibility(View.VISIBLE);
                int notifOverlay = R.style.ShapeAppearanceOverlay_DebugPort_SegmentBottom;
                cardNotificationContainer.setShapeAppearanceModel(
                        ShapeAppearanceModel.builder(this, 0, notifOverlay).build()
                );
                iconNotification.setImageResource(R.drawable.ic_error_outline);
                iconNotification.setColorFilter(colorError);
                badgeNotification.setCardBackgroundColor(colorErrorContainer);
                textBadgeNotification.setTextColor(colorOnErrorContainer);
                textBadgeNotification.setText("Enable");
            } else {
                cardNotificationContainer.setVisibility(View.GONE);
            }
        }

        // 5. Overall Setup / All Ready State
        if (allSystemsReady) {
            if (badgeAllReady != null) badgeAllReady.setVisibility(View.VISIBLE);
            if (layoutExportScriptSection != null) layoutExportScriptSection.setVisibility(View.GONE);
            if (textSectionStatus != null) textSectionStatus.setText("Device Status");
        } else {
            if (badgeAllReady != null) badgeAllReady.setVisibility(View.GONE);
            if (layoutExportScriptSection != null) layoutExportScriptSection.setVisibility(hasPermission ? View.GONE : View.VISIBLE);
            if (textSectionStatus != null) textSectionStatus.setText("Device Status & Actions");
        }

        // 6. Calm Auto-Lock UIs (Muted Secondary at rest; Semantic Blue / Violet when port is ON)
        int usbSubAccent = isUsbAdbOn ? usbAccent : colorSecondary;
        int usbSubOnAccent = isUsbAdbOn ? onUsbAccent : colorOnSecondary;
        int usbSubContainer = isUsbAdbOn ? usbAccentContainer : colorSecondaryContainer;
        int usbSubOnContainer = isUsbAdbOn ? onUsbAccentContainer : colorOnSecondaryContainer;

        int wifiSubAccent = isWirelessAdbOn ? wirelessAccent : colorSecondary;
        int wifiSubOnAccent = isWirelessAdbOn ? onWirelessAccent : colorOnSecondary;
        int wifiSubContainer = isWirelessAdbOn ? wirelessAccentContainer : colorSecondaryContainer;
        int wifiSubOnContainer = isWirelessAdbOn ? onWirelessAccentContainer : colorOnSecondaryContainer;

        updateAutoDisableUi(usbSubAccent, usbSubOnAccent, usbSubContainer, usbSubOnContainer,
                colorSurfaceContainerHighest, colorOnSurfaceVariant, colorOutlineVariant, colorOutline);
        updateWirelessAutoDisableUi(isWirelessSupported,
                wifiSubAccent, wifiSubOnAccent, wifiSubContainer, wifiSubOnContainer,
                colorSurfaceContainerHighest, colorOnSurfaceVariant, colorOutlineVariant, colorOutline);
    }

    private void updateWirelessSectionUi(boolean isSupported, boolean isWirelessOn, boolean isWifiConnected,
                                         boolean allSystemsReady,
                                         int wirelessAccent, int onWirelessAccent,
                                         int wirelessAccentContainer, int onWirelessAccentContainer,
                                         int colorSecondary,
                                         int colorSurfaceContainerHigh, int colorSurfaceContainerHighest,
                                         int colorOnSurface, int colorOnSurfaceVariant,
                                         int colorError, int colorOnErrorContainer) {
        if (cardWirelessHero == null) return;

        if (!isSupported) {
            cardWirelessHero.setShapeAppearanceModel(
                    ShapeAppearanceModel.builder(this, 0, R.style.ShapeAppearanceOverlay_DebugPort_SegmentSingle).build()
            );
            cardWirelessHero.setCardBackgroundColor(colorSurfaceContainerHigh);
            textWirelessHeroTitle.setTextColor(colorOnSurfaceVariant);
            textWirelessHeroSubtitle.setTextColor(colorOnSurfaceVariant);
            textWirelessHeroSubtitle.setText("Requires Android 11 or newer");
            if (switchWirelessHeroAdb != null) {
                switchWirelessHeroAdb.setChecked(false);
                switchWirelessHeroAdb.setEnabled(false);
            }
            if (layoutWirelessHeroSubstrip != null) layoutWirelessHeroSubstrip.setVisibility(View.GONE);
            if (cardWirelessEndpoint != null) cardWirelessEndpoint.setVisibility(View.GONE);
            if (cardWirelessAutoDisableContainer != null) cardWirelessAutoDisableContainer.setVisibility(View.GONE);
            return;
        }

        if (switchWirelessHeroAdb != null) {
            switchWirelessHeroAdb.setChecked(isWirelessOn);
        }

        if (isWirelessOn) {
            cardWirelessHero.setCardBackgroundColor(wirelessAccentContainer);
            textWirelessHeroTitle.setTextColor(onWirelessAccentContainer);
            textWirelessHeroSubtitle.setTextColor(onWirelessAccentContainer);
            textWirelessHeroSubtitle.setText("On • Wireless ADB port open on Wi-Fi");

            cardWirelessIconSquircle.setCardBackgroundColor(wirelessAccent);
            iconWirelessHeroAdb.setColorFilter(onWirelessAccent);

            if (layoutWirelessHeroSubstrip != null) {
                layoutWirelessHeroSubstrip.setVisibility(View.VISIBLE);
                if (allSystemsReady) {
                    iconWirelessHeroSubstrip.setImageResource(R.drawable.ic_check_circle);
                    iconWirelessHeroSubstrip.setColorFilter(onWirelessAccentContainer);
                    textWirelessHeroSubstrip.setText("Auto-disables immediately if Wi-Fi disconnects");
                    textWirelessHeroSubstrip.setTextColor(onWirelessAccentContainer);
                } else {
                    iconWirelessHeroSubstrip.setImageResource(R.drawable.ic_error_outline);
                    iconWirelessHeroSubstrip.setColorFilter(onWirelessAccentContainer);
                    textWirelessHeroSubstrip.setText("Action required before QS tile can work");
                    textWirelessHeroSubstrip.setTextColor(onWirelessAccentContainer);
                }
            }

            if (cardWirelessEndpoint != null) {
                cardWirelessEndpoint.setVisibility(View.VISIBLE);
                updateWirelessEndpointUi();
            }
        } else {
            cardWirelessHero.setCardBackgroundColor(colorSurfaceContainerHigh);
            textWirelessHeroTitle.setTextColor(colorOnSurface);
            textWirelessHeroSubtitle.setTextColor(colorOnSurfaceVariant);
            textWirelessHeroSubtitle.setText(isWifiConnected
                    ? "Off • Wi-Fi connected and ready"
                    : "Off • Connect to Wi-Fi to enable");

            cardWirelessIconSquircle.setCardBackgroundColor(colorSurfaceContainerHighest);
            iconWirelessHeroAdb.setColorFilter(colorOnSurfaceVariant);

            if (layoutWirelessHeroSubstrip != null) {
                layoutWirelessHeroSubstrip.setVisibility(View.VISIBLE);
                if (!allSystemsReady) {
                    iconWirelessHeroSubstrip.setImageResource(R.drawable.ic_error_outline);
                    iconWirelessHeroSubstrip.setColorFilter(colorError);
                    textWirelessHeroSubstrip.setText("Setup required before enabling QS tile");
                    textWirelessHeroSubstrip.setTextColor(colorOnSurfaceVariant);
                } else if (!isWifiConnected) {
                    iconWirelessHeroSubstrip.setImageResource(R.drawable.ic_error_outline);
                    iconWirelessHeroSubstrip.setColorFilter(colorOnSurfaceVariant);
                    textWirelessHeroSubstrip.setText("Wi-Fi network connection required");
                    textWirelessHeroSubstrip.setTextColor(colorOnSurfaceVariant);
                } else {
                    iconWirelessHeroSubstrip.setImageResource(R.drawable.ic_check_circle);
                    iconWirelessHeroSubstrip.setColorFilter(colorSecondary);
                    textWirelessHeroSubstrip.setText("Tap switch or QS tile to enable over Wi-Fi");
                    textWirelessHeroSubstrip.setTextColor(colorOnSurfaceVariant);
                }
            }

            if (cardWirelessEndpoint != null) {
                cardWirelessEndpoint.setVisibility(View.GONE);
            }
        }
    }

    private void updateWirelessEndpointUi() {
        if (textWirelessEndpoint == null || textWirelessEndpointSub == null) return;

        String ip = currentWifiIp != null ? currentWifiIp : AdbSettingsHelper.getWifiIpv4Address(this);
        if (ip == null) {
            textWirelessEndpoint.setText("Waiting for Wi-Fi IP...");
            textWirelessEndpointSub.setText("Check Wi-Fi network connection");
            return;
        }

        if (currentWifiPort > 0) {
            String endpoint = ip + ":" + currentWifiPort;
            textWirelessEndpoint.setText(endpoint);
            textWirelessEndpointSub.setText("adb connect " + endpoint);
        } else {
            textWirelessEndpoint.setText(ip + " • Resolving port...");
            textWirelessEndpointSub.setText("Discovering active wireless ADB port");
        }
    }

    private void updateAutoDisableUi(int accent, int onAccent,
                                     int accentContainer, int onAccentContainer,
                                     int colorSurfaceContainerHighest, int colorOnSurfaceVariant,
                                     int colorOutlineVariant, int colorOutline) {
        if (switchAutoDisable == null) return;

        boolean isAutoDisableOn = AutoDisableManager.isAutoDisableEnabled(this);

        applySwitchAccent(switchAutoDisable, accent, onAccent,
                colorSurfaceContainerHighest, colorOutlineVariant, colorOutline);
        applySliderAccent(sliderTimeout, accent, onAccent, accentContainer);

        if (badgeTimeoutValue != null) badgeTimeoutValue.setCardBackgroundColor(accentContainer);
        if (textTimeoutValue != null) textTimeoutValue.setTextColor(onAccentContainer);

        switchAutoDisable.setOnCheckedChangeListener(null);
        switchAutoDisable.setChecked(isAutoDisableOn);
        switchAutoDisable.setOnCheckedChangeListener((buttonView, isChecked) -> {
            AutoDisableManager.setAutoDisableEnabled(this, isChecked);
            if (isChecked) requestNotificationPermissionIfNeeded();
            updateUi();
        });

        if (isAutoDisableOn) {
            if (cardIconAutoDisable != null) cardIconAutoDisable.setCardBackgroundColor(accentContainer);
            if (iconAutoDisable != null) iconAutoDisable.setColorFilter(onAccentContainer);
            if (layoutAutoDisableDetails != null) layoutAutoDisableDetails.setVisibility(View.VISIBLE);
        } else {
            if (cardIconAutoDisable != null) cardIconAutoDisable.setCardBackgroundColor(colorSurfaceContainerHighest);
            if (iconAutoDisable != null) iconAutoDisable.setColorFilter(colorOnSurfaceVariant);
            if (layoutAutoDisableDetails != null) layoutAutoDisableDetails.setVisibility(View.GONE);
        }

        if (sliderTimeout != null) {
            int currentTimeout = AutoDisableManager.getTimeoutMinutes(this);
            int targetIdx = AutoDisableManager.getIndexForTimeout(currentTimeout);
            if (Math.round(sliderTimeout.getValue()) != targetIdx) {
                isSyncingSlider = true;
                sliderTimeout.setValue(targetIdx);
                isSyncingSlider = false;
            }
            if (textTimeoutValue != null) {
                textTimeoutValue.setText(AutoDisableManager.formatTimeout(currentTimeout));
            }
        }

        updateAutoDisableCountdown();
    }

    private void updateWirelessAutoDisableUi(boolean isSupported,
                                             int accent, int onAccent,
                                             int accentContainer, int onAccentContainer,
                                             int colorSurfaceContainerHighest, int colorOnSurfaceVariant,
                                             int colorOutlineVariant, int colorOutline) {
        if (!isSupported || switchWirelessAutoDisable == null) return;

        boolean isAutoDisableOn = WirelessAutoDisableManager.isAutoDisableEnabled(this);

        applySwitchAccent(switchWirelessAutoDisable, accent, onAccent,
                colorSurfaceContainerHighest, colorOutlineVariant, colorOutline);
        applySliderAccent(sliderWirelessTimeout, accent, onAccent, accentContainer);

        if (badgeWirelessTimeoutValue != null) badgeWirelessTimeoutValue.setCardBackgroundColor(accentContainer);
        if (textWirelessTimeoutValue != null) textWirelessTimeoutValue.setTextColor(onAccentContainer);

        switchWirelessAutoDisable.setOnCheckedChangeListener(null);
        switchWirelessAutoDisable.setChecked(isAutoDisableOn);
        switchWirelessAutoDisable.setOnCheckedChangeListener((buttonView, isChecked) -> {
            WirelessAutoDisableManager.setAutoDisableEnabled(this, isChecked);
            if (isChecked) requestNotificationPermissionIfNeeded();
            updateUi();
        });

        if (isAutoDisableOn) {
            if (cardIconWirelessAutoDisable != null) cardIconWirelessAutoDisable.setCardBackgroundColor(accentContainer);
            if (iconWirelessAutoDisable != null) iconWirelessAutoDisable.setColorFilter(onAccentContainer);
            if (layoutWirelessAutoDisableDetails != null) layoutWirelessAutoDisableDetails.setVisibility(View.VISIBLE);
        } else {
            if (cardIconWirelessAutoDisable != null) cardIconWirelessAutoDisable.setCardBackgroundColor(colorSurfaceContainerHighest);
            if (iconWirelessAutoDisable != null) iconWirelessAutoDisable.setColorFilter(colorOnSurfaceVariant);
            if (layoutWirelessAutoDisableDetails != null) layoutWirelessAutoDisableDetails.setVisibility(View.GONE);
        }

        if (sliderWirelessTimeout != null) {
            int currentTimeout = WirelessAutoDisableManager.getTimeoutMinutes(this);
            int targetIdx = WirelessAutoDisableManager.getIndexForTimeout(currentTimeout);
            if (Math.round(sliderWirelessTimeout.getValue()) != targetIdx) {
                isSyncingWirelessSlider = true;
                sliderWirelessTimeout.setValue(targetIdx);
                isSyncingWirelessSlider = false;
            }
            if (textWirelessTimeoutValue != null) {
                textWirelessTimeoutValue.setText(WirelessAutoDisableManager.formatTimeout(currentTimeout));
            }
        }

        updateWirelessAutoDisableCountdown();
    }

    private void updateAutoDisableCountdown() {
        if (textAutoDisableStatus == null) return;

        boolean isAutoDisableOn = AutoDisableManager.isAutoDisableEnabled(this);
        int colorOnSurfaceVariant = MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurfaceVariant, 0);
        int usbAccent = ContextCompat.getColor(this, R.color.usb_accent);
        int colorError = MaterialColors.getColor(this, com.google.android.material.R.attr.colorError, 0);

        if (!isAutoDisableOn) {
            textAutoDisableStatus.setText("Auto-lock is disabled");
            textAutoDisableStatus.setTextColor(colorOnSurfaceVariant);
            return;
        }

        boolean isAdbOn = AdbSettingsHelper.isUsbAdbEnabled(this);
        if (!isAdbOn) {
            textAutoDisableStatus.setText("Armed • Will activate when USB debugging is enabled");
            textAutoDisableStatus.setTextColor(colorOnSurfaceVariant);
            return;
        }

        boolean isUsbConnected = AutoDisableManager.isUsbConnected(this);
        if (isUsbConnected) {
            textAutoDisableStatus.setText("USB cable connected • Port actively in use");
            textAutoDisableStatus.setTextColor(usbAccent);
            return;
        }

        int remainingSeconds = AutoDisableManager.getRemainingSeconds(this);
        if (remainingSeconds > 0) {
            textAutoDisableStatus.setText("Unplugged • Auto-disabling in " + formatRemainingTime(remainingSeconds));
            textAutoDisableStatus.setTextColor(colorError);
        } else if (remainingSeconds == 0) {
            textAutoDisableStatus.setText("Unplugged • Disabling USB debugging...");
            textAutoDisableStatus.setTextColor(colorError);
            AutoDisableManager.executeAutoDisable(this);
            updateUi();
        } else {
            textAutoDisableStatus.setText("Armed • Waiting for disconnect");
            textAutoDisableStatus.setTextColor(colorOnSurfaceVariant);
        }
    }

    private void updateWirelessAutoDisableCountdown() {
        if (textWirelessAutoDisableStatus == null || !AdbSettingsHelper.isWirelessAdbSupported()) return;

        boolean isAutoDisableOn = WirelessAutoDisableManager.isAutoDisableEnabled(this);
        int colorOnSurfaceVariant = MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurfaceVariant, 0);
        int wirelessAccent = ContextCompat.getColor(this, R.color.wireless_accent);
        int colorError = MaterialColors.getColor(this, com.google.android.material.R.attr.colorError, 0);

        if (!isAutoDisableOn) {
            textWirelessAutoDisableStatus.setText("Session auto-lock is disabled");
            textWirelessAutoDisableStatus.setTextColor(colorOnSurfaceVariant);
            return;
        }

        boolean isWirelessOn = AdbSettingsHelper.isWirelessAdbEnabled(this);
        if (!isWirelessOn) {
            textWirelessAutoDisableStatus.setText("Armed • Countdown starts as soon as debugging turns on");
            textWirelessAutoDisableStatus.setTextColor(colorOnSurfaceVariant);
            return;
        }

        int remainingSeconds = WirelessAutoDisableManager.getRemainingSeconds(this);
        if (remainingSeconds > 0) {
            textWirelessAutoDisableStatus.setText("Active • Auto-disabling in " + formatRemainingTime(remainingSeconds));
            textWirelessAutoDisableStatus.setTextColor(remainingSeconds <= 60 ? colorError : wirelessAccent);
        } else if (remainingSeconds == 0) {
            textWirelessAutoDisableStatus.setText("Session ended • Disabling Wireless debugging...");
            textWirelessAutoDisableStatus.setTextColor(colorError);
            WirelessAutoDisableManager.executeAutoDisable(this);
            updateUi();
        } else {
            WirelessAutoDisableManager.updateAutoDisableState(this, true);
        }
    }

    private String formatRemainingTime(int remainingSeconds) {
        int hours = remainingSeconds / 3600;
        int minutes = (remainingSeconds % 3600) / 60;
        int seconds = remainingSeconds % 60;
        return hours > 0
                ? String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
                : String.format(Locale.US, "%d:%02d", minutes, seconds);
    }

    public static final int AUTO_BLOCKER_NOT_SUPPORTED = 0;
    public static final int AUTO_BLOCKER_FROZEN = 1;
    public static final int AUTO_BLOCKER_OFF_SETTINGS = 2;
    public static final int AUTO_BLOCKER_ACTIVE = 3;

    public static boolean isAutoBlockerSupported(Context context) {
        return getAutoBlockerState(context) != AUTO_BLOCKER_NOT_SUPPORTED;
    }

    public static int getAutoBlockerState(Context context) {
        try {
            PackageManager pm = context.getPackageManager();
            ApplicationInfo appInfo = pm.getApplicationInfo("com.samsung.android.rampart", 0);
            int enabledSetting = pm.getApplicationEnabledSetting("com.samsung.android.rampart");
            if (enabledSetting == PackageManager.COMPONENT_ENABLED_STATE_DISABLED
                    || enabledSetting == PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER
                    || !appInfo.enabled) {
                return AUTO_BLOCKER_FROZEN;
            }
        } catch (PackageManager.NameNotFoundException ignored) {
            return AUTO_BLOCKER_NOT_SUPPORTED;
        }

        try {
            int switchState = Settings.Secure.getInt(
                    context.getContentResolver(),
                    "rampart_main_switch_enabled",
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

    private void copyToClipboard(String text, String confirmationMessage) {
        ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard != null) {
            ClipData clip = ClipData.newPlainText("ADB Command", text);
            clipboard.setPrimaryClip(clip);
            showSnackbar(confirmationMessage);
        }
    }

    private void shareText(String text, String title) {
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
        Snackbar.make(findViewById(R.id.coordinatorLayout), message, Snackbar.LENGTH_SHORT).show();
    }

    private void exportBatchFile(String fileName, String content, View anchorView) {
        View targetView = anchorView != null ? anchorView : findViewById(R.id.coordinatorLayout);
        showSnackbar("Exporting " + fileName + "...");

        exportExecutor.execute(() -> {
            boolean success = false;
            String errorMsg = null;
            try {
                ContentResolver resolver = getContentResolver();
                Uri queryUri = MediaStore.Downloads.EXTERNAL_CONTENT_URI;
                String selection = MediaStore.MediaColumns.DISPLAY_NAME + " = ?";
                String[] selectionArgs = new String[]{fileName};

                Uri targetUri = null;
                try (Cursor cursor = resolver.query(queryUri, new String[]{MediaStore.MediaColumns._ID}, selection, selectionArgs, null)) {
                    if (cursor != null && cursor.moveToFirst()) {
                        long id = cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID));
                        targetUri = ContentUris.withAppendedId(queryUri, id);
                    }
                } catch (Exception ignored) {
                }

                if (targetUri != null) {
                    try {
                        try (OutputStream os = resolver.openOutputStream(targetUri, "rwt")) {
                            if (os != null) {
                                os.write(content.getBytes(StandardCharsets.UTF_8));
                                os.flush();
                                success = true;
                            }
                        }
                    } catch (Exception overwriteFailed) {
                        targetUri = null;
                    }
                }

                if (!success) {
                    try {
                        resolver.delete(queryUri, selection, selectionArgs);
                    } catch (Exception ignored) {
                    }

                    ContentValues values = new ContentValues();
                    values.put(MediaStore.MediaColumns.DISPLAY_NAME, fileName);
                    values.put(MediaStore.MediaColumns.MIME_TYPE, "application/x-bat");
                    values.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
                    values.put(MediaStore.MediaColumns.IS_PENDING, 1);

                    Uri uri = resolver.insert(queryUri, values);
                    if (uri != null) {
                        try (OutputStream os = resolver.openOutputStream(uri, "wt")) {
                            if (os != null) {
                                os.write(content.getBytes(StandardCharsets.UTF_8));
                                os.flush();
                                success = true;
                            }
                        }
                        values.clear();
                        values.put(MediaStore.MediaColumns.IS_PENDING, 0);
                        resolver.update(uri, values, null, null);
                    }
                }
            } catch (Exception e) {
                errorMsg = e.getMessage();
            }

            final boolean finalSuccess = success;
            final String finalError = errorMsg;
            mainHandler.post(() -> {
                if (finalSuccess) {
                    Snackbar.make(targetView, "Saved " + fileName + " to Downloads", Snackbar.LENGTH_LONG)
                            .setAction("OPEN FOLDER", v -> openDownloadsFolder())
                            .show();
                } else {
                    showSnackbar("Failed to export: " + (finalError != null ? finalError : "Could not create file"));
                }
            });
        });
    }

    private void openDownloadsFolder() {
        try {
            Intent intent = new Intent(DownloadManager.ACTION_VIEW_DOWNLOADS);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
        } catch (Exception e) {
            try {
                Intent intent = new Intent(Intent.ACTION_VIEW);
                Uri uri = Uri.parse("content://com.android.externalstorage.documents/document/primary:Download");
                intent.setDataAndType(uri, "vnd.android.document/directory");
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(intent);
            } catch (Exception ex) {
                showSnackbar("Saved in device's Download folder");
            }
        }
    }

    private void showInfoDialog(MaterialAlertDialogBuilder builder) {
        if (isFinishing() || isDestroyed()) return;
        if (infoDialog != null && infoDialog.isShowing()) {
            infoDialog.dismiss();
        }
        infoDialog = builder.show();
    }

    private void showAutoBlockerHelpDialog() {
        CharSequence formattedMessage = HtmlCompat.fromHtml(
                "<b>What this command does</b><br>" +
                "Freezes Samsung's Auto Blocker package (com.samsung.android.rampart) for user 0.<br><br>" +
                "<b>Why you need it</b><br>" +
                "Samsung Auto Blocker monitors physical USB ports and developer settings, blocking ADB commands, developer tooling, and sideloading. Even if you turn Auto Blocker OFF in Settings, background security policies can still silently prevent ADB from opening properly.<br><br>" +
                "<b>Knox &amp; safety</b><br>" +
                "Freezing a package via ADB does not trip Knox or void warranty. The app remains safely installed on the system partition.<br><br>" +
                "<b>How to revert</b><br>" +
                "Run from your PC:<br>" +
                "<tt>adb shell pm enable com.samsung.android.rampart</tt>",
                HtmlCompat.FROM_HTML_MODE_LEGACY
        );

        showInfoDialog(new MaterialAlertDialogBuilder(this)
                .setIcon(R.drawable.ic_help_outline)
                .setTitle("Why Freeze Auto Blocker?")
                .setMessage(formattedMessage)
                .setPositiveButton("Understood", null));
    }

    private void showPermissionHelpDialog() {
        CharSequence formattedMessage = HtmlCompat.fromHtml(
                "<b>What this command does</b><br>" +
                "Grants this app permission to modify system-level developer toggles (USB Debugging &amp; Wireless Debugging).<br><br>" +
                "<b>Why you need it</b><br>" +
                "Android restricts regular apps from toggling developer settings. Granting this once via PC ADB empowers both Quick Settings tiles to switch USB and Wireless Debugging on and off with 1 tap.<br><br>" +
                "<b>Safety &amp; revocation</b><br>" +
                "The permission is only used to toggle ADB states. Uninstalling the app revokes it completely.",
                HtmlCompat.FROM_HTML_MODE_LEGACY
        );

        showInfoDialog(new MaterialAlertDialogBuilder(this)
                .setIcon(R.drawable.ic_help_outline)
                .setTitle("Why WRITE_SECURE_SETTINGS?")
                .setMessage(formattedMessage)
                .setPositiveButton("Understood", null));
    }

    private void showScriptHelpDialog() {
        boolean samsungBlocker = isAutoBlockerSupported(this);
        String deviceModel = (Build.MODEL != null && !Build.MODEL.trim().isEmpty())
                ? TextUtils.htmlEncode(Build.MODEL.trim())
                : "Your Phone";
        String scriptName = samsungBlocker ? "setup_debugport.bat" : "grant_permission.bat";
        String actionsHtml = samsungBlocker
                ? "1. Disables Samsung Auto Blocker (com.samsung.android.rampart)<br>" +
                  "2. Grants WRITE_SECURE_SETTINGS to DebugPort<br><br>"
                : "1. Grants WRITE_SECURE_SETTINGS to DebugPort so both Quick Settings tiles can toggle ADB in 1 tap<br><br>";
        String safetyHtml = samsungBlocker
                ? "Uses standard ADB commands with status confirmation and error handling. It does not modify system partitions or trip Knox."
                : "Uses standard ADB commands with status confirmation and error handling. Uninstalling the app revokes the permission completely.";

        CharSequence formattedMessage = HtmlCompat.fromHtml(
                "<b>What this script does</b><br>" +
                "A Windows batch script (<b>" + scriptName + "</b>) that automates your PC setup in a single double-click.<br><br>" +
                "<b>Actions performed</b><br>" +
                actionsHtml +
                "<b>How to use it</b><br>" +
                "1. Tap the left half of the button to export.<br>" +
                "2. Connect your phone to your PC via USB cable.<br>" +
                "3. In Windows Explorer, open:<br>" +
                "<i>This PC &gt; " + deviceModel + " &gt; Download</i><br>" +
                "4. Double-click <b>" + scriptName + "</b>.<br><br>" +
                "<b>Safety</b><br>" +
                safetyHtml,
                HtmlCompat.FROM_HTML_MODE_LEGACY
        );

        showInfoDialog(new MaterialAlertDialogBuilder(this)
                .setIcon(R.drawable.ic_help_outline)
                .setTitle("1-Click Setup Script Help")
                .setMessage(formattedMessage)
                .setPositiveButton("Understood", null));
    }

    private void showWirelessAutoLockHelpDialog() {
        CharSequence formattedMessage = HtmlCompat.fromHtml(
                "<b>How the timer works</b><br>" +
                "Countdown starts immediately as soon as Wireless Debugging turns on and automatically closes the port once your chosen time limit expires. (Android also disables Wireless Debugging immediately if Wi-Fi disconnects.)<br><br>" +
                "<b>Resetting via ADB (AI Agents &amp; Scripts)</b><br>" +
                "AI coding agents or build scripts can reset the countdown back to your configured slider limit mid-work so the session doesn't expire during an active task:<br><br>" +
                "<tt>" + AdbControlProvider.CMD_ADB_RESET + "</tt><br><br>" +
                "<b>Check remaining time</b><br>" +
                "<tt>" + AdbControlProvider.CMD_ADB_STATUS + "</tt><br><br>" +
                "<b>Security</b><br>" +
                "Protected at the OS level (<tt>SHELL_UID</tt>) — only an authenticated ADB host can reset the timer, never apps installed on your phone.",
                HtmlCompat.FROM_HTML_MODE_LEGACY
        );

        showInfoDialog(new MaterialAlertDialogBuilder(this)
                .setIcon(R.drawable.ic_help_outline)
                .setTitle("Session Auto-Lock & ADB Reset")
                .setMessage(formattedMessage)
                .setNeutralButton("Copy Command", (d, w) ->
                        copyToClipboard(AdbControlProvider.CMD_ADB_RESET, "ADB reset command copied"))
                .setNegativeButton("Share", (d, w) ->
                        shareText(AdbControlProvider.CMD_ADB_RESET, "Share ADB Reset Command to PC"))
                .setPositiveButton("Done", null));
    }
}
