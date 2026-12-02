package dev.vibecoder.debugport;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.database.ContentObserver;
import android.net.Uri;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Log;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;

/**
 * Session-scoped foreground service on the phone that keeps Wi-Fi low-latency and mDNS
 * multicast reception active while Wireless Debugging is enabled, observes external
 * {@code adb_wifi_enabled} changes, runs periodic mDNS liveness checks, and displays a quiet
 * ongoing notification with a quick Turn Off action (plus live Session Timeout countdown).
 */
public class WirelessKeepAliveService extends Service {

    private static final String TAG = "WirelessKeepAliveSvc";
    public static final String CHANNEL_ID_KEEP_ALIVE = "channel_wireless_keep_alive";
    public static final int NOTIFICATION_ID_KEEP_ALIVE = 2002;
    private static final int REQ_CODE_OPEN_APP = 311;
    private static final int REQ_CODE_MANUAL_DISABLE = 312;
    private static final long LIVENESS_CHECK_INTERVAL_MS = 90_000L;
    private static final long SCREEN_ON_MIN_RECHECK_MS = 30_000L;

    private static volatile boolean isServiceRunning = false;
    private static volatile boolean fgsStartBlocked = false;
    private static volatile WirelessKeepAliveService runningInstance = null;
    private static volatile String lastPostedSubtitle = null;

    private final Handler serviceHandler = new Handler(Looper.getMainLooper());
    private boolean isScreenReceiverRegistered = false;
    private boolean isWirelessAdbObserverRegistered = false;
    private boolean isScreenOn = true;
    private ContentObserver wirelessAdbObserver;

    private final Runnable countdownTickRunnable = this::refreshNotificationAndScheduleTick;

    private final Runnable livenessCheckRunnable = new Runnable() {
        @Override
        public void run() {
            if (!isServiceRunning || !shouldKeepServiceRunning(WirelessKeepAliveService.this)) {
                return;
            }
            WirelessKeepAliveManager.runLivenessCheckIfNeeded(WirelessKeepAliveService.this);
            serviceHandler.postDelayed(this, LIVENESS_CHECK_INTERVAL_MS);
        }
    };

