#!/usr/bin/env bash
# One-command live gateway fixture recording (HTTP + WebSocket).
#
#   deploy/test/record.sh [staging-dir]
#
# Boots a fresh pod from the pinned CI digest, seeds deterministic state, records the
# HTTP fixtures and the WebSocket scenarios into staging, then tears the pod down.
# Nothing is committed: diff the staging output against the committed fixtures and
# reconcile by hand (see docs/plans/2026-12-21-live-gateway-fixture-recording.md).
#
# Environment:
#   PYLON_TEST_IMAGE    pinned image digest (defaults to the CI digest)
#   PYLON_TEST_PASSWORD fixture login password (generated per run if unset)
#   PYLON_TEST_DIST     built web dist directory (defaults to the Gradle output)
set -euo pipefail

HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO="$(cd "$HERE/../.." && pwd)"
STAGE="${1:-/tmp/pylon-record-$(date +%Y%m%d-%H%M%S)}"

PINNED_IMAGE="docker.io/nousresearch/hermes-agent@sha256:9e2becbb852d515be0261ae813bffbfc5bd0389446e90e7518f93b4d58be90a0"
export PYLON_TEST_IMAGE="${PYLON_TEST_IMAGE:-$PINNED_IMAGE}"
export PYLON_TEST_PASSWORD="${PYLON_TEST_PASSWORD:-$(od -An -tx1 -N12 /dev/urandom | tr -d ' \n')}"
export PYLON_TEST_DIST="${PYLON_TEST_DIST:-$REPO/ui/build/dist/wasmJs/productionExecutable}"
BASE="http://127.0.0.1:${PYLON_TEST_GATEWAY_PORT:-19119}"
POD="${PYLON_TEST_POD:-pylon-test}"

say() { printf 'record: %s\n' "$*"; }

wait_health() {
    for _ in $(seq 1 120); do
        if curl -fsS -m 2 "$BASE/api/health" >/dev/null 2>&1; then
            return 0
        fi
        sleep 1
    done
    say "gateway did not become healthy at $BASE/api/health" >&2
    return 1
}

cleanup() {
    bash "$HERE/pod.sh" down >/dev/null 2>&1 || true
}
trap cleanup EXIT

say "staging into $STAGE"
mkdir -p "$STAGE/http" "$STAGE/ws"
COOKIE_CACHE="$STAGE/.auth-cookies.json"
# One login per staging run: every recorder invocation shares this cache.
rm -f "$COOKIE_CACHE"

# Determinism starts from a clean pod data volume and the pinned pod config from
# pod.sh configure() (local and CI use the same pinned image + config).
say "wiping pod data volume for a clean recording"
bash "$HERE/pod.sh" wipe >/dev/null
bash "$HERE/pod.sh" up
wait_health

# Sessions come from the fixed fixture store (seed_sessions) so sessions.* fixtures are
# built from the fixed seeded session set instead of ambient pod state.
PYLON_TEST_BASE="$BASE" PYLON_TEST_POD="$POD" \
    python3 "$HERE/seed.py" files env cron webhooks kanban plugins profiles sessions
wait_health

say "recording HTTP fixtures"
python3 "$REPO/tools/gen-rpc-fixtures.py" record \
    --base-url "$BASE" --user seed --password "$PYLON_TEST_PASSWORD" \
    --out "$STAGE/http" --image-digest "$PYLON_TEST_IMAGE" \
    --cookie-cache "$COOKIE_CACHE"

say "recording WS scenarios (ready/turn/replay/projects-tree/vault)"
python3 "$REPO/tools/record_ws_fixtures.py" \
    --base-url "$BASE" --user seed --password "$PYLON_TEST_PASSWORD" \
    --out "$STAGE" --image-digest "$PYLON_TEST_IMAGE" \
    --cookie-cache "$COOKIE_CACHE" \
    --scenario ready --scenario turn --scenario replay --scenario projects_tree --scenario vault

say "recording WS approval prompt"
bash "$HERE/pod.sh" provider approval
python3 "$REPO/tools/record_ws_fixtures.py" \
    --base-url "$BASE" --user seed --password "$PYLON_TEST_PASSWORD" \
    --out "$STAGE" --image-digest "$PYLON_TEST_IMAGE" \
    --cookie-cache "$COOKIE_CACHE" \
    --scenario approval

say "recording WS clarify prompt"
bash "$HERE/pod.sh" provider clarify
python3 "$REPO/tools/record_ws_fixtures.py" \
    --base-url "$BASE" --user seed --password "$PYLON_TEST_PASSWORD" \
    --out "$STAGE" --image-digest "$PYLON_TEST_IMAGE" \
    --cookie-cache "$COOKIE_CACHE" \
    --scenario clarify

say "done; staged files:"
find "$STAGE" -type f -name '*.json' | sort | sed 's/^/  /'
