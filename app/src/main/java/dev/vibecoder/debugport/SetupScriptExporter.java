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
import android.util.Log;
import android.view.View;

import com.google.android.material.snackbar.Snackbar;

import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;

/**
 * Handles generating and exporting 1-click Windows (.bat) and macOS/Linux (.sh) setup scripts
 * into the Downloads directory.
 */
public final class SetupScriptExporter {

    private static final String TAG = "SetupScriptExporter";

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
            "set \"RAMPART_FOUND=\"\r\n" +
            "\"%ADB_BIN%\" -d shell pm path com.samsung.android.rampart 2>nul | findstr /c:\"package:\" >nul\r\n" +
            "if %ERRORLEVEL% EQU 0 (\r\n" +
            "    set \"RAMPART_FOUND=1\"\r\n" +
            ")\r\n" +
            "if defined RAMPART_FOUND (\r\n" +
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

    public static final String SH_GRANT_SCRIPT =
            "#!/usr/bin/env bash\n" +
            "echo \"============================================================\"\n" +
            "echo \"  DebugPort: Grant WRITE_SECURE_SETTINGS (macOS / Linux)\"\n" +
            "echo \"============================================================\"\n" +
            "echo \"\"\n" +
            "ADB_BIN=\"adb\"\n" +
            "if ! command -v adb >/dev/null 2>&1; then\n" +
            "    if [ -x \"$HOME/Library/Android/sdk/platform-tools/adb\" ]; then\n" +
            "        ADB_BIN=\"$HOME/Library/Android/sdk/platform-tools/adb\"\n" +
            "    elif [ -x \"$ANDROID_HOME/platform-tools/adb\" ]; then\n" +
            "        ADB_BIN=\"$ANDROID_HOME/platform-tools/adb\"\n" +
            "    elif [ -x \"$ANDROID_SDK_ROOT/platform-tools/adb\" ]; then\n" +
            "        ADB_BIN=\"$ANDROID_SDK_ROOT/platform-tools/adb\"\n" +
            "    else\n" +
            "        echo \"[ERROR] adb was not found in PATH or standard Android SDK directories.\"\n" +
            "        echo \"Please install Android platform-tools or add adb to your PATH.\"\n" +
            "        exit 1\n" +
            "    fi\n" +
            "fi\n" +
            "echo \"Using ADB from: $ADB_BIN\"\n" +
            "echo \"Waiting for physical device via ADB...\"\n" +
            "if ! \"$ADB_BIN\" -d wait-for-device; then\n" +
            "    echo \"[ERROR] Failed waiting for device via ADB.\"\n" +
            "    exit 1\n" +
            "fi\n" +
            "echo \"Device detected!\"\n" +
            "echo \"Granting permission to dev.vibecoder.debugport...\"\n" +
            "if \"$ADB_BIN\" -d shell pm grant dev.vibecoder.debugport android.permission.WRITE_SECURE_SETTINGS; then\n" +
            "    echo \"============================================================\"\n" +
            "    echo \"[SUCCESS] Permission granted successfully!\"\n" +
            "    echo \"You can now toggle USB and Wireless Debugging from Quick Settings.\"\n" +
            "    echo \"============================================================\"\n" +
            "else\n" +
            "    echo \"============================================================\"\n" +
            "    echo \"[ERROR] Failed to grant permission.\"\n" +
            "    echo \"Please make sure:\"\n" +
            "    echo \"  1. USB Debugging is turned ON in Developer Options.\"\n" +
            "    echo \"  2. Prompt 'Always allow from this computer' was accepted.\"\n" +
            "    echo \"============================================================\"\n" +
            "    exit 1\n" +
            "fi\n";

