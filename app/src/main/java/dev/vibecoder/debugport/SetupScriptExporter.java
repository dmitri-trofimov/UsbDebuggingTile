package dev.vibecoder.debugport;

import android.app.Activity;
import android.app.DownloadManager;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Environment;
import android.os.Handler;
import android.provider.MediaStore;
import android.view.View;

import com.google.android.material.snackbar.Snackbar;

import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;

/**
 * Handles generating and exporting 1-click Windows setup batch files into the Downloads directory.
 */
public final class SetupScriptExporter {

    public static final String CMD_GRANT =
            "adb shell pm grant dev.vibecoder.debugport android.permission.WRITE_SECURE_SETTINGS";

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

    private SetupScriptExporter() {
    }

    public static void exportBatchFile(Activity activity, ExecutorService executor, Handler mainHandler,
                                       String fileName, String content, View anchorView) {
        if (activity == null) return;
        View targetView = anchorView != null && anchorView.isAttachedToWindow()
                ? anchorView
                : activity.findViewById(android.R.id.content);

        if (targetView != null) {
            Snackbar.make(targetView, "Exporting " + fileName + "...", Snackbar.LENGTH_SHORT).show();
        }

        executor.execute(() -> {
            boolean success = false;
            String errorMsg = null;
            try {
                ContentResolver resolver = activity.getContentResolver();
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
                if (activity.isFinishing() || activity.isDestroyed()) return;
                View currentTarget = anchorView != null && anchorView.isAttachedToWindow()
                        ? anchorView
                        : activity.findViewById(android.R.id.content);
                if (currentTarget == null) return;

                if (finalSuccess) {
                    Snackbar.make(currentTarget, "Saved " + fileName + " to Downloads", Snackbar.LENGTH_LONG)
                            .setAction("OPEN FOLDER", v -> openDownloadsFolder(activity))
                            .show();
                } else {
                    Snackbar.make(currentTarget, "Failed to export: " + (finalError != null ? finalError : "Could not create file"), Snackbar.LENGTH_SHORT)
                            .show();
                }
            });
        });
    }

    public static void openDownloadsFolder(Context context) {
        try {
            Intent intent = new Intent(DownloadManager.ACTION_VIEW_DOWNLOADS);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(intent);
        } catch (Exception e) {
            try {
                Intent intent = new Intent(Intent.ACTION_VIEW);
                Uri uri = Uri.parse("content://com.android.externalstorage.documents/document/primary:Download");
                intent.setDataAndType(uri, "vnd.android.document/directory");
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                context.startActivity(intent);
            } catch (Exception ignored) {
            }
        }
    }
}
