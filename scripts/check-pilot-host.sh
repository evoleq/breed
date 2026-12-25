#!/usr/bin/env bash
# Checks whether this host can run pilot roles in containers. Uses synthetic data, its own volumes
# and a simulated model. Needs no sign-in. Runs the real Claude Code from the image.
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
project=breed-host-check
claude=(docker compose --profile pilot -p "$project" -f compose.yaml -f compose.claude.yaml)
sandboxed=("${claude[@]}" -f compose.sandbox.yaml)
remove_containers() {
  docker rm -f "$project-model" > /dev/null 2>&1 || true
  "${claude[@]}" down --volumes > /dev/null 2>&1 || true
  docker volume rm "${project}_breed-pilot-codex" > /dev/null 2>&1 || true
}
trap 'remove_containers; rm -rf -- "$work"' EXIT
remove_containers # Left over from an interrupted check.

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
  git add a.txt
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
docker run -d --name "$project-model" --network "${project}_default" --network-alias model \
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
