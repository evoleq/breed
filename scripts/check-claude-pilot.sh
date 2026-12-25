#!/usr/bin/env bash
# Checks a host for the Claude pilot container: role handoffs and the implementation sandbox.
# Uses synthetic data and its own volumes. Makes no model call and needs no sign-in.
set -euo pipefail
cd "$(dirname "$0")/.."
execution_dir=$(mktemp -d)
host_dir="$execution_dir"
if command -v cygpath > /dev/null; then
  # Git Bash: Docker needs Windows paths, container paths must stay as written.
  host_dir=$(cygpath -m "$execution_dir")
  export MSYS_NO_PATHCONV=1
fi
export BREED_PILOT_CONFIG="$host_dir/pilot.properties" BREED_PILOT_EXECUTION_DIR="$host_dir"
cat > "$execution_dir/pilot.properties" <<'EOF'
project=breed-gradle-example
mission=gradle-mcp-01
verificationContract=gradle-example-v1
runtimeDirectory=/var/lib/breed/state/breed-gradle-example/gradle-mcp-01
EOF
chmod 755 "$execution_dir"
install -m 755 scripts/fixtures/claude-cooperation.sh "$execution_dir/claude"
compose=(docker compose --profile pilot -p breed-claude-check -f compose.yaml -f compose.claude.yaml)
trap '"${compose[@]}" down --volumes; rm -rf -- "$execution_dir"' EXIT
"${compose[@]}" build pilot
"${compose[@]}" run --rm -T --entrypoint claude pilot --version
base=$("${compose[@]}" run --rm -T --entrypoint /bin/sh pilot -ec '
  test -w "$CLAUDE_CONFIG_DIR"
  git init -q source
  git -C source -c user.name=Breed -c user.email=ci@example.invalid \
    commit -q --allow-empty -m "Compose fixture"
  git -C source branch pilot/fixture
  git -C source rev-parse HEAD
')
cat > "$execution_dir/execution.properties" <<EOF
repository=/var/lib/breed-work/source
workspaceRoot=/var/lib/breed-work/worktrees
baseCommit=$base
implementationBranch=pilot/fixture
provider=claude
claudeExecutable=/config/runner/claude
model=fixture
reviewerInstructions=reviewer.md
implementorInstructions=implementor.md
EOF
printf 'Fixture reviewer\n' > "$execution_dir/reviewer.md"
printf 'Fixture implementor\n' > "$execution_dir/implementor.md"
pilot=("${compose[@]}" run --rm -T pilot /config/pilot.properties)
output=$("${pilot[@]}" run-read-only)
target=$(sed -nE 's/^\[APPROVAL_REQUIRED\] to=HUMAN target=([^ ]+) .*$/\1/p' <<< "$output")
if [[ -z "$target" ]]; then printf '%s\n' "$output" >&2; exit 1; fi
"${pilot[@]}" approve reviewer-plan "$target" > /dev/null
output=$("${pilot[@]}" run-read-only)
printf '%s\n' "$output"
grep -Fq 'Revision: 4 | Phase: QUESTION' <<< "$output"
grep -Fq 'provider=Anthropic model=fixture' <<< "$output"
echo "PASS Claude container handoffs"
if "${compose[@]}" run --rm -T --entrypoint bwrap pilot \
  --unshare-all --die-with-parent --ro-bind / / --proc /proc --dev /dev true; then
  echo "PASS implementation sandbox starts"
else
  echo "BLOCKED implementation sandbox: use this host for run-read-only only" >&2
  if [[ "${1:-}" == --require-sandbox ]]; then exit 1; fi
fi
