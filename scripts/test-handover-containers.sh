#!/usr/bin/env bash
# One review handover between separate containers. Disposable identities, no model calls, no published ports.
set -euo pipefail
umask 077
cd "$(dirname "$0")/.."
[[ $# == 0 ]] || { echo "Usage: bash scripts/test-handover-containers.sh" >&2; exit 2; }
context=$(docker context inspect --format '{{.Endpoints.docker.Host}}')
[[ ${DOCKER_HOST:-$context} == unix://* ]] || { echo 'Select a local Docker Engine.' >&2; exit 2; }

project=breed-handover-$(openssl rand -hex 8)
BRIDGE_TEST_DIR=$(mktemp -d)
export BRIDGE_TEST_DIR
export BRIDGE_TEST_IMAGE="breed-bridge:$project"
compose=(docker compose --env-file /dev/null -p "$project" -f bridge/deploy/compose.handover.yaml --profile participant)
cleanup() {
    "${compose[@]}" down --volumes --timeout 5 >/dev/null 2>&1 || echo "Check test project $project" >&2
    docker image rm "$BRIDGE_TEST_IMAGE" >/dev/null 2>&1 || true
    rm -rf -- "$BRIDGE_TEST_DIR"
}
trap cleanup EXIT
trap 'exit 130' INT
trap 'exit 143' TERM
"${compose[@]}" config --quiet
docker build --quiet --file bridge/deploy/Dockerfile --tag "$BRIDGE_TEST_IMAGE" .
"${compose[@]}" pull --quiet stalled

make_identity() {
    local role=$1 purpose=$2 dir=$BRIDGE_TEST_DIR/$1
    mkdir "$dir"
    openssl rand -hex 32 > "$dir/password"
    openssl req -new -x509 -newkey ec -pkeyopt ec_paramgen_curve:prime256v1 \
        -nodes -days 1 -subj "/CN=$role.test" -keyout "$BRIDGE_TEST_DIR/$role.key" \
        -addext "subjectAltName=DNS:$role.test" -addext 'basicConstraints=critical,CA:FALSE' \
        -addext "extendedKeyUsage=$purpose" -out "$BRIDGE_TEST_DIR/$role.pem" 2>/dev/null
    openssl pkcs12 -export -name identity -inkey "$BRIDGE_TEST_DIR/$role.key" \
        -in "$BRIDGE_TEST_DIR/$role.pem" -passout "file:$dir/password" -out "$dir/identity.p12"
}
make_identity server serverAuth
make_identity copilot clientAuth
make_identity claude clientAuth
participants=$BRIDGE_TEST_DIR/server/participants
mkdir "$participants"
cp "$BRIDGE_TEST_DIR/copilot.pem" "$participants/copilot.implementor.pem"
cp "$BRIDGE_TEST_DIR/claude.pem" "$participants/claude.reviewer.pem"
cp "$BRIDGE_TEST_DIR/server.pem" "$BRIDGE_TEST_DIR/copilot/peer.pem"
cp "$BRIDGE_TEST_DIR/server.pem" "$BRIDGE_TEST_DIR/claude/peer.pem"
# The private parent stays 0700. Only role-specific children enter read-only mounts.
find "$BRIDGE_TEST_DIR"/{server,copilot,claude} -type d -exec chmod 0755 {} + -o -type f -exec chmod 0444 {} +

as() { local who=$1; shift; "${compose[@]}" run --rm --no-deps -T "$who" "$@" 2>"$BRIDGE_TEST_DIR/errors"; }
expect() {
    local wanted=$1 label=$2 status=0; shift 2
    output=$(as "$@") || status=$?
    [[ $status == "$wanted" ]] || {
        echo "FAIL $label: exit $status instead of $wanted" >&2
        cat "$BRIDGE_TEST_DIR/errors" >&2; "${compose[@]}" logs server >&2; exit 1
    }
    echo "PASS $label"
}
refused() { grep -q "Refused: $1" "$BRIDGE_TEST_DIR/errors" || { echo "FAIL expected $1" >&2; exit 1; }; }

# Readiness means that the server answers a participant, here by refusing an unknown order.
start_server() {
    "${compose[@]}" up -d --force-recreate server 2>/dev/null
    for _ in {1..20}; do as copilot result order-ready </dev/null >/dev/null || true
        grep -q 'UNKNOWN_ORDER' "$BRIDGE_TEST_DIR/errors" && return; sleep 1; done
    "${compose[@]}" logs server >&2; echo 'Server did not start' >&2; exit 1
}

commit=$(printf 'a%.0s' {1..40})
start_server
expect 0 'copilot sends an order' copilot send order-0001 claude example/project 7 "$commit" <<<'Bitte prüfen. Nur lesen.'
[[ $output == "example/project#7 claude $commit" ]]
expect 3 'copilot sees that the report is missing' copilot result order-0001 </dev/null
start_server
expect 0 'claude finds the order after a server restart' claude inbox </dev/null
reference=${output%% *}
[[ $output == "$reference example/project#7 $commit" ]]
expect 0 'claude reads the order' claude show "$reference" </dev/null
[[ $output == *"commit: $commit"*'Bitte prüfen. Nur lesen.' ]]
expect 1 'copilot cannot answer its own order' copilot report "$reference" "$commit" NO_BLOCKING_FINDINGS <<<'ok'
refused WRONG_ROLE
expect 0 'claude sends the report' claude report "$reference" "$commit" CHANGES_REQUESTED <<<'Ein Befund.'
expect 0 'copilot receives the report' copilot result order-0001 </dev/null
[[ $output == *'outcome: CHANGES_REQUESTED'*'Ein Befund.' ]]
next=$(printf 'b%.0s' {1..40})
expect 0 'copilot sends a follow-up' copilot follow-up order-0002 order-0001 "$next" <<<'Behoben.'
[[ $output == "example/project#7 claude $next" ]]
expect 1 'a changed repeat is refused without a target' copilot follow-up order-0002 order-0001 "$commit" <<<'Behoben.'
refused CONFLICTING_REPEAT
[[ -z $output ]]
expect 0 'the follow-up keeps the pull request' claude inbox </dev/null
[[ $output == *" example/project#7 $next" && $output != *$'\n'* ]]

"${compose[@]}" up -d stalled 2>/dev/null
for _ in {1..20}; do "${compose[@]}" logs stalled | grep -q holding && break; sleep 0.5; done
expect 0 'forty stalled connections do not block claude' claude inbox </dev/null
for _ in {1..30}; do "${compose[@]}" logs stalled | grep -q released && break; sleep 1; done
"${compose[@]}" logs stalled | grep -q released || { echo 'FAIL stalled connections stay open' >&2; exit 1; }
echo 'PASS the server closes stalled connections'

rm -f "$participants/claude.reviewer.pem"
start_server
expect 4 'a removed participant is blocked' claude inbox </dev/null
expect 0 'the other participant continues' copilot result order-0001 </dev/null
echo 'Handover trial passed'
