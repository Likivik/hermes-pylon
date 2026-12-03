#!/usr/bin/env bash
# Pylon build entry point: one build at a time, one daemon, one argument set.
#
# Why this exists:
#   * `--no-daemon` starts three JVMs (client, single-use daemon, Kotlin worker) and
#     leaves orphans when the caller is interrupted.
#   * Ad-hoc `-Dorg.gradle.jvmargs=...` and drifting `GRADLE_USER_HOME` values make
#     Gradle treat each invocation as a different daemon: a long session ends with
#     three JVMs and ~6 GB of RAM held for nothing.
# Both are fixed by owning the invocation here. Do not call ./gradlew directly for
# builds; CI may, because CI starts from a clean state every time.
#
# Usage:
#   tools/build.sh :app:testDebugUnitTest :ui:jvmTest --console=plain
#   tools/build.sh --stop          # stop daemons and return their memory
#
# Env:
#   PYLON_WS             workspace (defaults to $PWD)
#   GRADLE_USER_HOME     defaults to $PYLON_WS/.gradle-home — pinned so every
#                        build shares one daemon registry
#   PYLON_MIN_FREE_MB    memory guard, default 2048; 0 disables
#   PYLON_DAEMON=0       old --no-daemon behaviour, for a host without the RAM
#   PYLON_JVM_ARGS       override the pinned -Xmx (rarely needed)
set -uo pipefail

WS="${PYLON_WS:-$(pwd)}"
SCRATCH="${PYLON_SCRATCH:-${TMPDIR:-/tmp}}"
LOCK="$SCRATCH/pylon-build.lock"
LOG="$SCRATCH/pylon-build.log"

cd "$WS" || { echo "no such workspace: $WS" >&2; exit 1; }

export GRADLE_USER_HOME="${GRADLE_USER_HOME:-$WS/.gradle-home}"
mkdir -p "$GRADLE_USER_HOME"

# One argument set, always — and it lives in ONE file: $GRADLE_USER_HOME/gradle.properties.
# Passing -Dorg.gradle.jvmargs here would override the repo's tracked gradle.properties
# and make the tracked file dead for local builds; two sources that can never agree is
# the drift this script exists to kill.
CAPS_FILE="$GRADLE_USER_HOME/gradle.properties"
CAPS_LINE='org.gradle.jvmargs=-Xmx2560m -XX:MaxMetaspaceSize=1g -Dfile.encoding=UTF-8'
if [ ! -f "$CAPS_FILE" ]; then
    printf '%s\norg.gradle.workers.max=2\n' "$CAPS_LINE" >"$CAPS_FILE"
elif ! grep -q '^org\.gradle\.jvmargs=' "$CAPS_FILE"; then
    printf '%s\n' "$CAPS_LINE" >>"$CAPS_FILE"
elif ! grep -qF -- "$CAPS_LINE" "$CAPS_FILE"; then
    echo "pylon-build: $CAPS_FILE defines different jvmargs — that is a second daemon." >&2
    echo "pylon-build: align it with: $CAPS_LINE" >&2
fi
PINNED=()

# Already inside the devshell (scripts/local-tests.sh)? Skip a second nix develop.
RUNNER=()
[ "${PYLON_NO_NIX:-0}" = "1" ] || RUNNER=(nix develop -c)

# ---- stop verb -----------------------------------------------------------
# The memory a daemon holds is only returned when it exits; this is the one
# command that does it, instead of pkill.
if [ "${1:-}" = "--stop" ]; then
    setsid bash -c 'exec "$@"' _ "${RUNNER[@]}" ./gradlew --stop >/dev/null 2>&1 || true
    # Gradle 9.7.1's daemon main class is ...daemon.bootstrap.GradleDaemon; the old
    # ...DaemonMain pattern matched nothing and left daemons alive. Only java processes
    # are killed: `pkill -f` would also match a shell whose command line quotes this
    # pattern (it killed the caller once).
    for pid in $(pgrep -f 'org\.gradle\.launcher\.daemon\.bootstrap\.GradleDaemon' 2>/dev/null); do
        [ "$(cat "/proc/$pid/comm" 2>/dev/null)" = "java" ] && kill "$pid" 2>/dev/null
    done
    pkill -f 'KotlinCompileDaemon' 2>/dev/null || true
    echo "pylon-build: daemons stopped (GRADLE_USER_HOME=$GRADLE_USER_HOME)"
    exit 0
fi

# ---- memory guard --------------------------------------------------------
# MemAvailable, not MemFree: page cache is reclaimable.
MIN_FREE_MB="${PYLON_MIN_FREE_MB:-2048}"
AVAIL_MB=$(awk '/^MemAvailable:/{print int($2/1024)}' /proc/meminfo 2>/dev/null || echo 0)
if [ "$MIN_FREE_MB" -gt 0 ] && [ "$AVAIL_MB" -lt "$MIN_FREE_MB" ]; then
    echo "pylon-build: ${AVAIL_MB}MB available, need ${MIN_FREE_MB}MB — refusing to start." >&2
    echo "pylon-build: run 'tools/build.sh --stop', or override with PYLON_MIN_FREE_MB=0." >&2
    exit 76
fi

# ---- one build at a time -------------------------------------------------
exec 9>"$LOCK"
if ! flock -n 9; then
    echo "another pylon build holds $LOCK; refusing to start" >&2
    exit 75
fi

echo "== pylon-build [$$]: $* (workspace $WS)" | tee "$LOG"

BUILD_PGID=""
stop_group() {
    [ -n "$BUILD_PGID" ] || return 0
    kill -TERM -"$BUILD_PGID" 2>/dev/null
    for _ in 1 2 3 4 5 6 7 8 9 10; do
        kill -0 -"$BUILD_PGID" 2>/dev/null || return 0
        sleep 0.3
    done
    kill -KILL -"$BUILD_PGID" 2>/dev/null
}
trap 'stop_group' EXIT INT TERM HUP

PREFIX=()
command -v nice >/dev/null 2>&1 && PREFIX+=(nice -n 10)
command -v ionice >/dev/null 2>&1 && PREFIX+=(ionice -c3)

GRADLE_ARGS=()
[ "${PYLON_DAEMON:-1}" != "1" ] && GRADLE_ARGS+=(--no-daemon)
GRADLE_ARGS+=("${PINNED[@]}" "$@")

# `exec 9>&-` closes the lock fd in the child: without it the build (and the daemon it
# starts) inherits fd 9 and keeps the lock held after this script exits, so the NEXT
# build is refused with 75 even though nothing is running.
setsid bash -c 'exec 9>&-; exec "$@"' _ "${PREFIX[@]}" "${RUNNER[@]}" ./gradlew "${GRADLE_ARGS[@]}" \
    >"$LOG" 2>&1 &
BUILD_PID=$!
BUILD_PGID=$(ps -o pgid= -p "$BUILD_PID" 2>/dev/null | tr -d ' ')
wait "$BUILD_PID"
exit $?
