#!/usr/bin/env bash
# Mobile hot-preview loop: one headless emulator + a CHR hot session + PNG snapshots.
# Run inside the dev shell: nix develop --offline -c ./tools/ui-loop.sh <up|snap [name]|down|status>
# The hot session intentionally uses .gradle-home-hot and calls ./gradlew directly so it never
# holds tools/build.sh's .gradle-home/.pylon-lock.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"

ANDROID_HOME="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
if [[ -z "$ANDROID_HOME" || ! -d "$ANDROID_HOME" ]]; then
  echo "ui-loop: ANDROID_HOME is not set or missing; run inside nix develop --offline" >&2
  exit 1
fi

ADB="$ANDROID_HOME/platform-tools/adb"
EMULATOR="$ANDROID_HOME/emulator/emulator"
AVDMANAGER="$(find "$ANDROID_HOME" -type f -name avdmanager 2>/dev/null | head -n 1 || true)"

AVD_NAME="pylon-hot"
IMAGE_REL="system-images/android-37.1/google_apis_ps16k/x86_64"
IMAGE_ID="system-images;android-37.1;google_apis_ps16k;x86_64"
AVD_HOME="$ROOT/.hermes/avd"
SHOT_DIR="$ROOT/.hermes/shots"
HOT_GRADLE_HOME="$ROOT/.gradle-home-hot"
HOT_PROPS="$HOT_GRADLE_HOME/gradle.properties"
HOT_PID_FILE="$HOT_GRADLE_HOME/ui-loop-hot.pid"
EMU_PID_FILE="$HOT_GRADLE_HOME/ui-loop-emulator.pid"
HOT_LOG="$ROOT/.hermes/avd/hot.log"
EMU_LOG="$ROOT/.hermes/avd/emulator.log"
APP_ID="io.github.likivik.pylon"
MIN_MEM_MB=3500

export ANDROID_AVD_HOME="$AVD_HOME"

require_tools() {
  [[ -x "$ADB" ]] || { echo "ui-loop: adb not found at $ADB" >&2; exit 1; }
  [[ -x "$EMULATOR" ]] || { echo "ui-loop: emulator not found at $EMULATOR" >&2; exit 1; }
}

prepare_hot_registry() {
  mkdir -p "$HOT_GRADLE_HOME" "$AVD_HOME" "$SHOT_DIR"
  # Same bounded JVM args as the main registry (decision 4); never overwrite user edits blindly.
  if [[ ! -f "$HOT_PROPS" ]]; then
    cat > "$HOT_PROPS" <<'EOF'
org.gradle.jvmargs=-Xmx2560m -XX:MaxMetaspaceSize=1g -Dfile.encoding=UTF-8
org.gradle.workers.max=2
EOF
  fi
}

mem_available_mb() {
  awk '/^MemAvailable:/ { printf "%d\n", $2 / 1024 }' /proc/meminfo 2>/dev/null || echo 0
}

device_state() {
  "$ADB" get-state 2>/dev/null | tr -d '\r' || true
}

boot_completed() {
  "$ADB" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r' || true
}

pid_alive() {
  local file="$1"
  [[ -f "$file" ]] || return 1
  local pid
  pid="$(cat "$file" 2>/dev/null || true)"
  [[ "$pid" =~ ^[0-9]+$ ]] || return 1
  kill -0 "$pid" 2>/dev/null
}

kill_tree() {
  local pid="$1"
  [[ "$pid" =~ ^[0-9]+$ ]] || return 0
  if command -v pgrep >/dev/null 2>&1; then
    local child
    for child in $(pgrep -P "$pid" 2>/dev/null || true); do
      kill_tree "$child"
    done
  fi
  kill "$pid" 2>/dev/null || true
}

stop_hot_daemons() {
  # --stop only talks to the daemon under GRADLE_USER_HOME; safe for other registries.
  GRADLE_USER_HOME="$HOT_GRADLE_HOME" ./gradlew --stop >/dev/null 2>&1 || true
}

cleanup_runtime() {
  set +e
  if [[ -f "$HOT_PID_FILE" ]]; then
    kill_tree "$(cat "$HOT_PID_FILE" 2>/dev/null || true)"
    rm -f "$HOT_PID_FILE"
  fi
  stop_hot_daemons
  if [[ -f "$EMU_PID_FILE" ]]; then
    kill_tree "$(cat "$EMU_PID_FILE" 2>/dev/null || true)"
    rm -f "$EMU_PID_FILE"
  fi
  if [[ "$(device_state)" == "device" ]]; then
    "$ADB" emu kill >/dev/null 2>&1 || true
  fi
}

ensure_image() {
  if [[ ! -d "$ANDROID_HOME/$IMAGE_REL" ]]; then
    echo "ui-loop: system image missing: $ANDROID_HOME/$IMAGE_REL" >&2
    echo "ui-loop: realize the flake SDK first (nix develop --offline -c true after nix build)" >&2
    exit 1
  fi
}

