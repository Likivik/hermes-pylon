#!/usr/bin/env bash
# The throwaway Hermes test instance, as a rootless pod.
#
#   deploy/test/pod.sh up      create the pod, start stub + gateway + dist server
#   deploy/test/pod.sh down    stop and remove everything except the data volume
#   deploy/test/pod.sh status  what is running
#   deploy/test/pod.sh wipe    down, then delete the data volume too
#
# No root, no OS user, no systemd unit: everything runs as the invoking user inside a
# rootless pod on an INTERNAL podman network. Verified on this host (podman 6.1.4,
# netavark + pasta): a published port on an internal network answers on the host
# (curl -> 200) while egress from the container is blocked.
#
# Pylon and Chrome stay on the host. Chrome in the pod would need a much larger image,
# and an internal network plus one loopback port already gives what we want.
set -euo pipefail

# The fixture password is generated per run and never stored. pod.sh exports it so
# the server registers it and seed.py/verify.py sign in with the same value.
PYLON_TEST_PASSWORD="${PYLON_TEST_PASSWORD:-$(od -An -tx1 -N16 /dev/urandom | tr -d ' \n')}"
export PYLON_TEST_PASSWORD
# The Webapp's listener names its sign-in cookies after its home (digest of HERMES_HOME).
# Greenfield fixture homes are never shared, so the gateway's boot-time hash is stable enough.
SIGN_SECRET="${PYLON_TEST_SIGN_SECRET:-$(od -An -tx1 -N24 /dev/urandom | tr -d ' \n')}"
export SIGN_SECRET
LOGIN_HASH=""

POD="${PYLON_TEST_POD:-pylon-test}"
NET="${PYLON_TEST_NET:-pylon-test-net}"
VOL="${PYLON_TEST_VOL:-pylon-test-data}"
IMAGE="${PYLON_TEST_IMAGE:-docker.io/nousresearch/hermes-agent:latest}"
GATEWAY_PORT="${PYLON_TEST_GATEWAY_PORT:-19119}"
PREVIEW_PORT="${PYLON_TEST_PREVIEW_PORT:-18080}"
HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO="$(cd "$HERE/../.." && pwd)"
DIST="${PYLON_TEST_DIST:-$REPO/ui/build/dist/wasmJs/productionExecutable}"

say() { printf '%s\n' "$*"; }

preflight() {
    command -v podman >/dev/null || { say "podman is required"; exit 1; }
    podman info >/dev/null 2>&1 || { say "podman does not work rootless here"; exit 1; }
    case "$IMAGE" in
        *:latest)
            if [ "${PYLON_ALLOW_LATEST:-0}" != "1" ]; then
                say "refusing to run :latest — set PYLON_TEST_IMAGE to a pinned tag or digest,"
                say "or PYLON_ALLOW_LATEST=1 if you really want a moving target"
                exit 1
            fi
            ;;
    esac
    [ -d "$DIST" ] || { say "no dist at $DIST — build it first (:ui:wasmJsBrowserDistribution)"; exit 1; }
}

network() {
    podman network exists "$NET" 2>/dev/null || podman network create --internal "$NET" >/dev/null
}

wait_for() {
    local url="$1" label="$2"
    for _ in $(seq 1 45); do
        if curl -fsS -m 2 "$url" >/dev/null 2>&1; then say "$label up: $url"; return 0; fi
        sleep 2
    done
    say "$label did not answer at $url" >&2
    podman pod logs "$POD" 2>&1 | tail -20 >&2
    return 1
}

