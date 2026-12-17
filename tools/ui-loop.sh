#!/usr/bin/env bash
# Mobile hot-preview loop: one headless emulator + a CHR hot session + PNG snapshots.
# Run inside the dev shell: nix develop --offline -c ./tools/ui-loop.sh <up|snap [name]|down|status|reset>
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
RUNTIME_FP="$HOT_GRADLE_HOME/ui-loop-emulator.fingerprint"
AVD_DIR="$AVD_HOME/$AVD_NAME.avd"
SNAPSHOT_DIR="$AVD_DIR/snapshots/default_boot"
SNAPSHOT_FP="$AVD_DIR/.snapshot-fingerprint"
DATA_MARKER="$AVD_DIR/.pylon-data-6g"
HOT_LOG="$ROOT/.hermes/avd/hot.log"
EMU_LOG="$ROOT/.hermes/avd/emulator.log"
APP_ID="io.github.likivik.pylon"
MIN_MEM_MB=3500
MEMORY_MB=4096
GPU_MODE="${UI_LOOP_GPU:-swangle}"
SNAPSHOT_BOOT_TIMEOUT=120
COLD_BOOT_TIMEOUT=420
SNAPSHOT_SETTLE_SECONDS=5
COLD_SETTLE_SECONDS=20
SNAPSHOT_WRITE_TIMEOUT=90

export ANDROID_AVD_HOME="$AVD_HOME"

require_tools() {
  [[ -x "$ADB" ]] || { echo "ui-loop: adb not found at $ADB" >&2; exit 1; }
  [[ -x "$EMULATOR" ]] || { echo "ui-loop: emulator not found at $EMULATOR" >&2; exit 1; }
}

validate_gpu_mode() {
  case "$GPU_MODE" in
    host|swangle) ;;
    *)
      echo "ui-loop: unsupported UI_LOOP_GPU=$GPU_MODE (supported: host, swangle)" >&2
      exit 1
      ;;
  esac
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
  local pid state
  pid="$(cat "$file" 2>/dev/null || true)"
  [[ "$pid" =~ ^[0-9]+$ ]] || return 1
  kill -0 "$pid" 2>/dev/null || return 1
  # A shell can leave an exited child as a zombie until it reaps it.
  state="$(awk '{print $3}' "/proc/$pid/stat" 2>/dev/null || true)"
  [[ "$state" != "Z" ]]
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

stop_hot_session() {
  if [[ -f "$HOT_PID_FILE" ]]; then
    kill_tree "$(cat "$HOT_PID_FILE" 2>/dev/null || true)"
    rm -f "$HOT_PID_FILE"
  fi
}

stop_hot_daemons() {
  # --stop only talks to the daemon under GRADLE_USER_HOME; safe for other registries.
  GRADLE_USER_HOME="$HOT_GRADLE_HOME" ./gradlew --stop >/dev/null 2>&1 || true
}

finalize_snapshot() {
  local pb="$SNAPSHOT_DIR/snapshot.pb" ram="$SNAPSHOT_DIR/ram.bin"
  if [[ -d "$SNAPSHOT_DIR" && -f "$RUNTIME_FP" && -f "$pb" && -s "$ram" && "$(stat -c %s "$pb")" -gt 1000 ]]; then
    cp "$RUNTIME_FP" "$SNAPSHOT_FP"
    echo "ui-loop: snapshot default_boot refreshed" >&2
  else
    echo "ui-loop: no complete snapshot found; keeping the previous one" >&2
  fi
}

