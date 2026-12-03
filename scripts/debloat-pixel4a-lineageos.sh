#!/usr/bin/env bash
set -euo pipefail

# ==============================================================================
# Pixel 4a (sunfish) + LineageOS -> Dedicated rabbitOS 3 Optimizer & Debloater
# ==============================================================================
# Safely disables non-essential apps using `pm disable-user --user 0`
# (100% reversible with ./scripts/restore-lineageos.sh) and configures
# com.rabbitos3.launcher as your dedicated rabbit r1-style Home OS.
#
# Usage:
#   ./scripts/debloat-pixel4a-lineageos.sh [OPTIONS]
#
# Options:
#   --apk <path>              Install APK before optimizing
#   --no-phone                Also disable Dialer & SMS/Messaging (pure Wi-Fi r1)
#   --disable-gapps           Disable non-essential Google/MindTheGapps apps
#                             (NEVER disables Android/Google WebView)
#   --disable-stock-launcher  Disable LineageOS Trebuchet after setting OS3 default
#   --dry-run                 Print commands without modifying the device
# ==============================================================================

LAUNCHER_PKG="com.rabbitos3.launcher"
LAUNCHER_ACTIVITY="com.rabbitos3.launcher/.MainActivity"

APK_PATH=""
MODEL_PATH=""
NO_PHONE=false
DISABLE_GAPPS=false
DISABLE_STOCK_LAUNCHER=false
DRY_RUN=false

while [[ $# -gt 0 ]]; do
  case "$1" in
    --apk)
      APK_PATH="${2:-}"
      shift 2
      ;;
    --push-model)
      MODEL_PATH="${2:-}"
      shift 2
      ;;
    --no-phone)
      NO_PHONE=true
      shift
      ;;
    --disable-gapps)
      DISABLE_GAPPS=true
      shift
      ;;
    --disable-stock-launcher)
      DISABLE_STOCK_LAUNCHER=true
      shift
      ;;
    --dry-run)
      DRY_RUN=true
      shift
      ;;
    -h|--help)
      sed -n '3,22p' "$0"
      exit 0
      ;;
    *)
      echo "Unknown option: $1"
      exit 1
      ;;
  esac
done

run_adb() {
  if [[ "$DRY_RUN" == true ]]; then
    echo "[dry-run] adb $*"
  else
    adb "$@"
  fi
}

disable_if_installed() {
  local pkg="$1"
  if adb shell pm list packages "$pkg" 2>/dev/null | grep -qx "package:${pkg}"; then
    echo "  -> disabling $pkg"
    run_adb shell pm disable-user --user 0 "$pkg" >/dev/null 2>&1 || true
  fi
}

if ! command -v adb >/dev/null 2>&1; then
  echo "Error: adb not found in PATH. Install Android platform-tools first."
  exit 1
fi

DEVICE_STATE="$(adb get-state 2>/dev/null || true)"
if [[ "$DEVICE_STATE" != "device" ]]; then
  echo "Error: No authorized Android device detected. Enable USB Debugging and connect your Pixel 4a."
  exit 1
fi

MODEL="$(adb shell getprop ro.product.model | tr -d '\r')"
CODENAME="$(adb shell getprop ro.product.device | tr -d '\r')"
ANDROID_VER="$(adb shell getprop ro.build.version.release | tr -d '\r')"
echo "Connected: $MODEL ($CODENAME) - Android $ANDROID_VER"
echo

# 1. Optional APK install
if [[ -n "$APK_PATH" ]]; then
  echo "[1/5] Installing $APK_PATH..."
  run_adb install -r -g "$APK_PATH"
elif [[ -f "app/build/outputs/apk/release/app-release.apk" ]]; then
  echo "[1/5] Found optimized release APK, installing..."
  run_adb install -r -g "app/build/outputs/apk/release/app-release.apk"
