#!/usr/bin/env bash
# Capture the hot-reload preview in light and dark themes without rebuilding.
# Run inside the dev shell (ADB from ANDROID_HOME) or pass ADB=/path/to/adb.
set -euo pipefail
OUT=${1:-build/preview-shots}
mkdir -p "$OUT"
ADB=${ADB:-${ANDROID_HOME:+$ANDROID_HOME/platform-tools/adb}}
ADB=${ADB:-adb}
SERIAL=${ANDROID_SERIAL:-emulator-5554}
ACTIVITY=io.github.likivik.pylon/com.m57.hermescontrol.preview.PreviewActivity
SETTLE=${PREVIEW_SETTLE_SECONDS:-4}

for theme in light dark; do
  "$ADB" -s "$SERIAL" shell am start -n "$ACTIVITY" --es theme "$theme" >/dev/null
  sleep "$SETTLE"
  "$ADB" -s "$SERIAL" exec-out screencap -p > "$OUT/preview-$theme.png"
  echo "$OUT/preview-$theme.png"
done
