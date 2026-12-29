#!/usr/bin/env bash
# Follows bridge/operate/README.md with throwaway keys on this computer. Linux with a local Docker Engine.
set -euo pipefail
export MSYS_NO_PATHCONV=1
source_dir="$(cd "$(dirname "$0")/.." && pwd)"
work="$(mktemp -d)"
port="${HANDOVER_TEST_PORT:-19444}"
project="breed-manual-$(openssl rand -hex 4)"
cp -r "$source_dir/bridge" "$source_dir/build.gradle.kts" "$work/"
cd "$work/bridge/operate"
own() { docker run --rm -v "$work:/work" --entrypoint chown "$1" -R "$2" "/work/$3"; }
helper='python:3.13-alpine@sha256:2dafa4c95926379dcc636436837cce19e084c7c42cf65f141e011529febca06e'
server() { docker compose -p "$project-server" --env-file server.env -f compose.server.yaml "$@"; }
# The test name leads to this computer. Everything else is as in the manual.
cat > test-name.yaml <<'Y'
services:
  participant:
    network_mode: host
    extra_hosts: ["handover.example.org:127.0.0.1"]
Y
as() { local who=$1; shift
  docker compose -p "$project-$who" --env-file "$who.env" -f compose.participant.yaml -f test-name.yaml run --rm -T participant "$@"; }
cleanup() {
  server down --volumes --timeout 5 >/dev/null 2>&1 || true
  own "$helper" "$(id -u):$(id -g)" . >/dev/null 2>&1 || true
  rm -rf -- "$work"
}
trap cleanup EXIT
expect() { # exit code, text, participant, command
  local want=$1 text=$2 got=0; shift 2
  output="$(as "$@" 2>&1)" || got=$?
  [[ $got == "$want" && $output == *"$text"* ]] || { echo "FAIL $*: exit $got, $output" >&2; server logs server >&2; exit 1; }
  echo "PASS $*"
}

bash identity server handover.example.org server >/dev/null
mkdir server/participants
bash identity participant codex codex >/dev/null
bash identity participant claude claude >/dev/null
cp codex/certificate.pem server/participants/codex.implementor.pem
cp claude/certificate.pem server/participants/claude.reviewer.pem
for who in codex claude; do cp server/certificate.pem "$who/peer.pem"; done
settings() { sed -e "s|^HANDOVER_PORT=.*|HANDOVER_PORT=$port|" -e "s|^HANDOVER_LISTEN=.*|HANDOVER_LISTEN=127.0.0.1|" \
  -e "s|^HANDOVER_SERVER_DIR=.*|HANDOVER_SERVER_DIR=$PWD/server|" -e "s|^HANDOVER_PARTICIPANT_DIR=.*|HANDOVER_PARTICIPANT_DIR=$PWD/$1|" settings.example.env; }
for who in server codex claude; do settings "$who" > "$who.env"; own "$helper" 65532:65532 "bridge/operate/$who"; done
server up -d --build --wait

expect 1 UNKNOWN_ORDER codex result order-0000 </dev/null
expect 0 "" claude inbox </dev/null
commit="$(printf 'a%.0s' {1..40})"
expect 0 "example/project#1 claude" codex send order-0001 claude example/project 1 "$commit" <<<"Please review. Read only."
expect 0 "example/project#1 $commit" claude inbox </dev/null
reference="$(grep -oE '^[0-9a-f]{32}' <<<"$output")"
expect 0 "Read only." claude show "$reference" </dev/null
expect 0 "" claude report "$reference" "$commit" CHANGES_REQUESTED <<<"One finding."
expect 0 "One finding." codex result order-0001 </dev/null
log="$(server logs server)"
[[ $log == *"claude report OK"* && $log != *finding* ]] || { echo "FAIL log: $log" >&2; exit 1; }
docker run --rm -v "$PWD/server:/server" --entrypoint rm "$helper" /server/participants/claude.reviewer.pem
server restart server >/dev/null 2>&1
for _ in {1..30}; do as codex result order-0001 </dev/null >/dev/null 2>&1 && break; sleep 1; done
expect 4 "certificate is blocked" claude inbox </dev/null
expect 0 "One finding." codex result order-0001 </dev/null
echo "The manual works"