    public static final String SH_SETUP_SCRIPT =
            "#!/usr/bin/env bash\n" +
            "echo \"============================================================\"\n" +
            "echo \"         DebugPort - 1-Click Setup (macOS / Linux)\"\n" +
            "echo \"============================================================\"\n" +
            "echo \"\"\n" +
            "ADB_BIN=\"adb\"\n" +
            "if ! command -v adb >/dev/null 2>&1; then\n" +
            "    if [ -x \"$HOME/Library/Android/sdk/platform-tools/adb\" ]; then\n" +
            "        ADB_BIN=\"$HOME/Library/Android/sdk/platform-tools/adb\"\n" +
            "    elif [ -x \"$ANDROID_HOME/platform-tools/adb\" ]; then\n" +
            "        ADB_BIN=\"$ANDROID_HOME/platform-tools/adb\"\n" +
            "    elif [ -x \"$ANDROID_SDK_ROOT/platform-tools/adb\" ]; then\n" +
            "        ADB_BIN=\"$ANDROID_SDK_ROOT/platform-tools/adb\"\n" +
            "    else\n" +
            "        echo \"[ERROR] adb was not found in PATH or standard Android SDK directories.\"\n" +
            "        echo \"Please install Android platform-tools or add adb to your PATH.\"\n" +
            "        exit 1\n" +
            "    fi\n" +
            "fi\n" +
            "echo \"Using ADB from: $ADB_BIN\"\n" +
            "echo \"Waiting for physical device via ADB...\"\n" +
            "if ! \"$ADB_BIN\" -d wait-for-device; then\n" +
            "    echo \"[ERROR] Failed waiting for device via ADB.\"\n" +
            "    exit 1\n" +
            "fi\n" +
            "echo \"Device detected!\"\n" +
            "echo \"\"\n" +
            "echo \"[1/2] Checking Samsung Auto Blocker...\"\n" +
            "if \"$ADB_BIN\" -d shell pm path com.samsung.android.rampart 2>/dev/null | grep -q \"package:\"; then\n" +
            "    echo \"Disabling Samsung Auto Blocker...\"\n" +
            "    \"$ADB_BIN\" -d shell pm disable-user --user 0 com.samsung.android.rampart\n" +
            "else\n" +
            "    echo \"Samsung Auto Blocker not present on this device - skipping.\"\n" +
            "fi\n" +
            "echo \"\"\n" +
            "echo \"[2/2] Granting WRITE_SECURE_SETTINGS to DebugPort...\"\n" +
            "if \"$ADB_BIN\" -d shell pm grant dev.vibecoder.debugport android.permission.WRITE_SECURE_SETTINGS; then\n" +
            "    echo \"============================================================\"\n" +
            "    echo \"[SUCCESS] Setup completed successfully!\"\n" +
            "    echo \"DebugPort is ready for 1-tap toggling in Quick Settings.\"\n" +
            "    echo \"============================================================\"\n" +
            "else\n" +
            "    echo \"============================================================\"\n" +
            "    echo \"[ERROR] Setup encountered an issue.\"\n" +
            "    echo \"Please ensure USB Debugging is ON and PC is authorized.\"\n" +
            "    echo \"============================================================\"\n" +
            "    exit 1\n" +
            "fi\n";

    private SetupScriptExporter() {
    }

    public static void exportSetupScripts(Activity activity, ExecutorService executor, Handler mainHandler,
                                          boolean blockerSupported, View anchorView) {
        String baseName = blockerSupported ? "setup_debugport" : "grant_permission";
        String batContent = blockerSupported ? BAT_SETUP_SCRIPT : BAT_GRANT_SCRIPT;
        String shContent = blockerSupported ? SH_SETUP_SCRIPT : SH_GRANT_SCRIPT;

        if (activity == null || activity.isFinishing() || activity.isDestroyed()
                || executor == null || executor.isShutdown()) {
            return;
        }
        View targetView = anchorView != null && anchorView.isAttachedToWindow()
                ? anchorView
                : activity.findViewById(android.R.id.content);

        if (targetView != null) {
            Snackbar.make(targetView, "Exporting " + baseName + " (.bat & .sh)...", Snackbar.LENGTH_SHORT).show();
        }

        Context appContext = activity.getApplicationContext();
        try {
            executor.execute(() -> {
                ContentResolver resolver = appContext.getContentResolver();
                String savedBat = writeToDownloads(resolver, baseName + ".bat", "application/x-bat", batContent);
                String savedSh = writeToDownloads(resolver, baseName + ".sh", "application/x-sh", shContent);
                boolean anySuccess = savedBat != null || savedSh != null;

                mainHandler.post(() -> {
                    if (activity.isFinishing() || activity.isDestroyed()) return;
                    View currentTarget = anchorView != null && anchorView.isAttachedToWindow()
                            ? anchorView
                            : activity.findViewById(android.R.id.content);
                    if (currentTarget == null) return;

                    if (savedBat != null && savedSh != null) {
                        String displayBase = savedBat.endsWith(".bat")
                                ? savedBat.substring(0, savedBat.length() - 4)
                                : savedBat;
                        Snackbar.make(currentTarget, "Saved " + displayBase + " (.bat & .sh) to Downloads", Snackbar.LENGTH_LONG)
                                .setAction("OPEN FOLDER", v -> openDownloadsFolder(activity))
                                .show();
                    } else if (savedBat != null) {
                        Snackbar.make(currentTarget, "Saved " + savedBat + " to Downloads", Snackbar.LENGTH_LONG)
                                .setAction("OPEN FOLDER", v -> openDownloadsFolder(activity))
                                .show();
                    } else if (savedSh != null) {
                        Snackbar.make(currentTarget, "Saved " + savedSh + " to Downloads", Snackbar.LENGTH_LONG)
                                .setAction("OPEN FOLDER", v -> openDownloadsFolder(activity))
                                .show();
                    } else {
                        Snackbar.make(currentTarget, "Failed to export setup scripts to Downloads", Snackbar.LENGTH_SHORT)
                                .show();
                    }
                });
            });
        } catch (RejectedExecutionException e) {
            Log.w(TAG, "Export task rejected; executor was shut down", e);
        }
    }