up() {
    preflight
    network
    # The dist directory and serve.py are bind mounts fixed when the pod is created. After a
    # rebuild, or after this repo is checked out into a different workspace, an existing pod
    # keeps serving the OLD tree — the app looks current and is not. Recreate the pod instead of
    # reusing it. The data volume and the internal network survive, so seeded state and the
    # fixture login are kept.
    if podman pod exists "$POD" 2>/dev/null; then
        say "recreating pod $POD (its mounts are pinned at creation)"
        podman pod rm -f "$POD" >/dev/null
    fi
    podman pod create --name "$POD" --network "$NET" \
        -p "127.0.0.1:${GATEWAY_PORT}:9119" \
        -p "127.0.0.1:${PREVIEW_PORT}:8080" >/dev/null

    # Stub first: sessions and logs are seeded by running one conversation against it.
    podman run -d --pod "$POD" --name "${POD}-stub" \
        -v "$HERE/stub_provider.py:/opt/stub_provider.py:ro,Z" \
        "$IMAGE" python3 /opt/stub_provider.py --host 127.0.0.1 --port 19200 >/dev/null

    # The Webapp's wildcard bind requires a sign-in provider before the listener starts;
    # the basic-auth pair rides the container env from the first start (restart below
    # picks up webapp.* written by configure()).
    LOGIN_HASH=$(printf '%s' "$PYLON_TEST_PASSWORD" | podman run --rm -i --entrypoint python3 "$IMAGE" -c \
        "import sys; from plugins.dashboard_auth.basic import hash_password; print(hash_password(sys.stdin.read()))" 2>/dev/null)
    [ -n "$LOGIN_HASH" ] || { say "could not hash the fixture password"; exit 1; }
    podman run -d --pod "$POD" --name "${POD}-gateway" \
        -e HERMES_HOME=/opt/data \
        -e API_SERVER_HOST=0.0.0.0 \
        -e API_SERVER_KEY="${API_SERVER_KEY:-stub-key-0123456789abcdef0123456789}" \
        -e HERMES_DASHBOARD_BASIC_AUTH_USERNAME=seed \
        -e HERMES_DASHBOARD_BASIC_AUTH_PASSWORD_HASH="$LOGIN_HASH" \
        -e HERMES_DASHBOARD_BASIC_AUTH_SECRET="$SIGN_SECRET" \
        -v "${VOL}:/opt/data:Z" \
        "$IMAGE" gateway run >/dev/null

    # The built app, served over the pod's shared loopback and published to the host.
    # It must also forward /api, /auth and the websocket to the gateway Webapp: a bare static
    # server leaves the app dialling its own origin and failing, so nothing can assert a
    # connected socket. See tools/dev-server/serve.py.
    # No checkout is mounted in the container, so the stamp cannot be compared here.
    podman run -d --pod "$POD" --name "${POD}-dist" \
        -e DIST_ROOT=/srv \
        -e PYLON_PROXY_TARGET=http://127.0.0.1:9119 \
        -e PYLON_ALLOW_STALE_DIST=1 \
        -e BIND=0.0.0.0 \
        -v "$DIST:/srv:ro,Z" \
        -v "$HERE/../../tools/dev-server/serve.py:/opt/serve.py:ro,Z" \
        "$IMAGE" python3 /opt/serve.py >/dev/null

    wait_for "http://127.0.0.1:${PREVIEW_PORT}/" "dist server"
    # 19119 belongs to the gateway's Webapp, which comes up after configure() enables it
    # and restarts the container, so here only wait on the container being alive.
    for _ in $(seq 1 20); do
        if podman ps --filter "name=${POD}-gateway" --format '{{.Status}}' | grep -q "^Up"; then
            say "gateway container up"
            break
        fi
        sleep 2
    done
}

# The gateway hosts the Webapp on the same published port the dashboard used.
webapp_up() {
    podman restart "${POD}-gateway" >/dev/null
    wait_for "http://127.0.0.1:${GATEWAY_PORT}/api/health" "gateway webapp"
    # /api/health answers before the gateway's control socket accepts CLI clients; seeding
    # runs `hermes -z` immediately after `up`, and a connect too early resets.
    for _ in $(seq 1 60); do
        if podman exec "${POD}-gateway" hermes sessions list >/dev/null 2>&1; then
            say "gateway CLI ready"
            return 0
        fi
        sleep 1
    done
    say "gateway CLI did not become ready" >&2
    return 1
}

