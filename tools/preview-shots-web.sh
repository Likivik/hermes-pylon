#!/usr/bin/env bash
# Capture the web preview in light and dark themes with headless Chromium.
# Browser counterpart to tools/preview-shots.sh (Android emulator): no emulator, no Gradle.
# Drives a Chromium binary directly against the dev preview server; no Playwright install needed.
#
# Usage: tools/preview-shots-web.sh [out-dir]
#   PYLON_URL          preview server (default http://127.0.0.1:8080)
#   PYLON_CHROMIUM     browser binary (default: chromium, chromium-browser, google-chrome, ...)
#   PYLON_WINDOW       viewport W,H (default 390,844, same as deploy/test/browser/phone.spec.ts)
#   PREVIEW_SETTLE_MS  virtual-time budget per shot; covers wasm boot (default 8000)
#
# The app resolves ThemePreference.SYSTEM through prefers-color-scheme, so each shot emulates the
# media feature via --blink-settings. A fresh throwaway profile per run keeps stored state out of
# the capture. Needs a signed-in preview for the app to boot past the login screen: the plain
# Chromium CLI cannot fill the form, so sign in on the dev server first or use Playwright
# (deploy/test/browser) when the pod is not seeded.
set -euo pipefail

OUT=${1:-build/preview-shots-web}
URL=${PYLON_URL:-http://127.0.0.1:8080}
SIZE=${PYLON_WINDOW:-390,844}
SETTLE_MS=${PREVIEW_SETTLE_MS:-8000}

CHROME=${PYLON_CHROMIUM:-}
if [[ -z "$CHROME" ]]; then
  for candidate in chromium chromium-browser google-chrome google-chrome-stable chrome; do
    if command -v "$candidate" >/dev/null 2>&1; then
      CHROME=$(command -v "$candidate")
      break
    fi
  done
fi
if [[ -z "$CHROME" || ! -x "$CHROME" ]]; then
  echo "preview-shots-web: no Chromium found; set PYLON_CHROMIUM=/path/to/chromium" >&2
  exit 1
fi

mkdir -p "$OUT"
OUT=$(cd "$OUT" && pwd)

# Blink's preferredColorScheme: 0 = dark, 1 = light.
PROFILE=$(mktemp -d "${TMPDIR:-/tmp}/pylon-web-shots.XXXXXX")
mkdir -p "$PROFILE"
trap 'rm -rf "$PROFILE"' EXIT

for theme in light dark; do
  if [[ "$theme" == light ]]; then scheme=1; else scheme=0; fi
  shot="$OUT/preview-$theme.png"
  rm -f "$shot"
  "$CHROME" \
    --headless=new \
    --no-sandbox \
    --disable-gpu \
    --hide-scrollbars \
    --user-data-dir="$PROFILE/$theme" \
    --window-size="$SIZE" \
    --blink-settings="preferredColorScheme=$scheme" \
    --virtual-time-budget="$SETTLE_MS" \
    --screenshot="$shot" \
    "$URL" >/dev/null 2>&1 || true
  if [[ ! -s "$shot" ]]; then
    echo "preview-shots-web: $theme capture failed (no $shot); is $URL reachable?" >&2
    exit 1
  fi
  echo "$shot"
done
