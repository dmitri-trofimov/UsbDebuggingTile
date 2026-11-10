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
import android.os.Build;
import android.os.IBinder;
import android.util.Log;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;

/**
 * Foreground service that dynamically registers kernel USB_STATE and power connect/disconnect
 * events while USB Debugging and Auto-Lock are active, ensuring instant cable disconnect
 * detection on Android 8.0+ (API 26+) where manifest broadcast receivers for implicit broadcasts
 * are blocked by the OS.
 */
public class UsbMonitorService extends Service {

    private static final String TAG = "UsbMonitorService";
    public static final String CHANNEL_ID_MONITOR = "channel_usb_monitor";
    public static final int NOTIFICATION_ID_MONITOR = 2001;
    private static final int REQ_CODE_OPEN_APP = 301;

    private static volatile boolean isServiceRunning = false;
    private static volatile String lastPostedSubtitle = null;
    private boolean isReceiverRegistered = false;

    public static boolean isRunning() {
        return isServiceRunning;
    }

    private final BroadcastReceiver usbStateReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null) return;
            Log.d(TAG, "Dynamic USB broadcast received: " + intent.getAction());
            AutoDisableManager.updateAutoDisableState(context);
            updateNotification();
        }
    };

    public static void syncServiceState(Context context) {
        if (context == null) return;
        boolean shouldRun = AdbSettingsHelper.isUsbAdbEnabled(context)
                && AutoDisableManager.isAutoDisableEnabled(context);

        Intent intent = new Intent(context, UsbMonitorService.class);
        try {
            if (shouldRun) {
                if (!isServiceRunning) {
                    ContextCompat.startForegroundService(context, intent);
                }
            } else {
                isServiceRunning = false;
                context.stopService(intent);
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
        } catch (Exception e) {
            Log.e(TAG, "Failed to startForeground; aborting UsbMonitorService", e);
            isServiceRunning = false;
            stopSelf();
            return;
        }

        registerUsbReceiver();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (!isServiceRunning || !AdbSettingsHelper.isUsbAdbEnabled(this) || !AutoDisableManager.isAutoDisableEnabled(this)) {
            isServiceRunning = false;
            stopSelf();
            return START_NOT_STICKY;
        }

        updateNotification();
        return START_STICKY;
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

    private static String resolveCurrentSubtitle(Context context) {
        boolean isConnected = AutoDisableManager.isUsbConnected(context);
        int remainingSec = AutoDisableManager.getRemainingSeconds(context);

        if (isConnected) {
            return "USB cable connected • Port actively in use";
        } else if (remainingSec > 0) {
            return "Unplugged • Auto-disabling in " + (remainingSec >= 60 ? (remainingSec / 60) + "m" : remainingSec + "s");
        } else {
            return "Monitoring physical USB port";
        }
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
                .setCategory(NotificationCompat.CATEGORY_SERVICE)
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
                .build();
    }

    public static void updateNotificationIfRunning(Context context) {
        if (!isServiceRunning || context == null) {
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

    private void updateNotification() {
        updateNotificationIfRunning(this);
    }

    @Override
    public void onDestroy() {
        isServiceRunning = false;
        unregisterUsbReceiver();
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
