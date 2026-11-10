package dev.vibecoder.debugport;

import android.annotation.SuppressLint;
import android.app.PendingIntent;
import android.content.Intent;
import android.database.ContentObserver;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;
import android.util.Log;

public class UsbDebugTileService extends TileService {

    private static final String TAG = "UsbDebugTileService";
    private static final int REQ_CODE_USB_TILE_PERM = 202;

    private ContentObserver adbObserver;
    private boolean isAdbObserverRegistered = false;

    @Override
    public void onStartListening() {
        super.onStartListening();
        updateTileState();
        AutoDisableManager.updateAutoDisableState(this);

        if (!isAdbObserverRegistered) {
            if (adbObserver == null) {
                adbObserver = new ContentObserver(new Handler(Looper.getMainLooper())) {
                    @Override
                    public void onChange(boolean selfChange, Uri uri) {
                        updateTileState();
                        AutoDisableManager.updateAutoDisableState(UsbDebugTileService.this);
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
            } catch (Exception ignored) {
            }
        }
    }

    @Override
    public void onStopListening() {
        super.onStopListening();
        if (isAdbObserverRegistered && adbObserver != null) {
            try {
                getContentResolver().unregisterContentObserver(adbObserver);
            } catch (Exception ignored) {
            }
            isAdbObserverRegistered = false;
        }
    }

    @Override
    public void onDestroy() {
        onStopListening();
        adbObserver = null;
        super.onDestroy();
    }

    @Override
    public void onClick() {
        super.onClick();
        Log.d(TAG, "onClick triggered! Checking permission...");

        if (!AdbSettingsHelper.hasSecureSettingsPermission(this)) {
            Log.d(TAG, "Permission missing. Launching MainActivity with permission modal...");
            openPermissionModal();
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
        boolean isAdbOn = AdbSettingsHelper.isUsbAdbEnabled(this);
        boolean targetState = !isAdbOn;

        try {
            AdbSettingsHelper.setUsbAdbEnabled(this, targetState);
        } catch (SecurityException e) {
            Log.e(TAG, "SecurityException while toggling ADB", e);
            openPermissionModal();
        }

        updateTileState();
        AutoDisableManager.updateAutoDisableState(this);
    }

    private void openPermissionModal() {
        Intent intent = new Intent(this, MainActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        intent.putExtra("SHOW_PERMISSION_MODAL", true);

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                PendingIntent pendingIntent = PendingIntent.getActivity(
                        this,
                        REQ_CODE_USB_TILE_PERM,
                        intent,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
                );
                startActivityAndCollapse(pendingIntent);
            } else {
                startActivityAndCollapseLegacy(intent);
            }
        } catch (Exception e) {
            Log.e(TAG, "Failed to startActivityAndCollapse", e);
            AutoDisableManager.showPermissionMissingNotification(this);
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

        boolean hasPermission = AdbSettingsHelper.hasSecureSettingsPermission(this);

        if (!hasPermission) {
            tile.setState(Tile.STATE_UNAVAILABLE);
            tile.setLabel(getString(R.string.tile_label));
            tile.setSubtitle("Setup required");
        } else {
            boolean isAdbOn = AdbSettingsHelper.isUsbAdbEnabled(this);
            tile.setState(isAdbOn ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
            tile.setLabel(getString(R.string.tile_label));
            tile.setSubtitle(null);
        }
        tile.updateTile();
    }
}