    private final BroadcastReceiver screenStateReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null) return;
            String action = intent.getAction();
            if (Intent.ACTION_SCREEN_OFF.equals(action)) {
                isScreenOn = false;
                refreshNotificationAndScheduleTick();
            } else if (Intent.ACTION_SCREEN_ON.equals(action) || Intent.ACTION_USER_PRESENT.equals(action)) {
                isScreenOn = true;
                refreshNotificationAndScheduleTick();
                if (Intent.ACTION_SCREEN_ON.equals(action)
                        && isServiceRunning
                        && shouldKeepServiceRunning(WirelessKeepAliveService.this)) {
                    long ageMs = SystemClock.elapsedRealtime() - WirelessEndpointResolver.getLastResolvedAtElapsedMs();
                    if (WirelessEndpointResolver.getCachedPort() <= 0 || ageMs >= SCREEN_ON_MIN_RECHECK_MS) {
                        WirelessKeepAliveManager.runLivenessCheckIfNeeded(WirelessKeepAliveService.this);
                    }
                }
            }
        }
    };

    public static boolean isRunning() {
        return isServiceRunning;
    }

    public static boolean isFgsStartBlocked() {
        return fgsStartBlocked;
    }

    public static void clearFgsStartBlocked() {
        fgsStartBlocked = false;
    }

    public static boolean shouldKeepServiceRunning(Context context) {
        if (context == null
                || !AdbSettingsHelper.isWirelessAdbSupported()
                || !WirelessKeepAliveManager.isKeepAliveEnabled(context)) {
            return false;
        }
        if (AdbSettingsHelper.isWirelessAdbEnabled(context)
                || WirelessAdbCycleHelper.isRestarting()) {
            return true;
        }
        return WirelessKeepAliveManager.isSessionActive(context)
                && WirelessKeepAliveManager.isWaitingForWifiReconnect();
    }

    public static void syncServiceState(Context context) {
        if (context == null) return;
        Context appContext = context.getApplicationContext() != null
                ? context.getApplicationContext()
                : context;
        boolean shouldRun = shouldKeepServiceRunning(appContext);

        Intent intent = new Intent(appContext, WirelessKeepAliveService.class);
        if (shouldRun) {
            WirelessKeepAliveManager.acquire(appContext);
            if (!isServiceRunning) {
                try {
                    ContextCompat.startForegroundService(appContext, intent);
                    fgsStartBlocked = false;
                } catch (Exception e) {
                    fgsStartBlocked = true;
                    Log.w(TAG, "Unable to start WirelessKeepAliveService in background; keeping in-process locks", e);
                }
            } else {
                fgsStartBlocked = false;
                updateNotificationIfRunning(appContext);
            }
        } else {
            fgsStartBlocked = false;
            WirelessKeepAliveManager.release(appContext);
            isServiceRunning = false;
            try {
                appContext.stopService(intent);
            } catch (Exception e) {
                Log.w(TAG, "Unable to stop WirelessKeepAliveService", e);
            }
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        createNotificationChannel();
        Notification notification = buildNotification(this, resolveCurrentSubtitle(this));
        try {
            startForeground(
                    NOTIFICATION_ID_KEEP_ALIVE,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
            );
            isServiceRunning = true;
            fgsStartBlocked = false;
            runningInstance = this;
        } catch (Exception e) {
            Log.e(TAG, "Failed to startForeground; aborting WirelessKeepAliveService", e);
            isServiceRunning = false;
            fgsStartBlocked = true;
            runningInstance = null;
            stopSelf();
            return;
        }

        isScreenOn = queryScreenInteractive();
        if (AdbSettingsHelper.isWirelessAdbEnabled(this) && !WirelessKeepAliveManager.isSessionActive(this)) {
            WirelessKeepAliveManager.onWirelessAdbIntendedOn(this);
        }
        WirelessKeepAliveManager.acquire(this);
        registerScreenReceiver();
        registerWirelessAdbObserver();
        scheduleLivenessChecks();
        refreshNotificationAndScheduleTick();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (!isServiceRunning || !shouldKeepServiceRunning(this)) {
            isServiceRunning = false;
            WirelessKeepAliveManager.release(this);
            stopSelf();
            return START_NOT_STICKY;
        }

        WirelessKeepAliveManager.acquire(this);
        refreshNotificationAndScheduleTick();
        return START_STICKY;
    }

    private boolean queryScreenInteractive() {
        try {
            PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
            return pm == null || pm.isInteractive();
        } catch (Exception ignored) {
            return true;
        }
    }

    private void registerScreenReceiver() {
        if (isScreenReceiverRegistered) return;
        IntentFilter filter = new IntentFilter();
        filter.addAction(Intent.ACTION_SCREEN_ON);
        filter.addAction(Intent.ACTION_SCREEN_OFF);
        filter.addAction(Intent.ACTION_USER_PRESENT);
        try {
            ContextCompat.registerReceiver(this, screenStateReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED);
            isScreenReceiverRegistered = true;
        } catch (Exception e) {
            Log.w(TAG, "Unable to register screen state receiver", e);
        }
    }

    private void unregisterScreenReceiver() {
        if (!isScreenReceiverRegistered) return;
        try {
            unregisterReceiver(screenStateReceiver);
        } catch (Exception ignored) {
        }
        isScreenReceiverRegistered = false;
    }

    private void registerWirelessAdbObserver() {
        if (isWirelessAdbObserverRegistered || !AdbSettingsHelper.isWirelessAdbSupported()) return;
        if (wirelessAdbObserver == null) {
            wirelessAdbObserver = new ContentObserver(serviceHandler) {
                @Override
                public void onChange(boolean selfChange, Uri uri) {
                    handleExternalWirelessAdbChange();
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
        } catch (Exception e) {
            Log.w(TAG, "Unable to register wirelessAdbObserver", e);
        }
    }

    private void unregisterWirelessAdbObserver() {
        if (!isWirelessAdbObserverRegistered || wirelessAdbObserver == null) return;
        try {
            getContentResolver().unregisterContentObserver(wirelessAdbObserver);
        } catch (Exception ignored) {
        }
        isWirelessAdbObserverRegistered = false;
    }

    private void handleExternalWirelessAdbChange() {
        if (WirelessAdbCycleHelper.isRestarting()) {
            return;
        }
        boolean isWirelessOn = AdbSettingsHelper.isWirelessAdbEnabled(this);
        if (isWirelessOn) {
            WirelessKeepAliveManager.onWirelessAdbIntendedOn(this);
            WirelessAutoDisableManager.updateAutoDisableState(this, false);
            refreshNotificationAndScheduleTick();
            return;
        }

        WirelessEndpointResolver.clearCache();
        boolean wifiConnected = AdbSettingsHelper.isWifiConnected(this);
        if (!wifiConnected
                && WirelessKeepAliveManager.isAutoRecoverEnabled(this)
                && WirelessKeepAliveManager.isSessionActive(this)) {
            WirelessKeepAliveManager.onExternalDisableWhileWifiDown(this);
            if (shouldKeepServiceRunning(this)) {
                refreshNotificationAndScheduleTick();
                return;
            }
        }

        WirelessKeepAliveManager.onExplicitDisable(this);
        WirelessAutoDisableManager.updateAutoDisableState(this, false);
        isServiceRunning = false;
        stopSelf();
    }

    private void scheduleLivenessChecks() {
        serviceHandler.removeCallbacks(livenessCheckRunnable);
        serviceHandler.postDelayed(livenessCheckRunnable, LIVENESS_CHECK_INTERVAL_MS);
    }

    private void createNotificationChannel() {
        NotificationChannel channel = new NotificationChannel(
                CHANNEL_ID_KEEP_ALIVE,
                getString(R.string.wireless_notif_keep_alive_channel_name),
                NotificationManager.IMPORTANCE_LOW
        );
        channel.setDescription(getString(R.string.wireless_notif_keep_alive_channel_desc));
        channel.setShowBadge(false);
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm != null) {
            nm.createNotificationChannel(channel);
        }
    }

    static String formatSubtitle(
            boolean isRestarting,
            boolean waitingForReconnect,
            boolean autoRecoverEnabled,
            int remainingSec
    ) {
        if (isRestarting) {
            return "Recovering Wireless ADB…";
        }
        if (waitingForReconnect) {
            return "Waiting for Wi-Fi to reconnect…";
        }
        if (remainingSec > 0) {
            return "Keeping Wi-Fi & mDNS awake • Off in " + AutoLockUtils.formatRemainingTime(remainingSec);
        }
        return autoRecoverEnabled
                ? "Keeping Wi-Fi & mDNS awake • Auto-recover on"
                : "Keeping Wi-Fi & mDNS awake";
    }

    private static String resolveCurrentSubtitle(Context context) {
        boolean restarting = WirelessAdbCycleHelper.isRestarting();
        boolean waiting = WirelessKeepAliveManager.isWaitingForWifiReconnect();
        boolean autoRecover = WirelessKeepAliveManager.isAutoRecoverEnabled(context);
        int remainingSec = WirelessAutoDisableManager.isAutoDisableEnabled(context)
                ? WirelessAutoDisableManager.getRemainingSeconds(context)
                : -1;
        return formatSubtitle(restarting, waiting, autoRecover, remainingSec);
    }

    private static Notification buildNotification(Context context, String subtitle) {
        Intent openIntent = new Intent(context, MainActivity.class);
        openIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        openIntent.putExtra("FOCUS_SECTION", "wireless");
        PendingIntent pendingOpen = PendingIntent.getActivity(
                context,
                REQ_CODE_OPEN_APP,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        Intent disableIntent = new Intent(context, AutoDisableReceiver.class);
        disableIntent.setAction(WirelessAutoDisableManager.ACTION_WIFI_MANUAL_DISABLE);
        disableIntent.setPackage(context.getPackageName());
        PendingIntent pendingDisable = PendingIntent.getBroadcast(
                context,
                REQ_CODE_MANUAL_DISABLE,
                disableIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        lastPostedSubtitle = subtitle;

        return new NotificationCompat.Builder(context, CHANNEL_ID_KEEP_ALIVE)
                .setSmallIcon(R.drawable.ic_qs_wireless_adb)
                .setContentTitle(context.getString(R.string.wireless_notif_keep_alive_title))
                .setContentText(subtitle)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setContentIntent(pendingOpen)
                .addAction(0, context.getString(R.string.wireless_notif_action_turn_off), pendingDisable)
                .setOngoing(true)
                .setLocalOnly(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setShowWhen(false)
                .setCategory(NotificationCompat.CATEGORY_SERVICE)
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
                .build();
    }

    private void postNotificationIfChanged(String currentSubtitle) {
        if (currentSubtitle.equals(lastPostedSubtitle)) {
            return;
        }
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) {
            try {
                nm.notify(NOTIFICATION_ID_KEEP_ALIVE, buildNotification(this, currentSubtitle));
            } catch (Exception ignored) {
            }
        }
    }

    private void refreshNotificationAndScheduleTick() {
        serviceHandler.removeCallbacks(countdownTickRunnable);

        if (!isServiceRunning) {
            return;
        }

        if (!shouldKeepServiceRunning(this)) {
            isServiceRunning = false;
            WirelessKeepAliveManager.release(this);
            stopSelf();
            return;
        }

        boolean restarting = WirelessAdbCycleHelper.isRestarting();
        boolean waiting = WirelessKeepAliveManager.isWaitingForWifiReconnect();
        boolean autoRecover = WirelessKeepAliveManager.isAutoRecoverEnabled(this);

        if (!restarting && !waiting && WirelessAutoDisableManager.isAutoDisableEnabled(this)) {
            long remainingMillis = WirelessAutoDisableManager.getRemainingMillis(this);
            if (remainingMillis == 0L) {
                WirelessAutoDisableManager.executeAutoDisable(this);
                return;
            }
            if (remainingMillis > 0L) {
                int remainingSec = AutoLockUtils.millisToCeilSeconds(remainingMillis);
                postNotificationIfChanged(formatSubtitle(false, false, autoRecover, remainingSec));

                long nextDelayMs = UsbMonitorService.computeNextTickDelayMs(remainingMillis, isScreenOn);
                serviceHandler.postDelayed(countdownTickRunnable, nextDelayMs);
                return;
            }
        }

        postNotificationIfChanged(formatSubtitle(restarting, waiting, autoRecover, -1));
    }

    public static void updateNotificationIfRunning(Context context) {
        if (!isServiceRunning || context == null) {
            return;
        }
        WirelessKeepAliveService instance = runningInstance;
        if (instance != null) {
            if (Looper.myLooper() == Looper.getMainLooper()) {
                instance.refreshNotificationAndScheduleTick();
            } else {
                instance.serviceHandler.post(instance::refreshNotificationAndScheduleTick);
            }
            return;
        }
        String currentSubtitle = resolveCurrentSubtitle(context);
        if (currentSubtitle.equals(lastPostedSubtitle)) {
            return;
        }
        NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) {
            try {
                nm.notify(NOTIFICATION_ID_KEEP_ALIVE, buildNotification(context, currentSubtitle));
            } catch (Exception ignored) {
            }
        }
    }

    @Override
    public void onDestroy() {
        serviceHandler.removeCallbacksAndMessages(null);
        if (runningInstance == this) {
            runningInstance = null;
        }
        unregisterScreenReceiver();
        unregisterWirelessAdbObserver();
        wirelessAdbObserver = null;
        isServiceRunning = false;
        lastPostedSubtitle = null;
        if (!shouldKeepServiceRunning(this)) {
            WirelessKeepAliveManager.release(this);
        }
        try {
            stopForeground(STOP_FOREGROUND_REMOVE);
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) {
                nm.cancel(NOTIFICATION_ID_KEEP_ALIVE);
            }
        } catch (Exception ignored) {
        }
        super.onDestroy();
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