ensure_avd() {
  local cfg="$AVD_HOME/$AVD_NAME.avd/config.ini"
  if [[ ! -d "$AVD_HOME/$AVD_NAME.avd" || ! -f "$AVD_HOME/$AVD_NAME.ini" ]]; then
    if [[ -z "$AVDMANAGER" || ! -x "$AVDMANAGER" ]]; then
      echo "ui-loop: avdmanager not found under $ANDROID_HOME" >&2
      exit 1
    fi
    echo "ui-loop: creating AVD $AVD_NAME from $IMAGE_ID" >&2
    mkdir -p "$AVD_HOME"
    echo no | "$AVDMANAGER" create avd -n "$AVD_NAME" -k "$IMAGE_ID" -d pixel_5 --force >/dev/null
  fi
  # cmdline-tools older than 20 writes target=android-0 for minor-versioned
  # images. The emulator then skips GLDirectMem auto-enable, and API 37
  # SurfaceFlinger aborts in mapper.ranchu (hasReadColorBufferDma).
  local target="android-${IMAGE_ID#system-images;android-}"
  target="android-${target%%;*}"
  if ! grep -q "^target=$target$" "$AVD_HOME/$AVD_NAME.ini" 2>/dev/null; then
    echo "ui-loop: setting AVD target to $target" >&2
    sed -i '/^target=/d' "$AVD_HOME/$AVD_NAME.ini"
    echo "target=$target" >> "$AVD_HOME/$AVD_NAME.ini"
  fi
  # The android-37.1 image needs more guest RAM than the AVD default, and the
  # debug APK does not fit in the 800 MB default data partition.
  if ! grep -q '^disk.dataPartition.size=6G$' "$cfg" 2>/dev/null; then
    echo "ui-loop: enlarging AVD data partition to 6G" >&2
    sed -i '/^disk.dataPartition.size=/d' "$cfg"
    echo 'disk.dataPartition.size=6G' >> "$cfg"
    rm -f "$AVD_HOME/$AVD_NAME.avd/userdata-qemu.img" \
          "$AVD_HOME/$AVD_NAME.avd/userdata-qemu.img.qcow2"
  fi
}

wait_for_boot() {
  local i booted=0
  for i in $(seq 1 420); do
    if [[ "$(device_state)" == "device" && "$(boot_completed)" == "1" ]]; then
      booted=1
      break
    fi
    sleep 1
  done
  if (( booted == 0 )); then
    echo "ui-loop: emulator did not reach sys.boot_completed=1 within 420s (last adb state: $(device_state))" >&2
    exit 1
  fi
  # boot_completed fires while system_server is still busy; installing and
  # resolving the launcher immediately after it races the package service
  # ("Broken pipe" / "No activity found"). Wait for pm and let it settle.
  echo "ui-loop: boot_completed=1; waiting for package service" >&2
  for i in $(seq 1 180); do
    if [[ -n "$("$ADB" shell pm path android 2>/dev/null | tr -d '\r')" ]]; then
      sleep 20
      return 0
    fi
    sleep 1
  done
  echo "ui-loop: package service did not answer within 180s" >&2
  exit 1
}

cmd_up() {
  require_tools
  prepare_hot_registry
  ensure_image

  local avail
  avail="$(mem_available_mb)"
  if (( avail < MIN_MEM_MB )); then
    echo "ui-loop: refusing to start: MemAvailable ${avail} MB < ${MIN_MEM_MB} MB" >&2
    echo "ui-loop: free RAM (hot daemon + emulator + main build) and retry" >&2
    exit 1
  fi

  if [[ "$(device_state)" != "device" ]]; then
    ensure_avd
    echo "ui-loop: starting headless emulator $AVD_NAME" >&2
    nohup "$EMULATOR" -avd "$AVD_NAME" \
      -no-window -no-audio -no-boot-anim -gpu swiftshader_indirect \
      -camera-back none -camera-front none -no-snapshot -memory 4096 >"$EMU_LOG" 2>&1 &
    echo "$!" > "$EMU_PID_FILE"
    wait_for_boot
  else
    echo "ui-loop: reusing running emulator (boot=$(boot_completed))" >&2
  fi

  trap cleanup_runtime EXIT INT TERM
  echo "ui-loop: starting hot session (:app:hotRun) — this terminal stays attached; use snap/down elsewhere" >&2
  GRADLE_USER_HOME="$HOT_GRADLE_HOME" ./gradlew :app:hotRun -Ppylon.hotReload=true --console=plain >"$HOT_LOG" 2>&1 &
  echo "$!" > "$HOT_PID_FILE"
  wait "$!" || true
  rm -f "$HOT_PID_FILE"
}

settle_reload() {
  local i
  for i in $(seq 1 20); do
    if "$ADB" logcat -d -s ComposeHotReload 2>/dev/null | grep -qi 'applied'; then
      return 0
    fi
    sleep 0.25
  done
  sleep 1
}

