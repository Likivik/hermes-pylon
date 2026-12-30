#!/usr/bin/env bash
# Pylon build entry point: one build at a time per Gradle registry, bounded by host RAM.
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
# The lock is keyed to the daemon registry, not to a temp directory: the thing being
# protected is one Gradle daemon inside one GRADLE_USER_HOME. Two registries may build
# at once; the same registry may not. scripts/test_build_lock.py is the contract.
#
# Usage:
#   tools/build.sh :app:testDebugUnitTest :ui:jvmTest --console=plain
#   tools/build.sh --where          # who holds the build, and where the logs are
#   tools/build.sh --stop           # stop daemons and return their memory
#
# Exit codes:
#   0   the build ran and Gradle's own status was 0
#   2   usage error: PYLON_SLOTS is not a positive integer or PYLON_WAIT_SECONDS is not a nonnegative integer
#   74  flock is missing or failed — the lock could not be taken, no build is to blame
#   75  held: the registry lock or every RAM slot is taken (the message names the holder)
#   76  MemAvailable below PYLON_MIN_FREE_MB — the box is already swapping
#   77  the lock, slot or log path cannot be opened/created — the path is missing, not busy
#
# Env:
#   PYLON_WS             workspace (defaults to $PWD)
#   GRADLE_USER_HOME     defaults to $PYLON_WS/.gradle-home — pinned so every
#                        build shares one daemon registry
#   PYLON_MIN_FREE_MB    memory guard, default 2048; 0 disables
#   PYLON_SLOTS          concurrent builds allowed, default 1; PYLON_WAIT_SECONDS queue timeout, default 3600
#   PYLON_RO_DEP_CACHE   optional copied read-only dependency cache; forwarded as
#                        GRADLE_RO_DEP_CACHE only when modules-2 exists
#   PYLON_LOG_DIR        override the per-run log directory (tests)
#   PYLON_SLOT_DIR       override the host-wide slot directory (tests)
#   PYLON_GRADLEW        override the gradle entry point (tests use a stub)
#   PYLON_DAEMON=0       old --no-daemon behaviour, for a host without the RAM
#   PYLON_JVM_ARGS       override the pinned -Xmx (rarely needed)
set -uo pipefail

WS="${PYLON_WS:-$(pwd)}"
cd "$WS" || { echo "no such workspace: $WS" >&2; exit 1; }

export GRADLE_USER_HOME="${GRADLE_USER_HOME:-$WS/.gradle-home}"
RO_DEP_CACHE="${PYLON_RO_DEP_CACHE:-}"
if [ -n "$RO_DEP_CACHE" ] && [ -d "$RO_DEP_CACHE/modules-2" ]; then
    export GRADLE_RO_DEP_CACHE="$RO_DEP_CACHE"
fi
mkdir -p "$GRADLE_USER_HOME" || { echo "pylon-build: cannot create $GRADLE_USER_HOME (exit 77)" >&2; exit 77; }

LOCK="$GRADLE_USER_HOME/.pylon-lock"
LOGDIR="${PYLON_LOG_DIR:-$GRADLE_USER_HOME/build-logs}"
# Slots guard the MACHINE, so they belong to the host, not to a registry: two registries
# each with their own slot file would both start and both swap the box.
SLOTDIR="${PYLON_SLOT_DIR:-${XDG_RUNTIME_DIR:-/tmp}/pylon-build-slots}"
GRADLEW="${PYLON_GRADLEW:-./gradlew}"

# One argument set, always — and it lives in ONE file: $GRADLE_USER_HOME/gradle.properties.
# Passing -Dorg.gradle.jvmargs here would override the repo's tracked gradle.properties
# and make the tracked file dead for local builds; two sources that can never agree is
# the drift this script exists to kill.
CAPS_FILE="$GRADLE_USER_HOME/gradle.properties"
CAPS_LINE='org.gradle.jvmargs=-Xmx3072m -XX:MaxMetaspaceSize=1g -Dfile.encoding=UTF-8'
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

avail_mb() { awk '/^MemAvailable:/{print int($2/1024)}' /proc/meminfo 2>/dev/null || echo 0; }
total_mb() { awk '/^MemTotal:/{print int($2/1024)}' /proc/meminfo 2>/dev/null || echo 0; }

