$ErrorActionPreference = "Stop"

# Locate adb
$adbCmd = "adb"
if (-not (Get-Command "adb" -ErrorAction SilentlyContinue)) {
    $fallbackAdb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
    if (Test-Path $fallbackAdb) {
        $adbCmd = $fallbackAdb
    } else {
        Write-Error "adb could not be found in PATH or in $env:LOCALAPPDATA\Android\Sdk\platform-tools\. Please install Android SDK platform-tools."
        exit 1
    }
}

Write-Host "Waiting for physical USB device via $adbCmd..."
& $adbCmd -d wait-for-device
if ($LASTEXITCODE -ne 0) {
    Write-Error "Failed waiting for device via adb"
    exit 1
}

$state = (& $adbCmd -d get-state 2>$null)
if ($state) { $state = $state.Trim() }
Write-Host "Device state: $state"
if ($state -ne "device") {
    Write-Error "Device is not in 'device' state (currently '$state' - may need RSA authorization on phone screen)."
    exit 1
}

$rampartPath = & $adbCmd -d shell pm path com.samsung.android.rampart 2>$null
if ($rampartPath -match "package:") {
    Write-Host "1. Freezing Samsung Auto Blocker..."
    & $adbCmd -d shell pm disable-user --user 0 com.samsung.android.rampart
} else {
    Write-Host "1. Samsung Auto Blocker not present on this device (skipping)..."
}

$apkPath = "$PSScriptRoot\app\build\outputs\apk\debug\app-debug.apk"
if (-not (Test-Path $apkPath)) {
    Write-Error "Debug APK not found at $apkPath. Please run './gradlew assembleDebug' first."
    exit 1
}

Write-Host "2. Installing DebugPort APK..."
& $adbCmd -d install -r $apkPath
if ($LASTEXITCODE -ne 0) {
    Write-Error "Failed to install APK"
    exit 1
}

Write-Host "3. Granting WRITE_SECURE_SETTINGS permission..."
& $adbCmd -d shell pm grant dev.vibecoder.debugport android.permission.WRITE_SECURE_SETTINGS
if ($LASTEXITCODE -ne 0) {
    Write-Error "Failed to grant WRITE_SECURE_SETTINGS permission"
    exit 1
}

Write-Host "============================================================"
Write-Host "Setup completed successfully!"
Write-Host "DebugPort is now authorized for 1-tap USB and Wireless toggling."
Write-Host "============================================================"