configure() {
    # Every setting goes through `hermes config set` inside the container: the guard refuses
    # hand-written config, and a guessed schema could route to a real endpoint.
    cfg() { podman exec "${POD}-gateway" hermes config set "$@"; }
    cfg providers.stub \
        "{\"name\":\"Stub\",\"api\":\"http://127.0.0.1:19200/v1\",\"key_env\":\"PYLON_STUB_KEY\",\"api_mode\":\"chat_completions\",\"models\":[\"stub-1\"]}"
    cfg model.provider custom:stub
    cfg model.default stub-1
    # The Webapp listener reads webapp.*; the gateway container carries the basic-auth
    # hash/secret in its env (up() built them), and webapp_up() restarts it to apply these.
    cfg webapp.enabled true
    cfg webapp.host 0.0.0.0
    cfg webapp.port 9119
    cfg dashboard.basic_auth.username seed
    cfg "dashboard.basic_auth.password_hash" "$LOGIN_HASH"
    printf 'PYLON_STUB_KEY=stub-key\n' | podman exec -i "${POD}-gateway" sh -c 'cat > /opt/data/.env'

    local seen
    seen=$(podman exec "${POD}-gateway" hermes config get model.provider 2>/dev/null | tr -d '" ')
    [ "$seen" = "custom:stub" ] || { say "model.provider is '$seen', expected custom:stub" >&2; return 1; }
    say "model routed to the stub"
}

provider_up() {
    local src="$REPO/deploy/test/fake_llm_provider.py"
    local scripts="$REPO/deploy/test/chat_scripts.py"
    # Which script the provider serves. One per process, so the fixture restarts it per shape.
    local script="${1:-markdown}"
    [ -f "$src" ] || { say "missing vendored provider: $src" >&2; return 1; }
    [ -f "$scripts" ] || { say "missing chat scripts: $scripts" >&2; return 1; }
    # The stub answers one canned line and no tool calls. The scripted provider replaces it on
    # the same port, so the gateway config (`custom:stub` -> 127.0.0.1:19200) never changes.
    podman stop "${POD}-stub" >/dev/null 2>&1 || true
    podman rm -f "${POD}-stub" >/dev/null 2>&1 || true
    podman rm -f "${POD}-provider" >/dev/null 2>&1 || true
    podman run -d --pod "$POD" --name "${POD}-provider" \
        -v "$src:/opt/fake_llm_provider.py:ro" \
        -v "$scripts:/opt/chat_scripts.py:ro" \
        "$IMAGE" python3 /opt/chat_scripts.py "$script" 19200 >/dev/null
    local code=""
    for _ in $(seq 1 20); do
        code=$(podman exec "${POD}-gateway" sh -c \
            'curl -s -m 2 -o /dev/null -w "%{http_code}" -X POST http://127.0.0.1:19200/v1/chat/completions -H "content-type: application/json" -d "{\"model\":\"stub\",\"messages\":[{\"role\":\"user\",\"content\":\"ping\"}]}"' 2>/dev/null) || true
        [ "$code" = "200" ] && { say "scripted provider up on :19200 (script: $script)"; return 0; }
        sleep 0.5
    done
    say "scripted provider did not answer on :19200 (last: ${code:-none})" >&2
    podman logs --tail 20 "${POD}-provider" 2>&1 | tail -5 >&2 || true
    return 1
}

down() {
    podman pod stop "$POD" >/dev/null 2>&1 || true
    podman pod rm -f "$POD" >/dev/null 2>&1 || true
    say "pod removed (volume $VOL kept)"
}

status() {
    podman ps --pod --format '{{.Names}}\t{{.Status}}' 2>/dev/null | grep "^${POD}-" || say "nothing running"
}

case "${1:-}" in
    up) up; configure; provider_up ; webapp_up ;;
    provider) provider_up "${2:-markdown}" ;;
    down) down ;;
    wipe) down; podman volume rm -f "$VOL" >/dev/null 2>&1 || true; say "volume $VOL deleted" ;;
    status) status ;;
    *) say "usage: $0 {up|down|wipe|status}"; exit 2 ;;
esac
