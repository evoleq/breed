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
# The manual uses sudo. A container with root rights replaces it here.
sudo() { docker run --rm -v "$work:$work" -w "$PWD" --entrypoint "$1" "$helper" "${@:2}"; }
helper='python:3.13-alpine@sha256:2dafa4c95926379dcc636436837cce19e084c7c42cf65f141e011529febca06e'
client='docker:28-cli@sha256:625d9431a9f54c5a2bc90f24f0e1c3d55b1349fd857dd85035f98c2c9acbdd4d'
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
# Git must ignore every key and setting.
git init -q .
[[ -z "$(git ls-files --others --exclude-standard | grep -vxE '\.gitignore|README\.md|compose\.(server|participant)\.yaml|identity|settings\.example\.env' || true)" ]] ||
  { echo "FAIL .gitignore" >&2; git ls-files --others --exclude-standard >&2; exit 1; }
if ls */key.tmp >/dev/null 2>&1; then echo "FAIL an unencrypted key remains" >&2; exit 1; fi
cp claude/certificate.pem claude.pem
settings() { sed -e "s|^HANDOVER_PORT=.*|HANDOVER_PORT=$port|" -e "s|^HANDOVER_LISTEN=.*|HANDOVER_LISTEN=127.0.0.1|" \
  -e "s|^HANDOVER_SERVER_DIR=.*|HANDOVER_SERVER_DIR=$PWD/server|" -e "s|^HANDOVER_PARTICIPANT_DIR=.*|HANDOVER_PARTICIPANT_DIR=$PWD/$1|" settings.example.env; }
for who in server codex claude; do settings "$who" > "$who.env"; own "$helper" 65532:65532 "bridge/operate/$who"; done
server up -d --build --wait
container="$(server ps -q server)"
facts="$(docker inspect --format '{{.Config.User}} {{.HostConfig.ReadonlyRootfs}} {{.HostConfig.CapDrop}} {{(index (index .HostConfig.PortBindings "9444/tcp") 0).HostIp}} {{.Config.Entrypoint}}' "$container")"
[[ $facts == "65532:65532 true [ALL] 127.0.0.1 "*maxConnections=64*maxReqHeaders=24*maxReqHeaderSize=8192*maxReqTime=5*maxRspTime=10* ]] ||
  { echo "FAIL server limits: $facts" >&2; exit 1; }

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
# Runs a command exactly as the manual states it. The optional sed script changes names only.
manual() { # beginning of the command, sed script
  local command
  command="$(grep -oE "(\`|^ *)$1[^\`]*" README.md | sed -E 's/^(`| +)//' | sort -u)"
  [[ -n $command && $command != *$'\n'* ]] || { echo "FAIL not exactly one command in the manual: $1: $command" >&2; exit 1; }
  eval "$(sed -e "${2:-}" <<< "$command")"
}
restart() { server up -d --force-recreate --wait >/dev/null 2>&1; }
must_restart() { restart || { echo "FAIL the server does not come back" >&2; server logs --tail 5 server >&2; exit 1; }; }
manual 'sudo rm server/' 's|codex.implementor|claude.reviewer|'
must_restart
expect 4 "certificate is blocked" claude inbox </dev/null
expect 0 "One finding." codex result order-0001 </dev/null

# Add a participant again. A file that only root can read must not look like success.
sudo cp claude.pem server/participants/claude.reviewer.pem
sudo chmod 600 server/participants/claude.reviewer.pem
if restart; then echo "FAIL the restart hides an unreadable certificate" >&2; exit 1; fi
manual 'sudo install ' 's|codex.implementor|claude.reviewer|; s|codex.pem|claude.pem|'
must_restart
expect 0 "" claude inbox </dev/null

# Replace the certificate of a participant.
bash identity participant codex codex2 >/dev/null
cp codex2/certificate.pem codex.pem
manual 'sudo install '
manual 'sudo cp codex/peer.pem '
manual 'sudo chown -R 65532:65532 codex2'
must_restart
expect 4 "" codex result order-0001 </dev/null
sed -i "s|^HANDOVER_PARTICIPANT_DIR=.*|HANDOVER_PARTICIPANT_DIR=$PWD/codex2|" codex.env
expect 0 "One finding." codex result order-0001 </dev/null
sed -i "s|^HANDOVER_PARTICIPANT_DIR=.*|HANDOVER_PARTICIPANT_DIR=$PWD/codex|" codex.env
sudo cp -r codex2/. codex/

# The command for an agent, copied from the manual. Only the folder and the test name differ.
sed -n '/^  #!\/bin\/sh$/,/^  ```$/p' README.md | sed -e '$d' -e 's/^  //' -e "s|/srv/breed|$work|" \
  -e 's|compose.participant.yaml|& -f test-name.yaml|' > breed-handover
grep -q 'exec /usr/bin/env -i' breed-handover || { echo "FAIL command for an agent not found" >&2; exit 1; }
for command in 'sudo chown -R root:root' 'sudo chmod -R go-w' 'sudo chown -R 65532:65532 /srv/breed'; do manual "$command" "s|/srv/breed|$work|"; done
docker run --rm -i -v /var/run/docker.sock:/var/run/docker.sock -v "$work:$work" -w "$PWD" --entrypoint sh "$client" -es <<'S'
apk add --no-cache sudo >/dev/null
adduser -D agent
cp codex.env settings.env
install -m 755 breed-handover /usr/local/bin/
echo 'agent ALL=(root) NOPASSWD: /usr/local/bin/breed-handover' > /etc/sudoers.d/breed-handover
echo 'Defaults env_keep += "DOCKER_HOST HANDOVER_HOST"' > /etc/sudoers.d/variables
agent() { sudo -u agent env HOME=/tmp "$@" </dev/null; }
agent env DOCKER_HOST=tcp://127.0.0.1:1 HANDOVER_HOST=wrong.example.org /usr/local/bin/breed-handover result order-0001 | grep -q "One finding."
if agent sudo -n id 2>/dev/null || agent docker ps 2>/dev/null || agent cat codex/password 2>/dev/null; then echo "FAIL the agent has further rights" >&2; exit 1; fi
S
echo "PASS agent"
echo "The manual works"