# Returns 0 when the emulator exited after adb emu kill, 2 when it had to be killed.
# The guest needs time to serialize default_boot; the old 10 s wait was too short.
stop_emulator() {
  local pid="" state
  EMU_STOPPED_GRACEFULLY=0
  [[ -f "$EMU_PID_FILE" ]] && pid="$(cat "$EMU_PID_FILE" 2>/dev/null || true)"
  state="$(device_state)"
  if [[ "$state" == "device" ]]; then
    "$ADB" emu kill >/dev/null 2>&1 || true
  fi
  if [[ "$pid" =~ ^[0-9]+$ ]] && kill -0 "$pid" 2>/dev/null; then
    local i
    for i in $(seq 1 "$SNAPSHOT_WRITE_TIMEOUT"); do
      if ! pid_alive "$EMU_PID_FILE"; then
        rm -f "$EMU_PID_FILE"
        EMU_STOPPED_GRACEFULLY=1
        return 0
      fi
      sleep 1
    done
    echo "ui-loop: emulator did not exit within ${SNAPSHOT_WRITE_TIMEOUT}s; killing it (previous snapshot kept)" >&2
    kill_tree "$pid"
    rm -f "$EMU_PID_FILE"
    return 2
  fi
  rm -f "$EMU_PID_FILE"
  # No recorded PID: wait for ADB to lose the device before returning.
  if [[ "$state" == "device" ]]; then
    local i
    for i in $(seq 1 "$SNAPSHOT_WRITE_TIMEOUT"); do
      if [[ "$(device_state)" != "device" ]]; then
        EMU_STOPPED_GRACEFULLY=1
        return 0
      fi
      sleep 1
    done
    return 2
  fi
  return 0
}

cleanup_runtime() {
  set +e
  stop_hot_session
  stop_hot_daemons
  stop_emulator
  if [[ "${EMU_STOPPED_GRACEFULLY:-0}" == "1" ]]; then
    finalize_snapshot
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
    # Delete old userdata once. The marker records the migration so a later
    # config rewrite cannot wipe installed apps or app data again.
    if [[ ! -f "$DATA_MARKER" ]]; then
      rm -f "$AVD_DIR/userdata-qemu.img" "$AVD_DIR/userdata-qemu.img.qcow2"
    fi
    sed -i '/^disk.dataPartition.size=/d' "$cfg"
    echo 'disk.dataPartition.size=6G' >> "$cfg"
  fi
  touch "$DATA_MARKER"
}

write_runtime_fingerprint() {
  mkdir -p "$HOT_GRADLE_HOME"
  {
    echo "emulator=$("$EMULATOR" -version 2>&1 | head -n 1)"
    echo "image=$IMAGE_ID"
    echo "memory=$MEMORY_MB"
    echo "gpu=$GPU_MODE"
  } > "$RUNTIME_FP"
}

wait_for_boot() {
  local timeout="$1" settle="$2" i booted=0 state
  for i in $(seq 1 "$timeout"); do
    if ! pid_alive "$EMU_PID_FILE"; then
      echo "ui-loop: emulator exited during boot (last adb state: $(device_state))" >&2
      return 1
    fi
    if [[ "$(device_state)" == "device" && "$(boot_completed)" == "1" ]]; then
      booted=1
      break
    fi
    sleep 1
  done
  if (( booted == 0 )); then
    echo "ui-loop: emulator did not reach sys.boot_completed=1 within ${timeout}s (last adb state: $(device_state))" >&2
    return 1
  fi
  # boot_completed fires while system_server is still busy; installing and
  # resolving the launcher immediately after it races the package service
  # ("Broken pipe" / "No activity found"). A snapshot boot has a warm package
  # service, so it needs a much shorter settle.
  echo "ui-loop: boot_completed=1; waiting for package service" >&2
  for i in $(seq 1 180); do
    if [[ -n "$("$ADB" shell pm path android 2>/dev/null | tr -d '\r')" ]]; then
      sleep "$settle"
      return 0
    fi
    sleep 1
  done
  echo "ui-loop: package service did not answer within 180s" >&2
  return 1
}

start_emulator() {
  local cold="$1"
  local args=(-avd "$AVD_NAME"
    -no-window -no-audio -no-boot-anim -gpu "$GPU_MODE"
    -camera-back none -camera-front none -memory "$MEMORY_MB")
  if [[ "$cold" == "1" ]]; then
    args+=(-no-snapshot-load)
  fi
  # A hard-killed emulator can leave lock files behind that block the next boot.
  if [[ ! -f "$EMU_PID_FILE" ]] || ! pid_alive "$EMU_PID_FILE"; then
    rm -rf "$AVD_DIR/hardware-qemu.ini.lock" "$AVD_DIR/multiinstance.lock"
  fi
  # The emulator wrapper kills QEMU 20 s after a shutdown request by default,
  # which truncates a snapshot of a 4 GB guest. Give it the same grace as down.
  ANDROID_EMULATOR_WAIT_TIME_BEFORE_KILL="$SNAPSHOT_WRITE_TIMEOUT" \
    nohup "$EMULATOR" "${args[@]}" >"$EMU_LOG" 2>&1 &
  echo "$!" > "$EMU_PID_FILE"
}

