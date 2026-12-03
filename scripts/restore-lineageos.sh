#!/usr/bin/env bash
set -euo pipefail

# Restores all apps disabled by debloat-pixel4a-lineageos.sh and resets animation scales.

if ! command -v adb >/dev/null 2>&1; then
  echo "Error: adb not found in PATH."
  exit 1
fi

echo "Re-enabling all disabled LineageOS / AOSP / Google packages..."
DISABLED_PKGS="$(adb shell pm list packages -d | sed 's/^package://' | tr -d '\r')"

if [[ -z "$DISABLED_PKGS" ]]; then
  echo "No disabled packages found."
else
  while IFS= read -r pkg; do
    [[ -z "$pkg" ]] && continue
    echo "  -> enabling $pkg"
    adb shell pm enable --user 0 "$pkg" >/dev/null 2>&1 || true
  done <<< "$DISABLED_PKGS"
fi

echo "Restoring default animation scales & scanning settings..."
adb shell settings put global window_animation_scale 1.0
adb shell settings put global transition_animation_scale 1.0
adb shell settings put global animator_duration_scale 1.0
adb shell settings put global ble_scan_always_enabled 1 >/dev/null 2>&1 || true
adb shell settings put global wifi_scan_always_enabled 1 >/dev/null 2>&1 || true

echo "Done! You can switch launchers anytime in Settings -> Apps -> Default apps -> Home app."