sha256() {
  sha256sum "$1" | awk '{print $1}'
}

cmd_snap() {
  require_tools
  prepare_hot_registry
  if [[ "$(device_state)" != "device" ]]; then
    echo "ui-loop: no adb device; run 'ui-loop.sh up' first" >&2
    exit 1
  fi
  if [[ "$(boot_completed)" != "1" ]]; then
    echo "ui-loop: emulator is not booted (sys.boot_completed != 1)" >&2
    exit 1
  fi

  # The preview host asks for POST_NOTIFICATIONS on first launch. Grant it
  # before capturing so a fresh AVD shows the chat UI, not the permission dialog.
  "$ADB" shell pm grant io.github.likivik.pylon android.permission.POST_NOTIFICATIONS >/dev/null 2>&1 || true

  "$ADB" logcat -c >/dev/null 2>&1 || true
  echo "ui-loop: reloading (:app:reload)" >&2
  GRADLE_USER_HOME="$HOT_GRADLE_HOME" ./gradlew :app:reload -Ppylon.hotReload=true --console=plain
  settle_reload

  local prev=""
  prev="$(ls -1t "$SHOT_DIR"/*.png 2>/dev/null | head -n 1 || true)"
  local prev_hash=""
  if [[ -n "$prev" && -f "$prev" ]]; then
    prev_hash="$(sha256 "$prev")"
  fi

  local name="${1:-}"
  local ts
  ts="$(date -u +%Y%m%dT%H%M%SZ)"
  local file
  if [[ -n "$name" ]]; then
    file="$SHOT_DIR/${ts}-${name}.png"
  else
    file="$SHOT_DIR/${ts}.png"
  fi

  "$ADB" exec-out screencap -p > "$file"
  [[ -s "$file" ]] || { echo "ui-loop: screencap produced an empty file" >&2; exit 1; }

  local unchanged=0
  if [[ -n "$prev_hash" && "$(sha256 "$file")" == "$prev_hash" ]]; then
    unchanged=1
    local attempt
    for attempt in 1 2; do
      sleep 1
      "$ADB" exec-out screencap -p > "$file"
      if [[ "$(sha256 "$file")" != "$prev_hash" ]]; then
        unchanged=0
        break
      fi
    done
  fi

  printf '%s\n' "$file"
  if (( unchanged == 1 )); then
    printf 'unchanged\n'
  fi
}

cmd_down() {
  require_tools
  if [[ -f "$HOT_PID_FILE" ]]; then
    kill_tree "$(cat "$HOT_PID_FILE" 2>/dev/null || true)"
    rm -f "$HOT_PID_FILE"
  fi
  stop_hot_daemons
  if [[ -f "$EMU_PID_FILE" ]]; then
    kill_tree "$(cat "$EMU_PID_FILE" 2>/dev/null || true)"
    rm -f "$EMU_PID_FILE"
  fi
  if [[ "$(device_state)" == "device" ]]; then
    "$ADB" emu kill >/dev/null 2>&1 || true
  fi
  # Wait briefly for the emulator/daemon to release their processes.
  local i
  for i in $(seq 1 20); do
    if [[ "$(device_state)" != "device" ]] && ! pid_alive "$HOT_PID_FILE" && ! pid_alive "$EMU_PID_FILE"; then
      break
    fi
    sleep 0.5
  done
  echo "ui-loop: stopped hot session and emulator"
}

cmd_status() {
  require_tools
  local state boot last lock
  state="$(device_state)"
  boot="$(boot_completed)"
  last="$(ls -1t "$SHOT_DIR"/*.png 2>/dev/null | head -n 1 || true)"
  lock="no"
  if [[ -f "$HOT_PID_FILE" ]] && pid_alive "$HOT_PID_FILE"; then
    lock="yes (hot session pid $(cat "$HOT_PID_FILE"))"
  elif find "$HOT_GRADLE_HOME" -maxdepth 2 -name '*.lock' 2>/dev/null | grep -q .; then
    lock="lock file present"
  fi
  printf 'adb: %s\n' "${state:-unavailable}"
  printf 'boot_completed: %s\n' "${boot:-unavailable}"
  printf 'last shot: %s\n' "${last:-none}"
  printf 'hot registry active: %s\n' "$lock"
}

usage() {
  cat >&2 <<'EOF'
usage: tools/ui-loop.sh <up | snap [name] | down | status>
  up          boot/reuse emulator, start the foreground CHR hot session
  snap [name] reload, settle, capture .hermes/shots/<utc-ts>[-name].png
  down        stop hot session, hot daemons and emulator
  status      adb state, boot prop, last shot, hot registry state
No restart: structural changes need 'down' then 'up'.
EOF
}

case "${1:-}" in
  up) cmd_up ;;
  snap) shift; cmd_snap "${1:-}" ;;
  down) cmd_down ;;
  status) cmd_status ;;
  *) usage; exit 2 ;;
esac
