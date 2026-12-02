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
import android.provider.Settings;
import android.util.Log;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;

/**
 * Foreground service that dynamically registers kernel USB_STATE and power connect/disconnect
 * events while USB Debugging and Auto-Lock are active, ensuring instant cable disconnect
 * detection on Android 8.0+ (API 26+) where manifest broadcast receivers for implicit broadcasts
 * are blocked by the OS. Also keeps the ongoing countdown notification accurate in real time.
 */
public class UsbMonitorService extends Service {

    private static final String TAG = "UsbMonitorService";
    public static final String CHANNEL_ID_MONITOR = "channel_usb_monitor";
    public static final int NOTIFICATION_ID_MONITOR = 2001;
    private static final int REQ_CODE_OPEN_APP = 301;
    private static final long TICK_SAFETY_BUFFER_MS = 25L;
    private static final long DEADLINE_SAFETY_BUFFER_MS = 50L;

    private static volatile boolean isServiceRunning = false;
    private static volatile UsbMonitorService runningInstance = null;
    private static volatile String lastPostedSubtitle = null;

    private final Handler serviceHandler = new Handler(Looper.getMainLooper());
    private boolean isReceiverRegistered = false;
    private boolean isScreenReceiverRegistered = false;
    private boolean isAdbObserverRegistered = false;
    private boolean isScreenOn = true;
    private ContentObserver adbObserver;

    private final Runnable countdownTickRunnable = this::refreshNotificationAndScheduleTick;

    public static boolean isRunning() {
        return isServiceRunning;
    }