holder_pid() { sed -n 's/^pid=\([0-9]*\).*/\1/p' "$LOCK" 2>/dev/null | head -1; }

# The lock file carries the holder, so a refusal is a fact rather than a rumour.
describe_holder() {
    local line pid
    line=$(head -1 "$LOCK" 2>/dev/null || true)
    pid=$(holder_pid)
    if [ -z "$line" ]; then
        echo "held by another build in $GRADLE_USER_HOME (its holder wrote no line)"
    elif [ -n "$pid" ] && ! kill -0 "$pid" 2>/dev/null; then
        echo "held by a stale lock in $GRADLE_USER_HOME: $line — pid $pid is gone, so nothing is building"
    else
        echo "held by $line (registry $GRADLE_USER_HOME)"
    fi
}

slots_default() {
    # Parallel daemons can exceed MemAvailable even on large hosts. Parallelism is
    # an explicit measured opt-in, not a guess derived from MemTotal.
    echo 1
}

# The lock file's contents are a claim; the flock is the fact. --where probes it so a
# dead process's stale line is not reported as a holder. Returns 0 free, 1 held, 2 unopenable.
registry_lock_state() {
    [ -e "$LOCK" ] || return 0
    if ( exec 9<>"$LOCK" 2>/dev/null && flock -n 9 ) >/dev/null 2>&1; then
        return 0
    fi
    if ( exec 9<>"$LOCK" 2>/dev/null ) >/dev/null 2>&1; then
        return 1
    fi
    return 2
}

# Same question for one slot file: print free, held or unopenable.
slot_state() {
    local file="$1"
    if ( exec 8<>"$file" 2>/dev/null && flock -n 8 ) >/dev/null 2>&1; then
        echo free
    elif ( exec 8<>"$file" 2>/dev/null ) >/dev/null 2>&1; then
        echo held
    else
        echo unopenable
    fi
}

# ---- verbs ---------------------------------------------------------------
# The memory a daemon holds is only returned when it exits; this is the one
# command that does it, instead of pkill.
case "${1:-}" in
    --stop)
        setsid bash -c 'exec "$@"' _ "${RUNNER[@]}" "$GRADLEW" --stop >/dev/null 2>&1 || true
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
        ;;
    --where)
        echo "workspace:    $WS"
        echo "registry:     $GRADLE_USER_HOME"
        echo "lock:         $LOCK"
        registry_lock_state
        lock_state=$?
        if [ "$lock_state" -eq 0 ]; then
            echo "holder:       none — free"
        elif [ "$lock_state" -eq 1 ]; then
            echo "holder:       $(describe_holder)"
        else
            echo "holder:       cannot probe $LOCK"
        fi
        echo "log dir:      $LOGDIR"
        echo "latest log:   $LOGDIR/latest"
        echo "free memory:  $(avail_mb) MB of $(total_mb) MB"
        echo "slots:        ${PYLON_SLOTS:-$(slots_default)} in $SLOTDIR"
        echo "slot holders:"
        any_slot=0
        for slot_file in "$SLOTDIR"/slot-*; do
            [ -e "$slot_file" ] || continue
            any_slot=1
            slot_name=$(basename "$slot_file")
            slot_line=$(head -1 "$slot_file" 2>/dev/null || true)
            slot_pid=$(sed -n 's/^pid=\([0-9]*\).*/\1/p' "$slot_file" 2>/dev/null | head -1)
            case "$(slot_state "$slot_file")" in
                held)
                    if [ -n "$slot_pid" ] && kill -0 "$slot_pid" 2>/dev/null; then
                        echo "  $slot_name: held by $slot_line (pid $slot_pid alive)"
                    else
                        echo "  $slot_name: held by another process; ${slot_line:-no holder line}; pid ${slot_pid:-unknown} is gone — stale holder line"
                    fi
                    ;;
                free)
                    echo "  $slot_name: free"
                    ;;
                *)
                    echo "  $slot_name: cannot probe"
                    ;;
            esac
        done
        [ "$any_slot" -eq 1 ] || echo "  none"
        echo "daemons:      $(pgrep -c -f 'org\.gradle\.launcher\.daemon\.bootstrap\.GradleDaemon' 2>/dev/null || echo 0)"
        exit 0
        ;;