elif [[ -f "app/build/outputs/apk/debug/app-debug.apk" ]]; then
  echo "[1/5] Found local debug APK, installing..."
  run_adb install -r -g "app/build/outputs/apk/debug/app-debug.apk"
else
  echo "[1/5] Skipping APK install (pass --apk path/to/app.apk to install automatically)."
fi

# Verify launcher is installed before touching home/launcher settings
LAUNCHER_INSTALLED=false
if adb shell pm list packages "$LAUNCHER_PKG" 2>/dev/null | grep -qx "package:${LAUNCHER_PKG}"; then
  LAUNCHER_INSTALLED=true
fi

# 2. Configure launcher permissions, Doze whitelist, and default Home
if [[ "$LAUNCHER_INSTALLED" == true ]]; then
  echo "[2/5] Configuring rabbit OS3 launcher permissions & Home default..."
  for perm in \
    android.permission.RECORD_AUDIO \
    android.permission.CAMERA \
    android.permission.ACCESS_FINE_LOCATION \
    android.permission.ACCESS_COARSE_LOCATION \
    android.permission.BLUETOOTH_CONNECT
  do
    run_adb shell pm grant "$LAUNCHER_PKG" "$perm" >/dev/null 2>&1 || true
  done

  # Allow integrated Rabbit Settings to adjust system brightness & screen timeout directly
  run_adb shell appops set "$LAUNCHER_PKG" WRITE_SETTINGS allow >/dev/null 2>&1 || true

  # Prevent Doze from killing OS3 background WebSocket/session
  run_adb shell dumpsys deviceidle whitelist "+${LAUNCHER_PKG}" >/dev/null 2>&1 || true

  # Set as default Home launcher
  run_adb shell cmd package set-home-activity "$LAUNCHER_ACTIVITY" >/dev/null 2>&1 || true

  # Optional: push offline .litertlm model directly into app files/models/
  if [[ -n "$MODEL_PATH" && -f "$MODEL_PATH" ]]; then
    MODEL_BASE="$(basename "$MODEL_PATH")"
    echo "  -> pushing offline model $MODEL_BASE to Pixel 4a..."
    run_adb push "$MODEL_PATH" "/data/local/tmp/${MODEL_BASE}"
    run_adb shell run-as "$LAUNCHER_PKG" mkdir -p files/models
    run_adb shell run-as "$LAUNCHER_PKG" cp "/data/local/tmp/${MODEL_BASE}" "files/models/${MODEL_BASE}"
    run_adb shell rm -f "/data/local/tmp/${MODEL_BASE}"
  fi
else
  echo "[2/5] Warning: $LAUNCHER_PKG is not installed yet. Skipping launcher setup."
fi

# 3. Safely disable unnecessary LineageOS / AOSP apps
# NOTE: SystemUI, Settings, WebView, Keyboard (IME), NetworkStack & PermissionController are NEVER touched.
echo "[3/5] Disabling unnecessary LineageOS / AOSP apps (reversible)..."
LINEAGE_BLOAT=(
  "org.lineageos.etar"                 # Calendar
  "com.android.calendar"               # AOSP Calendar
  "com.android.contacts"               # Contacts
  "org.lineageos.glimpse"              # Gallery (LineageOS 21+)
  "com.android.gallery3d"              # Legacy Gallery
  "org.lineageos.twelve"               # Music (LineageOS 22+)
  "org.lineageos.eleven"               # Legacy Music
  "org.lineageos.audiofx"              # AudioFX
  "org.lineageos.jelly"                # Jelly Browser (WebView stays intact!)
  "org.lineageos.recorder"             # Screen/Voice Recorder
  "org.lineageos.camelot"              # PDF Viewer
  "org.lineageos.backgrounds"          # LineageOS Wallpapers
  "com.android.calculator2"            # Calculator
  "com.android.deskclock"              # Clock
  "com.android.email"                  # Email
  "com.android.wallpaper.livepicker"   # Live Wallpaper Picker
  "com.android.dreams.basic"           # Basic Screensavers
  "com.android.dreams.phototable"      # Photo Screensaver
  "com.android.printspooler"           # Print Spooler
  "com.android.bips"                   # Built-in Print Service
  "com.android.bookmarkprovider"       # Browser Bookmarks
  "com.android.egg"                    # Easter Egg
  "com.stevesoltys.seedvault"          # Seedvault Backup
  "com.android.simappdialog"           # SIM App Dialog
  "com.android.stk"                    # SIM Toolkit
  "com.android.emergency"              # Emergency Info
  "com.android.managedprovisioning"    # Work Profile Setup
  "com.android.traceur"                # System Tracing
)

