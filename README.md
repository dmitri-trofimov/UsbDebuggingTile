# DebugPort

An open-source Quick Settings tile suite and Material 3 Expressive companion app for Android that brings instant **1-tap USB Debugging and Wireless Debugging toggling** to your status bar — with automatic port-lock timers and an ADB heartbeat CLI for AI coding agents.

Keep your physical USB port and Wi-Fi ADB daemon closed against juice-jacking and LAN exposure by default, opening them only while actively developing.

---

## Features

- ⚡ **Dual 1-Tap Quick Settings Tiles**:
  - **USB Debugging**: Toggle physical `adb` directly from Quick Settings without digging through Developer Options.
  - **Wireless Debugging** *(Android 11+)*: Toggle `adb_wifi_enabled` from Quick Settings with clean status subtitles and automatic Wi-Fi panel fallback when offline.
- 📡 **Live Local `IP:Port` Discovery**:
  - Foreground-only mDNS (`_adb-tls-connect._tcp`) resolution displays your active `<ip>:<port>` and `adb connect` command with 1-tap **Copy** and **Share**, plus a direct shortcut into Android's system **Wireless debugging** screen for QR/code pairing.
- ⏱️ **Independent Auto-Off Timers**:
  - **Turn Off on Unplug**: Automatically closes USB Debugging after unplugging the cable (`1m`, `5m`, `10m`, `15m`, `30m`, `1h`).
  - **Session Timeout (Wireless)**: Automatically closes Wireless Debugging after a fixed time limit (`5m`, `15m`, `30m`, `1h`, `2h`, `4h`) even while staying on a trusted Wi-Fi network.
  - Doze-resilient exact wakeup alarms (`AlarmManager.setExactAndAllowWhileIdle`) and lockscreen-authenticated **Re-enable** notifications.
- 🤖 **ADB Timer Reset CLI (AI Agents & Scripts)**:
  - Protected `SHELL_UID` endpoint lets AI coding agents or build scripts extend an active session mid-task without exposing controls to installed apps.
- 🎨 **Material 3 Expressive Design**:
  - **Segmented Feature Capsules**: Paired toggle + timer cards (`28dp` outer / `8dp` inner corners) with zero nested card clutter.
  - **Semantic Transport Palettes & Calm Sub-Controls**: **USB-3.0 Cobalt Blue** for USB and **RF Spectrum Indigo-Violet** for Wireless when active, while idle Auto-Lock controls recede into calm `Secondary` tones.
- 🛡️ **Samsung One UI & Auto Blocker Awareness**: Built-in detection for Samsung Auto Blocker (`com.samsung.android.rampart`) and 1-click cross-platform PC setup script export (`.bat` and `.sh`).

---

## One-Time Setup (Prerequisites)

Because Android protects system-level developer toggles, grant `WRITE_SECURE_SETTINGS` once via ADB:

### Option A: 1-Click Script (Recommended)
1. Open **DebugPort** on your phone.
2. Tap **Export 1-Click Setup Script (.bat & .sh)**.
3. Connect your device to your computer via USB cable.
4. Open your phone's `Download` folder on your computer:
   - **Windows:** Double-click `setup_debugport.bat`
   - **macOS / Linux:** Run `bash setup_debugport.sh`

### Option B: Manual ADB Commands
```bash
# 1. Authorize DebugPort to toggle USB & Wireless debugging
adb shell pm grant dev.vibecoder.debugport android.permission.WRITE_SECURE_SETTINGS

# 2. (Samsung One UI only) If Auto Blocker blocks developer cable commands:
adb shell pm disable-user --user 0 com.samsung.android.rampart
```

> **Note for Wireless Debugging:** The first time you join a new Wi-Fi network, authorize it once in **System Wireless Debugging** (*"Always allow on this network"*) so 1-tap Quick Settings toggling works without prompts.

---

## ADB Timer Reset CLI (AI Coding Agents)

When developing over Wireless ADB with **Session Timeout** enabled, an AI agent or build script can reset the countdown back to your configured slider limit so the port does not close mid-task:

```bash
# Reset the active Wireless Session Timeout timer (aliases: heartbeat, keepalive)
adb shell content call --uri content://dev.vibecoder.debugport --method reset

# Reset the USB unplug grace timer instead (or use --arg all for both)
adb shell content call --uri content://dev.vibecoder.debugport --method reset --arg usb

# Query live USB & Wireless status and remaining seconds
adb shell content call --uri content://dev.vibecoder.debugport --method status
```

---

## Adding the Tiles to Quick Settings

1. Swipe down twice from the top of your screen to open the full Quick Settings panel.
2. Tap the **Edit** (pencil) icon.
3. Drag **USB Debugging** and/or **Wireless Debugging** into your active tile grid.

---

## Building from Source

### Requirements
- **JDK 17** or higher
- **Android SDK** (API 34 / Android 14)

### Build Commands
```bash
# Build the debug APK
./gradlew assembleDebug

# Install directly to your connected device
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

---

## Tech Stack & Architecture

- **Language**: Java 17
- **UI Framework**: Material Components for Android (`com.google.android.material:material:1.12.0`)
- **Target SDK**: Android 14 (API 34)
- **Minimum SDK**: Android 11 (API 30)
- **Core APIs**: `TileService`, `Settings.Global` (`adb_enabled`, `adb_wifi_enabled`), `NsdManager` (`_adb-tls-connect._tcp`), `AlarmManager`, `ContentProvider`, `Google Play Billing`

---

## Support the Project

DebugPort is 100% free, ad-free, and open-source. If it saves you time or makes your developer workflow smoother, you can optionally support ongoing development:
- **Buy me a coffee**: Tap the coffee icon in the top app bar or the footer capsule in the app to support via Google Play / Google Pay.
- **Star the repository**: Give the project a ⭐ on GitHub to help others discover it.

---

## License

This project is licensed under the MIT License.
