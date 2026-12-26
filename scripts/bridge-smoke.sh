#!/usr/bin/env bash
# No Docker contact in plan mode. The operator supplies a reviewed, locally available JDK 21 image.
set -euo pipefail

fail() { printf '%s\n' "$1" >&2; exit 2; }
[[ $# == 2 && ( $1 == --plan || $1 == --run ) ]] || fail 'Usage: bridge-smoke.sh --plan|--run repository@sha256:<digest>'
image=$2
[[ $image =~ ^[a-z0-9][a-z0-9._/-]*@sha256:[0-9a-f]{64}$ ]] || fail 'A digest-pinned image is required'

root=$(cd -P -- "$(dirname -- "$0")/.." && pwd)
staged=$root/bridge/build/ping-smoke
[[ $staged != *,* && $staged != *$'\n'* && $staged != *'"'* ]] || fail 'Unsupported mount path'
args=(
    run --rm --init --pull=never --network=none --read-only
    --user=65532:65532 --cap-drop=ALL --security-opt=no-new-privileges
    --memory=512m --cpus=1 --pids-limit=96
    --tmpfs=/tmp:rw,noexec,nosuid,nodev,size=32m,mode=1777
    --mount "type=bind,source=$staged,target=/check,readonly,bind-recursive=disabled"
    --entrypoint=java "$image" -cp '/check/test:/check/*' org.evoleq.breed.bridge.PingTestKt
)
if [[ $1 == --plan ]]; then
    printf '%q ' docker "${args[@]}"
    printf '\n'
    exit 0
fi
[[ -d $staged && $(cd -P "$staged" && pwd) == "$staged" ]] || fail 'Run gradle :bridge:stagePingSmoke first'
[[ -f $staged/test/org/evoleq/breed/bridge/PingTestKt.class ]] || fail 'Missing smoke test'
link=$(find "$staged" -type l -print -quit)
[[ -z $link ]] || fail 'Unexpected link in smoke payload'
exec docker "${args[@]}"
