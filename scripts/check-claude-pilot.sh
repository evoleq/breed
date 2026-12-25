#!/usr/bin/env bash
# Runs the reviewer and implementor handoffs in the Claude container. Makes no model call.
set -euo pipefail
cd "$(dirname "$0")/.."
: "${BREED_PILOT_CONFIG:=$PWD/examples/bees-n-drones/build/breed/pilot.properties}"
execution_dir="${BREED_CHECK_DIR:-$(mktemp -d)}"
export BREED_PILOT_CONFIG BREED_PILOT_EXECUTION_DIR="$execution_dir"
chmod 755 "$execution_dir"
install -m 755 scripts/fixtures/claude-cooperation.sh "$execution_dir/claude"
compose=(docker compose --profile pilot -p breed-claude-check -f compose.yaml -f compose.claude.yaml)
trap '"${compose[@]}" down --volumes' EXIT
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
