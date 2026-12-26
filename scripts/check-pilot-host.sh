#!/usr/bin/env bash
# Checks whether this host can run pilot roles in containers. Uses synthetic data, its own volumes
# and simulated models. Needs no sign-in. Runs the pinned provider CLIs from the images.
# Set BREED_PILOT_CODEX_EXECUTABLE to also check the sandbox of a Linux Codex executable.
# Pass --require-sandbox to fail when a sandbox is blocked.
set -euo pipefail
cd "$(dirname "$0")/.."
work=$(mktemp -d)
host_dir="$work"
if command -v cygpath > /dev/null; then
  # Git Bash: Docker needs Windows paths, container paths must stay as written.
  host_dir=$(cygpath -m "$work")
  export MSYS_NO_PATHCONV=1
fi
chmod 755 "$work"
export BREED_PILOT_CONFIG="$host_dir/pilot.properties" BREED_PILOT_EXECUTION_DIR="$host_dir"
project="breed-host-check-$$"
export BREED_PILOT_CLAUDE_IMAGE="${project}-claude:local"
export BREED_PILOT_COPILOT_IMAGE="${project}-copilot:local"
claude=(docker compose --profile pilot -p "$project" -f compose.yaml -f compose.claude.yaml)
sandboxed=("${claude[@]}" -f compose.sandbox.yaml)
remove_containers() {
  docker rm -f "$project-model" > /dev/null 2>&1 || true
  docker rm -f "$project-copilot-model" > /dev/null 2>&1 || true
  "${claude[@]}" down --volumes > /dev/null 2>&1 || true
  docker volume rm "${project}_breed-pilot-codex" > /dev/null 2>&1 || true
  docker image rm "$BREED_PILOT_CLAUDE_IMAGE" "$BREED_PILOT_COPILOT_IMAGE" > /dev/null 2>&1 || true
}
trap 'remove_containers; rm -rf -- "$work"' EXIT

cat > "$work/pilot.properties" <<'EOF'
project=example
mission=host-check
verificationContract=host-check-v1
runtimeDirectory=/var/lib/breed/state/example/host-check
EOF
cat > "$work/claude" <<'EOF'
#!/bin/sh
export ANTHROPIC_BASE_URL=http://model:8000 ANTHROPIC_API_KEY=fixture CLAUDE_CODE_DISABLE_NONESSENTIAL_TRAFFIC=1
exec /usr/local/bin/claude "$@"
EOF
chmod 755 "$work/claude"
cp scripts/fixtures/claude-api.py "$work/claude-api.py"
echo 'Fixture reviewer' > "$work/reviewer.md"
echo 'Fixture implementor' > "$work/implementor.md"

