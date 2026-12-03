<#
.SYNOPSIS
    Pixel 4a (sunfish) + LineageOS -> Dedicated rabbitOS 3 Optimizer & Debloater (Windows PowerShell)
.DESCRIPTION
    Safely disables non-essential LineageOS/AOSP apps via `pm disable-user --user 0` (100% reversible),
    grants rabbit OS3 launcher permissions, enables OLED Dark Mode for system panels, and frees RAM.
.EXAMPLE
    .\scripts\debloat-pixel4a-lineageos.ps1 -ApkPath .\app\build\outputs\apk\debug\app-debug.apk
    .\scripts\debloat-pixel4a-lineageos.ps1 -NoPhone -DisableGapps -DisableStockLauncher
#>

param(
    [string]$ApkPath = "",
    [switch]$NoPhone,
    [switch]$DisableGapps,
    [switch]$DisableStockLauncher,
    [switch]$DryRun
)

$ErrorActionPreference = "Stop"
$LauncherPkg = "com.rabbitos3.launcher"
$LauncherActivity = "com.rabbitos3.launcher/.MainActivity"

function Invoke-Adb {
    param([string[]]$ArgsList)
    if ($DryRun) {
        Write-Host "[dry-run] adb $($ArgsList -join ' ')"
    } else {
        & adb @ArgsList 2>$null | Out-Null
    }
}

if (-not (Get-Command adb -ErrorAction SilentlyContinue)) {
    Write-Error "adb not found in PATH. Install Android Platform-Tools first."
    exit 1
}

$state = (& adb get-state 2>$null)
if ($state -ne "device") {
    Write-Error "No authorized Android device detected. Enable USB Debugging and connect your Pixel 4a."
    exit 1
}

$model = (& adb shell getprop ro.product.model).Trim()
$androidVer = (& adb shell getprop ro.build.version.release).Trim()
Write-Host "Connected: $model - Android $androidVer`n"

$installedRaw = (& adb shell pm list packages) -join "`n"
function Disable-IfInstalled([string]$Pkg) {
    if ($installedRaw -match "(?m)^package:$([regex]::Escape($Pkg))\r?$") {
        Write-Host "  -> disabling $Pkg"
        Invoke-Adb @("shell", "pm", "disable-user", "--user", "0", $Pkg)
    }
}

# 1. Install APK
if ($ApkPath -ne "") {
    Write-Host "[1/5] Installing $ApkPath..."
    Invoke-Adb @("install", "-r", "-g", $ApkPath)
    $installedRaw = (& adb shell pm list packages) -join "`n"
} elseif (Test-Path "app\build\outputs\apk\release\app-release.apk") {
    Write-Host "[1/5] Installing optimized release APK..."
    Invoke-Adb @("install", "-r", "-g", "app\build\outputs\apk\release\app-release.apk")
    $installedRaw = (& adb shell pm list packages) -join "`n"
} elseif (Test-Path "app\build\outputs\apk\debug\app-debug.apk") {
    Write-Host "[1/5] Installing local debug APK..."
    Invoke-Adb @("install", "-r", "-g", "app\build\outputs\apk\debug\app-debug.apk")
    $installedRaw = (& adb shell pm list packages) -join "`n"
} else {
    Write-Host "[1/5] Skipping APK install (pass -ApkPath to install)."
}

$launcherInstalled = $installedRaw -match "(?m)^package:$([regex]::Escape($LauncherPkg))\r?$"

# 2. Configure launcher
if ($launcherInstalled) {
    Write-Host "[2/5] Configuring rabbit OS3 launcher permissions & Home default..."
    $perms = @(
        "android.permission.RECORD_AUDIO",
        "android.permission.CAMERA",
        "android.permission.ACCESS_FINE_LOCATION",
        "android.permission.ACCESS_COARSE_LOCATION",
        "android.permission.BLUETOOTH_CONNECT"
    )
    foreach ($p in $perms) {
        Invoke-Adb @("shell", "pm", "grant", $LauncherPkg, $p)
    }
    Invoke-Adb @("shell", "appops", "set", $LauncherPkg, "WRITE_SETTINGS", "allow")
    Invoke-Adb @("shell", "dumpsys", "deviceidle", "whitelist", "+$LauncherPkg")
    Invoke-Adb @("shell", "cmd", "package", "set-home-activity", $LauncherActivity)
} else {
    Write-Host "[2/5] Warning: $LauncherPkg not installed yet."
}