    private final BroadcastReceiver usbStateReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null) return;
            Log.d(TAG, "Dynamic USB broadcast received: " + intent.getAction());
            AutoDisableManager.updateAutoDisableState(context);
            refreshNotificationAndScheduleTick();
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
            }
        }
    };

    public static void syncServiceState(Context context) {
        if (context == null) return;
        Context appContext = context.getApplicationContext() != null ? context.getApplicationContext() : context;
        boolean shouldRun = AdbSettingsHelper.isUsbAdbEnabled(appContext)
                && AutoDisableManager.isAutoDisableEnabled(appContext);

        Intent intent = new Intent(appContext, UsbMonitorService.class);
        try {
            if (shouldRun) {
                if (!isServiceRunning) {
                    ContextCompat.startForegroundService(appContext, intent);
                } else {
                    updateNotificationIfRunning(appContext);
                }
            } else {
                isServiceRunning = false;
                appContext.stopService(intent);
            }
        } catch (Exception e) {
            Log.e(TAG, "Failed to sync UsbMonitorService state", e);
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        createNotificationChannel();
        Notification notification = buildNotification(this, resolveCurrentSubtitle(this));
        try {
            startForeground(
                    NOTIFICATION_ID_MONITOR,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
            );
            isServiceRunning = true;
            runningInstance = this;
        } catch (Exception e) {
            Log.e(TAG, "Failed to startForeground; aborting UsbMonitorService", e);
            isServiceRunning = false;
            runningInstance = null;
            stopSelf();
            return;
        }

        isScreenOn = queryScreenInteractive();
        registerUsbReceiver();
        registerScreenReceiver();
        registerAdbObserver();
        refreshNotificationAndScheduleTick();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (!isServiceRunning || !AdbSettingsHelper.isUsbAdbEnabled(this) || !AutoDisableManager.isAutoDisableEnabled(this)) {
            isServiceRunning = false;
            stopSelf();
            return START_NOT_STICKY;
        }

        // Re-evaluate state on OS START_STICKY restart or if unplugged without an armed timer
        if (intent == null || (!AutoDisableManager.isUsbConnected(this) && AutoDisableManager.getRemainingMillis(this) < 0L)) {
            AutoDisableManager.updateAutoDisableState(this);
        }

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

    private void registerUsbReceiver() {
        if (isReceiverRegistered) return;
        IntentFilter filter = new IntentFilter();
        filter.addAction("android.hardware.usb.action.USB_STATE");
        filter.addAction(Intent.ACTION_POWER_CONNECTED);
        filter.addAction(Intent.ACTION_POWER_DISCONNECTED);

        try {
            ContextCompat.registerReceiver(this, usbStateReceiver, filter, ContextCompat.RECEIVER_EXPORTED);
            isReceiverRegistered = true;
        } catch (Exception e) {
            Log.e(TAG, "Failed to register usbStateReceiver", e);
        }
    }

    private void unregisterUsbReceiver() {
        if (!isReceiverRegistered) return;
        try {
            unregisterReceiver(usbStateReceiver);
        } catch (Exception ignored) {
        }
        isReceiverRegistered = false;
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
            Log.w(TAG, "Failed to register screenStateReceiver", e);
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

    private void registerAdbObserver() {
        if (isAdbObserverRegistered) return;
        if (adbObserver == null) {
            adbObserver = new ContentObserver(serviceHandler) {
                @Override
                public void onChange(boolean selfChange, Uri uri) {
                    AutoDisableManager.updateAutoDisableState(UsbMonitorService.this);
                }
            };
        }
        try {
            getContentResolver().registerContentObserver(
                    Settings.Global.getUriFor(Settings.Global.ADB_ENABLED),
                    false,
                    adbObserver
            );
            isAdbObserverRegistered = true;
        } catch (Exception e) {
            Log.w(TAG, "Failed to register adbObserver", e);
        }
    }

    private void unregisterAdbObserver() {
        if (!isAdbObserverRegistered || adbObserver == null) return;
        try {
            getContentResolver().unregisterContentObserver(adbObserver);
        } catch (Exception ignored) {
        }
        isAdbObserverRegistered = false;
    }

    private void createNotificationChannel() {
        NotificationChannel channel = new NotificationChannel(
                CHANNEL_ID_MONITOR,
                "USB Debugging Active",
                NotificationManager.IMPORTANCE_LOW
        );
        channel.setDescription("Monitors USB cable state to automatically close port when unplugged");
        channel.setShowBadge(false);
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm != null) {
            nm.createNotificationChannel(channel);
        }
    }

    static String formatSubtitle(boolean isConnected, int remainingSec) {
        if (isConnected) {
            return "USB cable connected • Port actively in use";
        } else if (remainingSec > 0) {
            return "Unplugged • Auto-disabling in " + AutoLockUtils.formatRemainingTime(remainingSec);
        } else {
            return "Monitoring physical USB port";
        }
    }

    static long computeNextTickDelayMs(long remainingMillis, boolean isScreenInteractive) {
        if (remainingMillis <= 0L) {
            return 0L;
        }
        if (!isScreenInteractive) {
            return remainingMillis + DEADLINE_SAFETY_BUFFER_MS;
        }
        long msUntilNextSecond = remainingMillis % 1000L;
        if (msUntilNextSecond == 0L) {
            msUntilNextSecond = 1000L;
        }
        return msUntilNextSecond + TICK_SAFETY_BUFFER_MS;
    }

    private static String resolveCurrentSubtitle(Context context) {
        boolean isConnected = AutoDisableManager.isUsbConnected(context);
        int remainingSec = isConnected ? -1 : AutoDisableManager.getRemainingSeconds(context);
        return formatSubtitle(isConnected, remainingSec);
    }

    private static Notification buildNotification(Context context, String subtitle) {
        Intent openIntent = new Intent(context, MainActivity.class);
        openIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pendingOpen = PendingIntent.getActivity(
                context,
                REQ_CODE_OPEN_APP,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        lastPostedSubtitle = subtitle;

        return new NotificationCompat.Builder(context, CHANNEL_ID_MONITOR)
                .setSmallIcon(R.drawable.ic_qs_adb)
                .setContentTitle("USB Debugging Active")
                .setContentText(subtitle)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setContentIntent(pendingOpen)
                .setOngoing(true)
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
                nm.notify(NOTIFICATION_ID_MONITOR, buildNotification(this, currentSubtitle));
            } catch (Exception ignored) {
            }
        }
    }

    private void refreshNotificationAndScheduleTick() {
        serviceHandler.removeCallbacks(countdownTickRunnable);

        if (!isServiceRunning) {
            return;
        }

        if (!AdbSettingsHelper.isUsbAdbEnabled(this) || !AutoDisableManager.isAutoDisableEnabled(this)) {
            isServiceRunning = false;
            stopSelf();
            return;
        }

        boolean isConnected = AutoDisableManager.isUsbConnected(this);
        if (isConnected) {
            postNotificationIfChanged(formatSubtitle(true, -1));
            return;
        }

        long remainingMillis = AutoDisableManager.getRemainingMillis(this);
        if (remainingMillis == 0L) {
            // Countdown expired: enforce auto-disable immediately (also covers delayed inexact alarms)
            AutoDisableManager.executeAutoDisable(this);
            if (isServiceRunning && AdbSettingsHelper.isUsbAdbEnabled(this) && AutoDisableManager.isAutoDisableEnabled(this)) {
                postNotificationIfChanged(formatSubtitle(false, AutoDisableManager.getRemainingSeconds(this)));
            }
            return;
        }

        if (remainingMillis > 0L) {
            int remainingSec = AutoLockUtils.millisToCeilSeconds(remainingMillis);
            postNotificationIfChanged(formatSubtitle(false, remainingSec));

            long nextDelayMs = computeNextTickDelayMs(remainingMillis, isScreenOn);
            serviceHandler.postDelayed(countdownTickRunnable, nextDelayMs);
        } else {
            postNotificationIfChanged(formatSubtitle(false, -1));
        }
    }

    public static void updateNotificationIfRunning(Context context) {
        if (!isServiceRunning || context == null) {
            return;
        }
        UsbMonitorService instance = runningInstance;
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
                nm.notify(NOTIFICATION_ID_MONITOR, buildNotification(context, currentSubtitle));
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
        isServiceRunning = false;
        unregisterUsbReceiver();
        unregisterScreenReceiver();
        unregisterAdbObserver();
        adbObserver = null;
        lastPostedSubtitle = null;
        try {
            stopForeground(STOP_FOREGROUND_REMOVE);
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) {
                nm.cancel(NOTIFICATION_ID_MONITOR);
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