cmd_up() {
  require_tools
  validate_gpu_mode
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
    write_runtime_fingerprint
    local use_snapshot=0
    if [[ -d "$SNAPSHOT_DIR" && -f "$SNAPSHOT_FP" ]]; then
      if cmp -s "$RUNTIME_FP" "$SNAPSHOT_FP"; then
        use_snapshot=1
      else
        echo "ui-loop: snapshot fingerprint mismatch; booting cold" >&2
      fi
    fi
    if [[ "${UI_LOOP_COLD_BOOT:-0}" == "1" ]]; then
      echo "ui-loop: UI_LOOP_COLD_BOOT=1; skipping snapshot load" >&2
      use_snapshot=0
    fi
    if (( use_snapshot )); then
      echo "ui-loop: starting headless emulator $AVD_NAME (-gpu $GPU_MODE); reusing snapshot" >&2
      start_emulator 0
      if ! wait_for_boot "$SNAPSHOT_BOOT_TIMEOUT" "$SNAPSHOT_SETTLE_SECONDS"; then
        echo "ui-loop: snapshot restore failed; retrying once with a cold boot" >&2
        local pid
        pid="$(cat "$EMU_PID_FILE" 2>/dev/null || true)"
        kill_tree "$pid"
        rm -f "$EMU_PID_FILE"
        sleep 1
        echo "ui-loop: starting headless emulator $AVD_NAME (-gpu $GPU_MODE); cold boot" >&2
        start_emulator 1
        wait_for_boot "$COLD_BOOT_TIMEOUT" "$COLD_SETTLE_SECONDS" || exit 1
      fi
    else
      echo "ui-loop: starting headless emulator $AVD_NAME (-gpu $GPU_MODE); cold boot" >&2
      start_emulator 1
      wait_for_boot "$COLD_BOOT_TIMEOUT" "$COLD_SETTLE_SECONDS" || exit 1
    fi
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
  # Emulator first: adb emu kill lets the guest serialize default_boot.
  stop_emulator
  if [[ "${EMU_STOPPED_GRACEFULLY:-0}" == "1" ]]; then
    finalize_snapshot
  fi
  stop_hot_session
  stop_hot_daemons
  echo "ui-loop: stopped emulator, hot session and hot daemons"
}

cmd_reset() {
  require_tools
  stop_emulator
  stop_hot_session
  stop_hot_daemons
  rm -rf "$AVD_DIR" "$AVD_HOME/$AVD_NAME.ini" "$RUNTIME_FP"
  echo "ui-loop: removed AVD $AVD_NAME and its data; the next 'up' recreates it"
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
usage: tools/ui-loop.sh <up | snap [name] | down | status | reset>
  up          boot/reuse emulator, start the foreground CHR hot session
  snap [name] reload, settle, capture .hermes/shots/<utc-ts>[-name].png
  down        graceful emulator stop (saves snapshot), then hot session/daemons
  status      adb state, boot prop, last shot, hot registry state
  reset       stop everything and delete the AVD and all its data
Environment:
  UI_LOOP_GPU=swangle|host   emulator GPU mode (default: swangle)
  UI_LOOP_COLD_BOOT=1        skip snapshot load for this 'up' (also saved on down)
No restart: structural changes need 'down' then 'up'.
EOF
}

case "${1:-}" in
  up) cmd_up ;;
  snap) shift; cmd_snap "${1:-}" ;;
  down) cmd_down ;;
  status) cmd_status ;;
  reset) cmd_reset ;;
  *) usage; exit 2 ;;
esac
