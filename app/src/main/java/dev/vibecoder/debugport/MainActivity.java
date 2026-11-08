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
import android.content.res.ColorStateList;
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
import android.provider.Settings;
import android.service.quicksettings.TileService;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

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

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.color.DynamicColors;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.shape.ShapeAppearanceModel;
import com.google.android.material.slider.Slider;
import com.google.android.material.snackbar.Snackbar;

import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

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
            };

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
                    boolean alreadyPrompted = getPreferences(Context.MODE_PRIVATE)
                            .getBoolean(PREF_KEY_NOTIF_REQUESTED, false);
                    boolean canShowRationale = shouldShowRequestPermissionRationale(android.Manifest.permission.POST_NOTIFICATIONS);

                    if (!alreadyPrompted || canShowRationale) {
                        getPreferences(Context.MODE_PRIVATE).edit().putBoolean(PREF_KEY_NOTIF_REQUESTED, true).apply();
                        notificationPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS);
                    } else {
                        try {
                            Intent intent = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
                            intent.putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName());
                            startActivity(intent);
                        } catch (Exception e) {
                            notificationPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS);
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
                if (SamsungBlockerHelper.getAutoBlockerState(this) != SamsungBlockerHelper.AUTO_BLOCKER_ACTIVE) {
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
        btnMainCopyFreeze.setOnClickListener(v -> copyToClipboard(SamsungBlockerHelper.CMD_FREEZE, "Freeze command copied"));
        btnMainShareFreeze.setOnClickListener(v -> shareText(SamsungBlockerHelper.CMD_FREEZE, "Share Freeze Command to PC"));
        if (btnMainHelpFreeze != null) {
            btnMainHelpFreeze.setOnClickListener(v -> showAutoBlockerHelpDialog());
        }

        btnMainCopyGrant.setOnClickListener(v -> copyToClipboard(SetupScriptExporter.CMD_GRANT, "Grant command copied"));
        btnMainShareGrant.setOnClickListener(v -> shareText(SetupScriptExporter.CMD_GRANT, "Share Grant Command to PC"));
        if (btnMainHelpGrant != null) {
            btnMainHelpGrant.setOnClickListener(v -> showPermissionHelpDialog());
        }

        View btnMainExportScript = findViewById(R.id.btnMainExportScript);
        if (btnMainExportScript != null) {
            btnMainExportScript.setOnClickListener(this::triggerExportBatchScript);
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
                Settings.Secure.getUriFor(SamsungBlockerHelper.SETTING_RAMPART_MAIN_SWITCH),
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

    private void applySwitchAccent(@Nullable MaterialSwitch sw,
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

    private void applySliderAccent(@Nullable Slider slider,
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
        boolean isUsbAdbOn = AdbSettingsHelper.isUsbAdbEnabled(this);
        boolean isWirelessSupported = AdbSettingsHelper.isWirelessAdbSupported();
        boolean isWirelessAdbOn = AdbSettingsHelper.isWirelessAdbEnabled(this);
        boolean isWifiConnected = AdbSettingsHelper.isWifiConnected(this);
        boolean hasPermission = AdbSettingsHelper.hasSecureSettingsPermission(this);
        int blockerState = SamsungBlockerHelper.getAutoBlockerState(this);
        boolean autoBlockerSupported = (blockerState != SamsungBlockerHelper.AUTO_BLOCKER_NOT_SUPPORTED);
        boolean isAutoBlockerOn = (blockerState == SamsungBlockerHelper.AUTO_BLOCKER_ACTIVE);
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

        // Semantic Transport Palettes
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

        // 1. USB Hero Card State
        if (switchHeroAdb != null) {
            switchHeroAdb.setChecked(isUsbAdbOn);
        }

        if (isUsbAdbOn) {
            cardHero.setCardBackgroundColor(usbAccentContainer);
            textHeroTitle.setTextColor(onUsbAccentContainer);
            textHeroSubtitle.setTextColor(onUsbAccentContainer);
            textHeroTitle.setText(R.string.hero_usb_title);
            textHeroSubtitle.setText(R.string.hero_usb_on);

            cardIconSquircle.setCardBackgroundColor(usbAccent);
            iconHeroAdb.setColorFilter(onUsbAccent);

            if (layoutHeroSubstrip != null) {
                layoutHeroSubstrip.setVisibility(View.VISIBLE);
                if (allSystemsReady) {
                    iconHeroSubstrip.setImageResource(R.drawable.ic_check_circle);
                    iconHeroSubstrip.setColorFilter(onUsbAccentContainer);
                    textHeroSubstrip.setText(R.string.hero_usb_armed_ready);
                    textHeroSubstrip.setTextColor(onUsbAccentContainer);
                } else {
                    iconHeroSubstrip.setImageResource(R.drawable.ic_error_outline);
                    iconHeroSubstrip.setColorFilter(onUsbAccentContainer);
                    textHeroSubstrip.setText(R.string.hero_usb_action_required);
                    textHeroSubstrip.setTextColor(onUsbAccentContainer);
                }
            }
        } else {
            cardHero.setCardBackgroundColor(colorSurfaceContainerHigh);
            textHeroTitle.setTextColor(colorOnSurface);
            textHeroSubtitle.setTextColor(colorOnSurfaceVariant);
            textHeroTitle.setText(R.string.hero_usb_title);
            textHeroSubtitle.setText(R.string.hero_usb_off);

            cardIconSquircle.setCardBackgroundColor(colorSurfaceContainerHighest);
            iconHeroAdb.setColorFilter(colorOnSurfaceVariant);

            if (layoutHeroSubstrip != null) {
                layoutHeroSubstrip.setVisibility(View.VISIBLE);
                if (allSystemsReady) {
                    iconHeroSubstrip.setImageResource(R.drawable.ic_check_circle);
                    iconHeroSubstrip.setColorFilter(colorSecondary);
                    textHeroSubstrip.setText(R.string.hero_usb_tap_to_enable);
                    textHeroSubstrip.setTextColor(colorOnSurfaceVariant);
                } else {
                    iconHeroSubstrip.setImageResource(R.drawable.ic_error_outline);
                    iconHeroSubstrip.setColorFilter(colorError);
                    textHeroSubstrip.setText(R.string.hero_usb_setup_required);
                    textHeroSubstrip.setTextColor(colorOnSurfaceVariant);
                }
            }
        }

        // 2. Wireless Hero Card & Endpoint Segment State
        updateWirelessSectionUi(isWirelessSupported, isWirelessAdbOn, isWifiConnected, allSystemsReady,
                wirelessAccent, onWirelessAccent, wirelessAccentContainer, onWirelessAccentContainer,
                colorSecondary, colorSurfaceContainerHigh, colorSurfaceContainerHighest,
                colorOnSurface, colorOnSurfaceVariant, colorError);

        // 3. Permission Status Item
        if (hasPermission) {
            iconPermission.setImageResource(R.drawable.ic_check_circle);
            iconPermission.setColorFilter(colorPrimary);
            textPermissionStatus.setText(R.string.status_permission_granted);
            badgePermission.setCardBackgroundColor(colorPrimaryContainer);
            textBadgePermission.setTextColor(colorOnPrimaryContainer);
            textBadgePermission.setText(R.string.badge_granted);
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
            textPermissionStatus.setText(R.string.status_permission_missing);
            badgePermission.setCardBackgroundColor(colorErrorContainer);
            textBadgePermission.setTextColor(colorOnErrorContainer);
            textBadgePermission.setText(R.string.badge_missing);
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
                    ? R.string.btn_export_setup_script
                    : R.string.btn_export_permission_script);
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
            if (blockerState == SamsungBlockerHelper.AUTO_BLOCKER_ACTIVE) {
                isAutoBlockerCmdExpandedByUser = false;
                iconAutoBlocker.setImageResource(R.drawable.ic_error_outline);
                iconAutoBlocker.setColorFilter(colorError);
                textAutoBlockerStatus.setText(R.string.status_auto_blocker_active);
                badgeAutoBlocker.setCardBackgroundColor(colorErrorContainer);
                textBadgeAutoBlocker.setTextColor(colorOnErrorContainer);
                textBadgeAutoBlocker.setText(R.string.badge_active);
                if (cardAutoBlockerContainer != null) {
                    cardAutoBlockerContainer.setClickable(false);
                    cardAutoBlockerContainer.setFocusable(false);
                }
                if (layoutAutoBlockerCommand != null) {
                    layoutAutoBlockerCommand.setVisibility(View.VISIBLE);
                }
            } else if (blockerState == SamsungBlockerHelper.AUTO_BLOCKER_OFF_SETTINGS) {
                iconAutoBlocker.setImageResource(R.drawable.ic_check_circle);
                iconAutoBlocker.setColorFilter(colorSecondary);
                textAutoBlockerStatus.setText(R.string.status_auto_blocker_off);
                badgeAutoBlocker.setCardBackgroundColor(colorSecondaryContainer);
                textBadgeAutoBlocker.setTextColor(colorOnSecondaryContainer);
                textBadgeAutoBlocker.setText(R.string.badge_off_settings);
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
                textAutoBlockerStatus.setText(R.string.status_auto_blocker_frozen);
                badgeAutoBlocker.setCardBackgroundColor(colorPrimaryContainer);
                textBadgeAutoBlocker.setTextColor(colorOnPrimaryContainer);
                textBadgeAutoBlocker.setText(R.string.badge_frozen);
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
                textBadgeNotification.setText(R.string.badge_enable);
            } else {
                cardNotificationContainer.setVisibility(View.GONE);
            }
        }

        // 5. Overall Setup / All Ready State
        if (allSystemsReady) {
            if (badgeAllReady != null) badgeAllReady.setVisibility(View.VISIBLE);
            if (layoutExportScriptSection != null) layoutExportScriptSection.setVisibility(View.GONE);
            if (textSectionStatus != null) textSectionStatus.setText(R.string.status_title_ready);
        } else {
            if (badgeAllReady != null) badgeAllReady.setVisibility(View.GONE);
            if (layoutExportScriptSection != null) layoutExportScriptSection.setVisibility(hasPermission ? View.GONE : View.VISIBLE);
            if (textSectionStatus != null) textSectionStatus.setText(R.string.status_title_actions);
        }

        // 6. Calm Auto-Lock UIs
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
                                         int colorError) {
        if (cardWirelessHero == null) return;

        if (!isSupported) {
            cardWirelessHero.setShapeAppearanceModel(
                    ShapeAppearanceModel.builder(this, 0, R.style.ShapeAppearanceOverlay_DebugPort_SegmentSingle).build()
            );
            cardWirelessHero.setCardBackgroundColor(colorSurfaceContainerHigh);
            textWirelessHeroTitle.setTextColor(colorOnSurfaceVariant);
            textWirelessHeroSubtitle.setTextColor(colorOnSurfaceVariant);
            textWirelessHeroSubtitle.setText(R.string.hero_wireless_unsupported);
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
            textWirelessHeroSubtitle.setText(R.string.hero_wireless_on);

            cardWirelessIconSquircle.setCardBackgroundColor(wirelessAccent);
            iconWirelessHeroAdb.setColorFilter(onWirelessAccent);

            if (layoutWirelessHeroSubstrip != null) {
                layoutWirelessHeroSubstrip.setVisibility(View.VISIBLE);
                if (allSystemsReady) {
                    iconWirelessHeroSubstrip.setImageResource(R.drawable.ic_check_circle);
                    iconWirelessHeroSubstrip.setColorFilter(onWirelessAccentContainer);
                    textWirelessHeroSubstrip.setText(R.string.hero_wireless_substrip_active);
                    textWirelessHeroSubstrip.setTextColor(onWirelessAccentContainer);
                } else {
                    iconWirelessHeroSubstrip.setImageResource(R.drawable.ic_error_outline);
                    iconWirelessHeroSubstrip.setColorFilter(onWirelessAccentContainer);
                    textWirelessHeroSubstrip.setText(R.string.hero_wireless_substrip_action);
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
                    ? getString(R.string.hero_wireless_off_ready)
                    : getString(R.string.hero_wireless_off_no_wifi));

            cardWirelessIconSquircle.setCardBackgroundColor(colorSurfaceContainerHighest);
            iconWirelessHeroAdb.setColorFilter(colorOnSurfaceVariant);

            if (layoutWirelessHeroSubstrip != null) {
                layoutWirelessHeroSubstrip.setVisibility(View.VISIBLE);
                if (!allSystemsReady) {
                    iconWirelessHeroSubstrip.setImageResource(R.drawable.ic_error_outline);
                    iconWirelessHeroSubstrip.setColorFilter(colorError);
                    textWirelessHeroSubstrip.setText(R.string.hero_wireless_substrip_setup);
                    textWirelessHeroSubstrip.setTextColor(colorOnSurfaceVariant);
                } else if (!isWifiConnected) {
                    iconWirelessHeroSubstrip.setImageResource(R.drawable.ic_error_outline);
                    iconWirelessHeroSubstrip.setColorFilter(colorOnSurfaceVariant);
                    textWirelessHeroSubstrip.setText(R.string.hero_wireless_substrip_need_wifi);
                    textWirelessHeroSubstrip.setTextColor(colorOnSurfaceVariant);
                } else {
                    iconWirelessHeroSubstrip.setImageResource(R.drawable.ic_check_circle);
                    iconWirelessHeroSubstrip.setColorFilter(colorSecondary);
                    textWirelessHeroSubstrip.setText(R.string.hero_wireless_substrip_tap_to_enable);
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
            textWirelessEndpoint.setText(R.string.wireless_endpoint_waiting_ip);
            textWirelessEndpointSub.setText(R.string.wireless_endpoint_check_wifi);
            return;
        }

        if (currentWifiPort > 0) {
            String endpoint = ip + ":" + currentWifiPort;
            textWirelessEndpoint.setText(endpoint);
            textWirelessEndpointSub.setText(getString(R.string.adb_connect_cmd, endpoint));
        } else {
            textWirelessEndpoint.setText(getString(R.string.wireless_endpoint_resolving_port, ip));
            textWirelessEndpointSub.setText(R.string.wireless_endpoint_discovering_port);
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
            textAutoDisableStatus.setText(R.string.auto_lock_disabled);
            textAutoDisableStatus.setTextColor(colorOnSurfaceVariant);
            return;
        }

        boolean isAdbOn = AdbSettingsHelper.isUsbAdbEnabled(this);
        if (!isAdbOn) {
            textAutoDisableStatus.setText(R.string.auto_lock_armed_will_activate);
            textAutoDisableStatus.setTextColor(colorOnSurfaceVariant);
            return;
        }

        boolean isUsbConnected = AutoDisableManager.isUsbConnected(this);
        if (isUsbConnected) {
            textAutoDisableStatus.setText(R.string.auto_lock_cable_connected);
            textAutoDisableStatus.setTextColor(usbAccent);
            return;
        }

        int remainingSeconds = AutoDisableManager.getRemainingSeconds(this);
        if (remainingSeconds > 0) {
            textAutoDisableStatus.setText(getString(R.string.auto_lock_unplugged_countdown, formatRemainingTime(remainingSeconds)));
            textAutoDisableStatus.setTextColor(colorError);
        } else if (remainingSeconds == 0) {
            textAutoDisableStatus.setText(R.string.auto_lock_unplugged_disabling);
            textAutoDisableStatus.setTextColor(colorError);
            AutoDisableManager.executeAutoDisable(this);
            updateUi();
        } else {
            textAutoDisableStatus.setText(R.string.auto_lock_armed_waiting_disconnect);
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
            textWirelessAutoDisableStatus.setText(R.string.session_auto_lock_disabled);
            textWirelessAutoDisableStatus.setTextColor(colorOnSurfaceVariant);
            return;
        }

        boolean isWirelessOn = AdbSettingsHelper.isWirelessAdbEnabled(this);
        if (!isWirelessOn) {
            textWirelessAutoDisableStatus.setText(R.string.session_auto_lock_armed);
            textWirelessAutoDisableStatus.setTextColor(colorOnSurfaceVariant);
            return;
        }

        int remainingSeconds = WirelessAutoDisableManager.getRemainingSeconds(this);
        if (remainingSeconds > 0) {
            textWirelessAutoDisableStatus.setText(getString(R.string.session_auto_lock_active_countdown, formatRemainingTime(remainingSeconds)));
            textWirelessAutoDisableStatus.setTextColor(remainingSeconds <= 60 ? colorError : wirelessAccent);
        } else if (remainingSeconds == 0) {
            textWirelessAutoDisableStatus.setText(R.string.session_auto_lock_ended_disabling);
            textWirelessAutoDisableStatus.setTextColor(colorError);
            WirelessAutoDisableManager.executeAutoDisable(this);
            updateUi();
        } else {
            WirelessAutoDisableManager.updateAutoDisableState(this, true);
        }
    }

    private String formatRemainingTime(int remainingSeconds) {
        return AutoLockUtils.formatRemainingTime(remainingSeconds);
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
}
