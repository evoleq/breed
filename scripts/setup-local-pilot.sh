#!/usr/bin/env bash
set -euo pipefail

if [[ $# != 1 || "$1" != /* || ! -x "$1" ]]; then
  echo "Usage: setup-local-pilot.sh /absolute/path/to/codex" >&2
  exit 2
fi
codex_binary="$1"
source_root="$(git rev-parse --show-toplevel)"
base_commit="$(git -C "$source_root" rev-parse HEAD)"
if [[ ! -f "$source_root/pilot/build.gradle.kts" ]]; then
  echo "This Breed checkout does not contain the pilot module. Use feature/cooperation-kernel." >&2
  exit 2
fi
for key in "$source_root" "$codex_binary" "${XDG_DATA_HOME:-$HOME/.local/share}"; do
  if [[ "$key" == *$'\n'* || "$key" == *\\* ]]; then
    echo "The pilot paths must not contain newlines or backslashes." >&2
    exit 2
  fi
done

umask 077
state_dir="${XDG_DATA_HOME:-$HOME/.local/share}/breed-local-pilot"
mkdir -p "$state_dir"
state_dir="$(cd "$state_dir" && pwd -P)"
if [[ "$state_dir" == "$source_root" || "$state_dir" == "$source_root/"* ]]; then
  echo "Choose an XDG_DATA_HOME outside the Breed checkout." >&2
  exit 2
fi
config="$state_dir/pilot.properties"
dist="$state_dir/versions/$base_commit/pilot"
branch=pilot/breed-local-01

if [[ -f "$config" ]]; then
  old_commit=$(awk '/^baseCommit=/ {sub(/^baseCommit=/,""); print; exit}' "$config")
  old_source=$(awk '/^repository=/ {sub(/^repository=/,""); print; exit}' "$config")
  old_codex=$(awk '/^codexExecutable=/ {sub(/^codexExecutable=/,""); print; exit}' "$config")
  if [[ "$old_commit" != "$base_commit" || "$old_source" != "$source_root" || "$old_codex" != "$codex_binary" ]]; then
    echo "An existing pilot configuration refers to a different baseline, checkout or Codex binary." >&2
    echo "Configuration: $config" >&2
    exit 2
  fi
fi

if [[ ! -x "$dist/bin/pilot" ]]; then
  if ! git -C "$source_root" diff --quiet HEAD --; then
    echo "The tracked Breed files differ from HEAD. Build the pilot from a clean checkout." >&2
    exit 2
  fi
  if [[ ! -f "$source_root/gradlew" ]] && ! command -v gradle >/dev/null 2>&1; then
    echo "Gradle 8.14.3 or a compatible version is required to build the pilot." >&2
    exit 2
  fi
  (
    cd "$source_root"
    export GRADLE_USER_HOME="$state_dir/gradle"
    if [[ -f gradlew ]]; then
      bash ./gradlew --no-daemon :pilot:installDist
    else
      gradle --no-daemon :pilot:installDist
    fi
  )
  mkdir -p "$(dirname "$dist")"
  staging="$(mktemp -d "$state_dir/dist.XXXXXXXX")"
  trap 'rm -rf -- "$staging"' EXIT
  cp -R "$source_root/pilot/build/install/pilot" "$staging/pilot"
  test -x "$staging/pilot/bin/pilot"
  mv -T -- "$staging/pilot" "$dist"
fi

if [[ ! -e "$config" ]]; then
  if git -C "$source_root" show-ref --verify --quiet "refs/heads/$branch"; then
    if [[ "$(git -C "$source_root" rev-parse "refs/heads/$branch")" != "$base_commit" ]]; then
      echo "The pilot branch already exists at a different commit." >&2
      exit 2
    fi
  else
    git -C "$source_root" branch "$branch" "$base_commit"
  fi
  if [[ ! -e "$state_dir/implementor.md" ]]; then
    cat > "$state_dir/implementor.md" <<'PROMPT'
Read and apply the mandatory Breed CSA policy in docs/csa-policy.md for planning, implementation and independent review. Follow the evidence and human decision rules for your role.
Carry forward approved decisions. Map existing code and tests to the smallest required changes. Justify replacements and preserve behavior. Follow docs/operator-shift.md if control changes.
Develop a read-only managed worktree inventory for the local Breed pilot. Keep the scope inside Breed. Prepare the implementation plan, apply approved changes on the mission branch, and present representative source selections from the candidate commit. Preserve existing workspace contents.
PROMPT
  fi
  if [[ ! -e "$state_dir/reviewer.md" ]]; then
    cat > "$state_dir/reviewer.md" <<'PROMPT'
Read and apply the mandatory Breed CSA policy in docs/csa-policy.md for planning, implementation and independent review. Follow the evidence and human decision rules for your role.
Independently verify inherited decisions and existing code before proposing changes. Challenge duplication and reopened decisions without new evidence. Follow docs/operator-shift.md if control changes.
Prepare an independent review plan for a read-only managed worktree inventory for the local Breed pilot. After the approved work is verified, inspect the candidate commit and its actual verification receipt. Present source selections that show the workflow, contracts, boundaries, tests and remaining tradeoffs.
PROMPT
  fi
  config_tmp="$(mktemp "$state_dir/pilot.properties.XXXXXXXX")"
  {
    printf '%s\n' 'project=breed' 'mission=breed-local-01'
    printf 'repository=%s\nworkspaceRoot=workspaces\nruntimeDirectory=runtime/breed-local-01\n' "$source_root"
    printf 'implementationBranch=%s\nbaseCommit=%s\n' "$branch" "$base_commit"
    printf 'codexExecutable=%s\n' "$codex_binary"
    printf '%s\n' 'model=gpt-6.2-sol' 'verificationContract=breed-local-v1'
    printf '%s\n' 'implementorInstructions=implementor.md' 'reviewerInstructions=reviewer.md'
  } > "$config_tmp"
  mv -- "$config_tmp" "$config"
fi

printf 'Pilot configuration: %s\n' "$config"
printf 'Pilot entry point: %s\n' "$dist/bin/pilot"
"$dist/bin/pilot" "$config" status