# 3. Debloat LineageOS / AOSP safely (WebView, Settings, SystemUI, IME untouched)
Write-Host "[3/5] Disabling unnecessary LineageOS / AOSP apps..."
$lineageBloat = @(
    "org.lineageos.etar",
    "com.android.calendar",
    "com.android.contacts",
    "org.lineageos.glimpse",
    "com.android.gallery3d",
    "org.lineageos.twelve",
    "org.lineageos.eleven",
    "org.lineageos.audiofx",
    "org.lineageos.jelly",
    "org.lineageos.recorder",
    "org.lineageos.camelot",
    "org.lineageos.backgrounds",
    "com.android.calculator2",
    "com.android.deskclock",
    "com.android.email",
    "com.android.wallpaper.livepicker",
    "com.android.dreams.basic",
    "com.android.dreams.phototable",
    "com.android.printspooler",
    "com.android.bips",
    "com.android.bookmarkprovider",
    "com.android.egg",
    "com.stevesoltys.seedvault",
    "com.android.simappdialog",
    "com.android.stk",
    "com.android.emergency",
    "com.android.managedprovisioning",
    "com.android.traceur"
)
foreach ($pkg in $lineageBloat) { Disable-IfInstalled $pkg }

if ($NoPhone) {
    Write-Host "  [-NoPhone] Disabling Dialer & Messaging..."
    foreach ($pkg in @("com.android.dialer", "com.android.messaging", "com.google.android.dialer", "com.google.android.apps.messaging")) {
        Disable-IfInstalled $pkg
    }
}

if ($DisableGapps) {
    Write-Host "  [-DisableGapps] Disabling non-essential Google apps (keeping WebView)..."
    $gapps = @(
        "com.google.android.youtube",
        "com.google.android.apps.maps",
        "com.google.android.gm",
        "com.google.android.apps.photos",
        "com.google.android.apps.docs",
        "com.google.android.videos",
        "com.google.android.apps.youtube.music",
        "com.google.android.googlequicksearchbox",
        "com.google.android.apps.wellbeing",
        "com.google.android.calendar",
        "com.google.android.contacts",
        "com.google.android.deskclock",
        "com.google.android.calculator",
        "com.google.android.feedback",
        "com.google.android.marvin.talkback",
        "com.google.android.projection.gearhead"
    )
    foreach ($pkg in $gapps) { Disable-IfInstalled $pkg }
}

if ($DisableStockLauncher -and $launcherInstalled) {
    Write-Host "  [-DisableStockLauncher] Disabling LineageOS Trebuchet..."
    Disable-IfInstalled "com.android.launcher3"
}

# 4. Performance & OLED coherence
Write-Host "[4/5] Applying OLED dark theme & performance tweaks..."
Invoke-Adb @("shell", "cmd", "uimode", "night", "yes")
Invoke-Adb @("shell", "settings", "put", "global", "window_animation_scale", "0.25")
Invoke-Adb @("shell", "settings", "put", "global", "transition_animation_scale", "0.25")
Invoke-Adb @("shell", "settings", "put", "global", "animator_duration_scale", "0.25")
Invoke-Adb @("shell", "settings", "put", "global", "cached_apps_freezer", "enabled")
Invoke-Adb @("shell", "settings", "put", "global", "ble_scan_always_enabled", "0")
Invoke-Adb @("shell", "settings", "put", "global", "wifi_scan_always_enabled", "0")

# 5. Launch
Write-Host "[5/5] Launching rabbit OS3..."
if ($launcherInstalled) {
    Invoke-Adb @("shell", "am", "start", "-n", $LauncherActivity)
}

Write-Host "`nDone! Your Pixel 4a is now optimized as a dedicated rabbit OS3 device."