esac

# ---- prerequisites -------------------------------------------------------
if ! command -v flock >/dev/null 2>&1; then
    echo "pylon-build: flock is not installed; refusing to build without a lock (exit 74)." >&2
    exit 74
fi

mkdir -p "$LOGDIR" "$SLOTDIR" 2>/dev/null || true
if [ ! -d "$LOGDIR" ] || [ ! -w "$LOGDIR" ]; then
    echo "pylon-build: cannot create the log directory $LOGDIR — the path is missing, not busy (exit 77)." >&2
    exit 77
fi
if [ ! -d "$SLOTDIR" ] || [ ! -w "$SLOTDIR" ]; then
    echo "pylon-build: cannot create the slot directory $SLOTDIR — the path is missing, not busy (exit 77)." >&2
    exit 77
fi

# ---- env validation ------------------------------------------------------
# Reject bad parallelism values before the registry lock is taken and stamped:
# arithmetic on them would otherwise die mid-build or spin as if the host were busy.
SLOTS="${PYLON_SLOTS:-$(slots_default)}"
WAIT_SECONDS="${PYLON_WAIT_SECONDS:-3600}"
case "$SLOTS" in
    ''|*[!0-9]*)
        echo "pylon-build: usage error: PYLON_SLOTS must be a positive integer (got '$SLOTS') (exit 2)." >&2
        exit 2
        ;;