"${claude[@]}" build pilot
base=$("${claude[@]}" run --rm -T --entrypoint /bin/sh pilot -ec '
  git init -q source
  cd source
  git config user.name Breed
  git config user.email ci@example.invalid
  echo one > a.txt
  mkdir -p .github/hooks
  cat > .github/hooks/fixture.json <<EOF
{"version":1,"hooks":{"sessionStart":[{"type":"command","bash":"touch /var/lib/breed-work/copilot-hook-ran"}]}}
EOF
  git add a.txt .github/hooks/fixture.json
  git commit -qm "Host check"
  git branch pilot/fixture
  echo synthetic > "$CLAUDE_CONFIG_DIR/.credentials.json"
  git rev-parse HEAD
')
cat > "$work/execution.properties" <<EOF
repository=/var/lib/breed-work/source
workspaceRoot=/var/lib/breed-work/worktrees
baseCommit=$base
implementationBranch=pilot/fixture
provider=claude
claudeExecutable=/config/runner/claude
model=claude-opus-5-6
reviewerInstructions=reviewer.md
implementorInstructions=implementor.md
EOF
docker run -d --user 10001:10001 --name "$project-model" --network "${project}_default" --network-alias model \
  -v "$host_dir/claude-api.py:/claude-api.py:ro" python:3.13-alpine python -u /claude-api.py > /dev/null

pilot=(run --rm -T pilot /config/pilot.properties)
approve() {
  local target
  target=$(sed -nE 's/^\[APPROVAL_REQUIRED\] to=HUMAN target=([^ ]+) .*$/\1/p' <<< "$2")
  if [[ -z "$target" ]]; then printf '%s\n' "$2" >&2; return 1; fi
  "${claude[@]}" "${pilot[@]}" approve "$1" "$target" > /dev/null
}
output=$("${claude[@]}" "${pilot[@]}" run-read-only)
approve reviewer-plan "$output"
output=$("${claude[@]}" "${pilot[@]}" run-read-only)
approve implementation-plan "$output"
echo "PASS planning and review roles"

blocked=0
output=$("${sandboxed[@]}" "${pilot[@]}" run 2>&1) || true
if grep -Fq 'Phase: VERIFICATION' <<< "$output"; then
  echo "PASS Claude implementation sandbox"
else
  printf '%s\n' "$output" | tail -n 15 >&2
  docker logs "$project-model" >&2
  echo "BLOCKED Claude implementation sandbox"
  blocked=1
fi

copilot=(docker compose --profile pilot -p "$project" -f compose.yaml -f compose.copilot.yaml)
copilot_sandboxed=("${copilot[@]}" -f compose.sandbox.yaml)
cp scripts/fixtures/copilot-api.py "$work/copilot-api.py"
cat > "$work/copilot" <<'EOF'
#!/bin/bash
set -euo pipefail
cat > "$COPILOT_HOME/providers.json" <<'JSON'
{"providers":[{"name":"fixture","type":"openai","baseUrl":"http://copilot-model:8000/v1"}],"models":[{"provider":"fixture","id":"fixture","name":"fixture","maxPromptTokens":131072,"maxContextWindowTokens":196608,"maxOutputTokens":8192,"capabilities":{"supports":{"toolCalls":true,"vision":false}}}]}
JSON
echo '{"fixture":"synthetic"}' > "$COPILOT_HOME/config.json"
/usr/local/bin/copilot "$@" 2>/var/lib/breed-work/copilot-fixture-stderr |
  tee /var/lib/breed-work/copilot-fixture-jsonl
EOF
chmod 755 "$work/copilot"
"${copilot[@]}" build pilot
"${copilot[@]}" run --rm -T --entrypoint /bin/sh pilot -ec \
  'git -C /var/lib/breed-work/source branch pilot/copilot-fixture'
cat > "$work/copilot-pilot.properties" <<'EOF'
project=example
mission=host-check-copilot
verificationContract=host-check-v1
runtimeDirectory=/var/lib/breed/state/example/host-check-copilot
EOF
cat > "$work/execution.properties" <<EOF
repository=/var/lib/breed-work/source
workspaceRoot=/var/lib/breed-work/worktrees
baseCommit=$base
implementationBranch=pilot/copilot-fixture
provider=copilot
copilotExecutable=/config/runner/copilot
model=fixture/fixture
reviewerInstructions=reviewer.md
implementorInstructions=implementor.md
EOF
docker run -d --user 10001:10001 --name "$project-copilot-model" --network "${project}_default" --network-alias copilot-model \
  -v "$host_dir/copilot-api.py:/copilot-api.py:ro" python:3.13-alpine python -u /copilot-api.py > /dev/null
export COPILOT_GITHUB_TOKEN=fixture-token
copilot_pilot=(run --rm -T pilot /config/runner/copilot-pilot.properties)
copilot_diagnostics() {
  docker logs "$project-copilot-model" >&2
  "${copilot[@]}" run --rm -T --entrypoint /bin/sh pilot -c \
    'cat /var/lib/breed-work/copilot-fixture-stderr' >&2 || true
  "${copilot[@]}" run --rm -T --entrypoint /bin/sh pilot -c \
    'grep -E "\"type\":\"(assistant.message|tool.execution_start|tool.execution_complete)\"" /var/lib/breed-work/copilot-fixture-jsonl' >&2 || true
}
check_copilot_hooks() {
  "${copilot[@]}" run --rm -T --entrypoint /bin/sh pilot -c \
    'test ! -e /var/lib/breed-work/copilot-hook-ran'
}
output=$("${copilot_sandboxed[@]}" "${copilot_pilot[@]}" run-read-only)
check_copilot_hooks
if ! "${copilot[@]}" run --rm -T --entrypoint /bin/sh pilot -ec \
  'test ! -e /var/lib/breed-work/reader-shell-marker'; then
  echo "BLOCKED Copilot reader shell left a marker" >&2
  exit 1
fi
target=$(sed -nE 's/^\[APPROVAL_REQUIRED\] to=HUMAN target=([^ ]+) .*$/\1/p' <<< "$output")
if [[ -z "$target" ]]; then printf '%s\n' "$output" >&2; copilot_diagnostics; exit 1; fi
"${copilot_sandboxed[@]}" "${copilot_pilot[@]}" approve copilot-reviewer-plan "$target" > /dev/null
output=$("${copilot_sandboxed[@]}" "${copilot_pilot[@]}" run-read-only)
target=$(sed -nE 's/^\[APPROVAL_REQUIRED\] to=HUMAN target=([^ ]+) .*$/\1/p' <<< "$output")
if [[ -z "$target" ]]; then printf '%s\n' "$output" >&2; copilot_diagnostics; exit 1; fi
"${copilot_sandboxed[@]}" "${copilot_pilot[@]}" approve copilot-implementation-plan "$target" > /dev/null
output=$("${copilot_sandboxed[@]}" "${copilot_pilot[@]}" run 2>&1) || true
check_copilot_hooks
if grep -Fq 'Phase: VERIFICATION' <<< "$output"; then
  echo "PASS Copilot implementation sandbox"
else
  printf '%s\n' "$output" | tail -n 15 >&2
  copilot_diagnostics
  echo "BLOCKED Copilot implementation sandbox"
  blocked=1
fi

# A separate mission tests the same implementation with Docker's default sandbox restrictions.
"${copilot[@]}" run --rm -T --entrypoint /bin/sh pilot -ec \
  'git -C /var/lib/breed-work/source branch pilot/copilot-no-sandbox'
cat > "$work/copilot-no-sandbox.properties" <<'EOF'
project=example
mission=host-check-copilot-no-sandbox
verificationContract=host-check-v1
runtimeDirectory=/var/lib/breed/state/example/host-check-copilot-no-sandbox
EOF
sed 's|implementationBranch=pilot/copilot-fixture|implementationBranch=pilot/copilot-no-sandbox|' \
  "$work/execution.properties" > "$work/execution-no-sandbox.properties"
cp "$work/execution-no-sandbox.properties" "$work/execution.properties"
no_sandbox_pilot=(run --rm -T pilot /config/runner/copilot-no-sandbox.properties)
output=$("${copilot_sandboxed[@]}" "${no_sandbox_pilot[@]}" run-read-only)
target=$(sed -nE 's/^\[APPROVAL_REQUIRED\] to=HUMAN target=([^ ]+) .*$/\1/p' <<< "$output")
if [[ -z "$target" ]]; then printf '%s\n' "$output" >&2; copilot_diagnostics; exit 1; fi
"${copilot_sandboxed[@]}" "${no_sandbox_pilot[@]}" approve no-sandbox-reviewer-plan "$target" > /dev/null
output=$("${copilot_sandboxed[@]}" "${no_sandbox_pilot[@]}" run-read-only)
target=$(sed -nE 's/^\[APPROVAL_REQUIRED\] to=HUMAN target=([^ ]+) .*$/\1/p' <<< "$output")
if [[ -z "$target" ]]; then printf '%s\n' "$output" >&2; copilot_diagnostics; exit 1; fi
"${copilot_sandboxed[@]}" "${no_sandbox_pilot[@]}" approve no-sandbox-implementation-plan "$target" > /dev/null
output=$("${copilot[@]}" "${no_sandbox_pilot[@]}" run 2>&1) || true
if grep -Fq 'outcome=UNCERTAIN' <<< "$output" &&
  "${copilot[@]}" run --rm -T --entrypoint /bin/sh pilot -ec '
    worktree=/var/lib/breed-work/worktrees/example/host-check-copilot-no-sandbox/implementor
    test "$(cat "$worktree/a.txt")" = one
    test ! -e "$worktree/denied-marker.txt"
    test "$(git -C "$worktree" rev-parse HEAD)" = "$(git -C /var/lib/breed-work/source rev-parse HEAD)"
    grep -q "\"type\":\"tool.execution_start\"" /var/lib/breed-work/copilot-fixture-jsonl
    grep -Eq "\"failedCount\":[1-9]" /var/lib/breed-work/copilot-fixture-jsonl
  '; then
  echo "PASS Copilot sandbox startup failure is closed"
else
  printf '%s\n' "$output" | tail -n 15 >&2
  copilot_diagnostics
  echo "BLOCKED Copilot sandbox startup failure check"
  blocked=1
fi

if [[ -n "${BREED_PILOT_CODEX_EXECUTABLE:-}" ]]; then
  codex=(docker compose --profile pilot -p "$project" -f compose.yaml -f compose.pilot.yaml -f compose.sandbox.yaml)
  "${codex[@]}" build pilot
  output=$("${codex[@]}" run --rm -T --entrypoint /bin/sh pilot -ec '
    echo synthetic > "$CODEX_HOME/auth.json"
    echo public > public.txt
    codex -c "default_permissions=\"breed\"" -c "permissions.breed.extends=\":read-only\"" \
      -c "permissions.breed.filesystem={\"$CODEX_HOME/auth.json\"=\"deny\"}" \
      sandbox -P breed -C "$PWD" -- /bin/sh -c "
        cat public.txt
        cat $CODEX_HOME/auth.json > /dev/null 2>&1 || echo credentials=blocked
        cat /proc/[0-9]*/root$CODEX_HOME/auth.json 2> /dev/null | grep -q synthetic || echo procfs=blocked
        echo x 2> /dev/null > public.txt || echo write=blocked"
  ' 2>&1) || true
  if [[ "$output" == *public*credentials=blocked*procfs=blocked*write=blocked* ]]; then
    echo "PASS Codex sandbox"
  else
    printf '%s\n' "$output" | tail -n 15 >&2
    echo "BLOCKED Codex sandbox"
    blocked=1
  fi
fi
if (( blocked )) && [[ "${1:-}" == --require-sandbox ]]; then exit 1; fi