    private static String writeToDownloads(ContentResolver resolver, String fileName, String mimeType, String content) {
        try {
            Uri queryUri = MediaStore.Downloads.EXTERNAL_CONTENT_URI;
            String selection = MediaStore.MediaColumns.DISPLAY_NAME + " = ?";
            String[] selectionArgs = new String[]{fileName};

            Uri targetUri = null;
            try (Cursor cursor = resolver.query(queryUri, new String[]{MediaStore.MediaColumns._ID}, selection, selectionArgs, null)) {
                if (cursor != null && cursor.moveToFirst()) {
                    long id = cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID));
                    targetUri = ContentUris.withAppendedId(queryUri, id);
                }
            } catch (Exception e) {
                Log.w(TAG, "Failed querying existing file in Downloads: " + fileName, e);
            }

            if (targetUri != null) {
                try {
                    try (OutputStream os = resolver.openOutputStream(targetUri, "rwt")) {
                        if (os != null) {
                            os.write(content.getBytes(StandardCharsets.UTF_8));
                            os.flush();
                            return fileName;
                        }
                    }
                } catch (Exception overwriteFailed) {
                    Log.d(TAG, "Overwrite in-place failed for " + fileName + ", will attempt insert: " + overwriteFailed.getMessage());
                    targetUri = null;
                }
            }

            try {
                resolver.delete(queryUri, selection, selectionArgs);
            } catch (Exception e) {
                Log.d(TAG, "Could not delete old entry for " + fileName + ": " + e.getMessage());
            }

            ContentValues values = new ContentValues();
            values.put(MediaStore.MediaColumns.DISPLAY_NAME, fileName);
            values.put(MediaStore.MediaColumns.MIME_TYPE, mimeType);
            values.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
            values.put(MediaStore.MediaColumns.IS_PENDING, 1);

            Uri uri = resolver.insert(queryUri, values);
            if (uri != null) {
                String actualFileName = fileName;
                try (Cursor nameCursor = resolver.query(uri, new String[]{MediaStore.MediaColumns.DISPLAY_NAME}, null, null, null)) {
                    if (nameCursor != null && nameCursor.moveToFirst()) {
                        actualFileName = nameCursor.getString(nameCursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME));
                    }
                } catch (Exception ignored) {
                }

                try {
                    try (OutputStream os = resolver.openOutputStream(uri, "wt")) {
                        if (os != null) {
                            os.write(content.getBytes(StandardCharsets.UTF_8));
                            os.flush();
                        }
                    }
                    values.clear();
                    values.put(MediaStore.MediaColumns.IS_PENDING, 0);
                    resolver.update(uri, values, null, null);
                    return actualFileName;
                } catch (Exception writeErr) {
                    try {
                        resolver.delete(uri, null, null);
                    } catch (Exception ignored) {
                    }
                    throw writeErr;
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Failed to write " + fileName + " to Downloads", e);
        }
        return null;
    }

    public static void openDownloadsFolder(Context context) {
        if (context == null) return;
        try {
            Intent intent = new Intent(DownloadManager.ACTION_VIEW_DOWNLOADS);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(intent);
        } catch (Exception e) {
            Log.w(TAG, "DownloadManager.ACTION_VIEW_DOWNLOADS unavailable; attempting document provider fallback", e);
            try {
                Intent intent = new Intent(Intent.ACTION_VIEW);
                Uri uri = Uri.parse("content://com.android.externalstorage.documents/document/primary:Download");
                intent.setDataAndType(uri, "vnd.android.document/directory");
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);
                context.startActivity(intent);
            } catch (Exception fallbackErr) {
                Log.w(TAG, "Fallback document provider view also failed", fallbackErr);
                try {
                    android.widget.Toast.makeText(context, "Unable to open file manager; please check your Downloads folder manually", android.widget.Toast.LENGTH_LONG).show();
                } catch (Exception ignored) {
                }
            }
        }
    }
}