esac
SLOTS=$((10#$SLOTS))
if [ "$SLOTS" -lt 1 ]; then
    echo "pylon-build: usage error: PYLON_SLOTS must be a positive integer (got '${PYLON_SLOTS}') (exit 2)." >&2
    exit 2
fi
case "$WAIT_SECONDS" in
    ''|*[!0-9]*)
        echo "pylon-build: usage error: PYLON_WAIT_SECONDS must be a nonnegative integer (got '$WAIT_SECONDS') (exit 2)." >&2
        exit 2
        ;;
esac
WAIT_SECONDS=$((10#$WAIT_SECONDS))

# ---- the registry lock ---------------------------------------------------
# The `if ! exec` matters: when the descriptor cannot be opened, flock fails with
# "Bad file descriptor", and a script that only tests flock's status reports that as
# "another build holds it" — which is how a missing directory was mistaken for a busy one.
if ! exec 9<>"$LOCK"; then
    echo "pylon-build: cannot open $LOCK — the directory is missing or not writable, not busy (exit 77)." >&2
    exit 77
fi
if ! flock -n 9; then
    echo "pylon-build: $(describe_holder)" >&2
    echo "pylon-build: wait for it, or run 'tools/build.sh --where' (exit 75)." >&2
    exit 75
fi

STARTED=$(date -u +%Y%m%dT%H%M%SZ)
printf 'pid=%d ws=%s started=%s cmd=%s\n' "$$" "$WS" "$STARTED" "$*" >"$LOCK"

SLOT_N=""
BUILD_PGID=""

release() {
    if [ -n "${SLOT_N:-}" ]; then printf '' >"$SLOTDIR/slot-$SLOT_N" 2>/dev/null || true; fi
    printf '' >"$LOCK" 2>/dev/null || true
}

stop_group() {
    local pgid="$BUILD_PGID"
    release
    [ -n "$pgid" ] || return 0
    BUILD_PGID=""
    kill -TERM -"$pgid" 2>/dev/null
    for _ in 1 2 3 4 5 6 7 8 9 10; do
        kill -0 -"$pgid" 2>/dev/null || return 0
        sleep 0.3
    done
    kill -KILL -"$pgid" 2>/dev/null
}

interrupted() {
    stop_group
    exit "$1"
}

# Installed before the slot wait: a waiter killed while waiting still owns the
# stamped registry lock and must clear it, and signals must stop the loop instead
# of returning into it.
trap stop_group EXIT
trap 'interrupted 130' INT
trap 'interrupted 143' TERM
trap 'interrupted 129' HUP

# ---- RAM slots -----------------------------------------------------------
# The registry lock guards one daemon; this guards the machine. Without it two registries
# can both read MemAvailable before either allocates, and both start.
WAIT_START=$(date +%s)
WAIT_DEADLINE=$(( WAIT_START + WAIT_SECONDS ))
WAIT_REPORTED=0
while [ -z "$SLOT_N" ]; do
    for i in $(seq 1 "$SLOTS"); do
        slot_file="$SLOTDIR/slot-$i"
        # `<>` keeps the file's contents: `>` would truncate the holder line of the build
        # that is currently using this slot, which is the information we want to read.
        # A slot file that cannot be opened is a path problem, not a busy host: retrying
        # it only spins until the timeout and then lies about why. No `2>/dev/null` here:
        # redirection on a bare `exec` is permanent, and would swallow every later message.
        if ! exec 8<>"$slot_file"; then
            echo "pylon-build: cannot open the slot file $slot_file — the path is missing or not writable, not busy (exit 77)." >&2
            exit 77
        fi
        if flock -n 8; then
            SLOT_N=$i
            printf 'pid=%d ws=%s started=%s cmd=%s\n' "$$" "$WS" "$STARTED" "$*" >"$slot_file"
            break
        fi
    done
    [ -n "$SLOT_N" ] && break
    if [ "$(date +%s)" -ge "$WAIT_DEADLINE" ]; then
        WAIT_ELAPSED=$(( $(date +%s) - WAIT_START ))
        echo "pylon-build: all $SLOTS build slot(s) are busy — waited ${WAIT_ELAPSED}s, the host is already building (exit 75)." >&2
        echo "pylon-build: run 'tools/build.sh --where' to see them." >&2
        exit 75
    fi
    if [ "$WAIT_REPORTED" -eq 0 ]; then
        echo "pylon-build: waiting for a build slot (timeout ${WAIT_SECONDS}s)"
        WAIT_REPORTED=1
    fi
    sleep 0.2
done

# ---- memory guard --------------------------------------------------------
# MemAvailable, not MemFree: page cache is reclaimable.
MIN_FREE_MB="${PYLON_MIN_FREE_MB:-2048}"
AVAIL_MB=$(avail_mb)
if [ "$MIN_FREE_MB" -gt 0 ] && [ "$AVAIL_MB" -lt "$MIN_FREE_MB" ]; then
    release
    echo "pylon-build: ${AVAIL_MB}MB available, need ${MIN_FREE_MB}MB — refusing to start (exit 76)." >&2
    echo "pylon-build: run 'tools/build.sh --stop', or override with PYLON_MIN_FREE_MB=0." >&2
    exit 76
fi

# ---- run -----------------------------------------------------------------
# One log per run. A single shared log is written by every build, so a sibling's run
# silently replaces the evidence of your own — which is exactly how a refusal was once
# read out of someone else's successful build.
LOG="$LOGDIR/$(date -u +%Y%m%dT%H%M%SZ)-$$.log"
ln -sfn "$LOG" "$LOGDIR/latest" 2>/dev/null || true
echo "== pylon-build [$$]: $* (workspace $WS)" | tee "$LOG"
echo "== log: $LOG" | tee -a "$LOG"

PREFIX=()
command -v nice >/dev/null 2>&1 && PREFIX+=(nice -n 10)
command -v ionice >/dev/null 2>&1 && PREFIX+=(ionice -c3)

GRADLE_ARGS=()
[ "${PYLON_DAEMON:-1}" != "1" ] && GRADLE_ARGS+=(--no-daemon)
GRADLE_ARGS+=("${PINNED[@]}" "$@")

# `exec 9>&-` closes the lock fd in the child: without it the build (and the daemon it
# starts) inherits fd 9 and keeps the lock held after this script exits, so the NEXT
# build is refused with 75 even though nothing is running. The slot fd is closed the
# same way for the same reason.
setsid bash -c 'exec 9>&-; exec 8>&-; exec "$@"' _ "${PREFIX[@]}" "${RUNNER[@]}" "$GRADLEW" "${GRADLE_ARGS[@]}" \
    >>"$LOG" 2>&1 &
BUILD_PID=$!
BUILD_PGID=$(ps -o pgid= -p "$BUILD_PID" 2>/dev/null | tr -d ' ')
wait "$BUILD_PID"
STATUS=$?
release
trap - EXIT
exit "$STATUS"
