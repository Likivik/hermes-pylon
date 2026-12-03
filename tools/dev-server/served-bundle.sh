#!/usr/bin/env bash
# "Is the dev server handing out the build I just made?"
#
# The server owns the answer: GET /__pylon/served reports the dist it serves, the sha256 of
# ui.js and the hashed wasm names that ui.js references. This script compares that with the
# dist on disk, so a stale DIST_ROOT, a stale server process and a pinned old bundle are all
# one exit code instead of an afternoon of curl.
#
# Usage:
#   tools/dev-server/served-bundle.sh
#   tools/dev-server/served-bundle.sh --url http://127.0.0.1:8080 \
#       --dist ui/build/dist/wasmJs/developmentExecutable
#
# Requires serve.py started with DIST_ROOT pointing at the same dist (it defaults to /srv).
set -uo pipefail

URL="http://127.0.0.1:8080"
DIST="ui/build/dist/wasmJs/developmentExecutable"

while [ $# -gt 0 ]; do
    case "$1" in
        --url) URL="${2:?--url needs a value}"; shift 2 ;;
        --dist) DIST="${2:?--dist needs a value}"; shift 2 ;;
        -h|--help) sed -n '2,16p' "$0" | sed 's/^# \{0,1\}//'; exit 0 ;;
        *) echo "served-bundle: unknown argument $1" >&2; exit 2 ;;
    esac
done

fail() { echo "served-bundle: $*" >&2; exit 1; }

[ -f "$DIST/ui.js" ] || fail "no ui.js in $DIST — is that the built dist?"
command -v python3 >/dev/null || fail "python3 is required to read the server's JSON"

report=$(curl -fsS --max-time 5 "$URL/__pylon/served" 2>/dev/null) ||
    fail "no /__pylon/served at $URL — the server predates this route; restart tools/dev-server/serve.py"

eval "$(printf '%s' "$report" | python3 -c '
import json, sys
d = json.load(sys.stdin)
if "error" in d:
    sys.exit("served-bundle: server refused to answer: " + d["error"])
print("SERVED_DIST=%r" % (d.get("dist", ""),))
print("SERVED_SHA=%r" % (d.get("ui_js_sha256", ""),))
print("SERVED_WASM=%r" % (",".join(d.get("wasm", [])),))
print("SERVED_AT=%r" % (d.get("index_mtime", "?"),))
')" || fail "could not parse the server's answer"

DISK_SHA=$(sha256sum "$DIST/ui.js" | cut -d' ' -f1)
[ "$SERVED_SHA" = "$DISK_SHA" ] ||
    fail "ui.js differs — server serves a different dist
  served: $SERVED_SHA ($SERVED_DIST)
  on disk: $DISK_SHA ($DIST)
  restart serve.py with DIST_ROOT=$DIST"

[ -n "$SERVED_WASM" ] || fail "server reports no hashed wasm — the check would prove nothing"

for name in ${SERVED_WASM//,/ }; do
    code=$(curl -s -o /dev/null -w '%{http_code}' --max-time 5 "$URL/$name")
    [ "$code" = "200" ] || fail "$name answers $code through $URL — the bundle is not being served"
done

# Anything hashed on disk that the server does not reference must not be reachable: that is how
# an old bundle stays alive after a rebuild.
for path in "$DIST"/*.wasm; do
    name=$(basename "$path")
    case ",$SERVED_WASM," in
        *",$name,"*) continue ;;
    esac
    code=$(curl -s -o /dev/null -w '%{http_code}' --max-time 5 "$URL/$name")
    [ "$code" = "404" ] || fail "$name is stale on disk and still answers $code — it would be served"
done

# The app bundle is the larger of the referenced wasm files; the other is the skiko runtime.
app=""
app_size=0
for name in ${SERVED_WASM//,/ }; do
    s=$(stat -c '%s' "$DIST/$name" 2>/dev/null || echo 0)
    if [ "$s" -gt "$app_size" ]; then app="$name"; app_size="$s"; fi
done
echo "served: $app (${app_size} bytes)  on-disk: match  ui.js: match  built: $SERVED_AT"
