#!/usr/bin/env bash
# Validate both modes without a daemon. The stand-in records argv and never starts a container.
set -euo pipefail

work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
root="$work/synthetic project"
mkdir -p "$root/scripts"
cp "$(dirname "$0")/bridge-smoke.sh" "$root/scripts/"
cd "$root"
printf '%s\n' '#!/usr/bin/env bash' 'printf "%q " docker "$@"' >docker
chmod +x docker
export PATH="$PWD:$PATH"
image="test/jdk@sha256:$(printf 'a%.0s' {1..64})"
reject() {
    local status=0
    bash scripts/bridge-smoke.sh "$@" >"$work/output" 2>/dev/null || status=$?
    [[ $status == 2 && ! -s $work/output ]]
}

reject --plan test/jdk:latest
reject --plan --privileged
reject --plan "${image%?}"
reject --run "$image"
plan=$(bash scripts/bridge-smoke.sh --plan "$image")
for flag in --pull=never --network=none --read-only --user=65532:65532 --cap-drop=ALL \
    --security-opt=no-new-privileges --pids-limit=96 --memory=512m --cpus=1 --entrypoint=java; do
    [[ " $plan " == *" $flag "* ]]
done
[[ $plan == *'target=/check\,readonly\,bind-recursive=disabled'* ]]
[[ $plan != *--publish* && $plan != *--privileged* && $plan != *docker.sock* ]]
staged=bridge/build/ping-smoke
test_dir=$staged/test/org/evoleq/breed/bridge
mkdir -p "$test_dir"
touch "$test_dir/PingTestKt.class"
ln -s "$root" "$staged/unexpected"
reject --run "$image"
unlink "$staged/unexpected"
[[ $(bash scripts/bridge-smoke.sh --run "$image") == "$plan" ]]
echo "PASS isolated ping launcher contract (no Docker)"