for pkg in "${LINEAGE_BLOAT[@]}"; do
  disable_if_installed "$pkg"
done

if [[ "$NO_PHONE" == true ]]; then
  echo "  [--no-phone] Disabling Dialer & Messaging..."
  for pkg in \
    "com.android.dialer" \
    "com.android.messaging" \
    "com.google.android.dialer" \
    "com.google.android.apps.messaging"
  do
    disable_if_installed "$pkg"
  done
fi

if [[ "$DISABLE_GAPPS" == true ]]; then
  echo "  [--disable-gapps] Disabling non-essential Google apps (keeping WebView)..."
  GAPPS_BLOAT=(
    "com.google.android.youtube"
    "com.google.android.apps.maps"
    "com.google.android.gm"
    "com.google.android.apps.photos"
    "com.google.android.apps.docs"
    "com.google.android.videos"
    "com.google.android.apps.youtube.music"
    "com.google.android.googlequicksearchbox"
    "com.google.android.apps.wellbeing"
    "com.google.android.calendar"
    "com.google.android.contacts"
    "com.google.android.deskclock"
    "com.google.android.calculator"
    "com.google.android.feedback"
    "com.google.android.marvin.talkback"
    "com.google.android.projection.gearhead"
  )
  for pkg in "${GAPPS_BLOAT[@]}"; do
    disable_if_installed "$pkg"
  done
fi

if [[ "$DISABLE_STOCK_LAUNCHER" == true ]]; then
  if [[ "$LAUNCHER_INSTALLED" == true ]]; then
    echo "  [--disable-stock-launcher] Disabling LineageOS Trebuchet..."
    disable_if_installed "com.android.launcher3"
  else
    echo "  Skipping Trebuchet disable because $LAUNCHER_PKG is not installed!"
  fi
fi

# 4. System performance, RAM & OLED UI coherence tweaks
echo "[4/5] Applying OLED dark theme & performance tweaks..."
# Force Android system dark mode so Wi-Fi & Bluetooth panels match Rabbit OLED black
run_adb shell cmd uimode night yes >/dev/null 2>&1 || true

# Snappy r1-style transitions
run_adb shell settings put global window_animation_scale 0.25
run_adb shell settings put global transition_animation_scale 0.25
run_adb shell settings put global animator_duration_scale 0.25

# Enable Android cached app freezer to keep maximum RAM free for OS3 WebView
run_adb shell settings put global cached_apps_freezer enabled >/dev/null 2>&1 || true

# Reduce idle radio scanning wakeups
run_adb shell settings put global ble_scan_always_enabled 0 >/dev/null 2>&1 || true
run_adb shell settings put global wifi_scan_always_enabled 0 >/dev/null 2>&1 || true

# 5. Launch rabbit OS3
echo "[5/5] Launching rabbit OS3..."
if [[ "$LAUNCHER_INSTALLED" == true ]]; then
  run_adb shell am start -n "$LAUNCHER_ACTIVITY" >/dev/null 2>&1 || true
fi

echo
echo "Done! Your Pixel 4a is now optimized as a dedicated rabbit OS3 device."
echo "To restore disabled LineageOS apps at any time, run: ./scripts/restore-lineageos.sh"
