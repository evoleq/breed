#!/usr/bin/env bash
set -euo pipefail

ide=$(realpath "$1")
delivery=$(realpath "$2")
evidence=$(realpath -m breed-lab/build/smoke-evidence)
mkdir -p "$evidence"
sandbox=$(mktemp -d)
pid=
cleanup() {
  xwininfo -root -tree > "$evidence/windows.log" 2>&1 || true
  import -window root "$evidence/desktop.png" 2>/dev/null || true
  if [[ -n $pid ]]; then kill "$pid" 2>/dev/null || true; fi
  if [[ -f $sandbox/log/idea.log ]]; then cp "$sandbox/log/idea.log" "$evidence/"; fi
}
trap cleanup EXIT
mkdir -p "$sandbox"/{config,plugins,project}
mkdir -p "$sandbox/project/.idea"
printf 'Breed Lab smoke project\n' > "$sandbox/project/lab-smoke-fixture.txt"
(cd "$delivery" && sha256sum -c SHA256SUMS)
unzip -q "$delivery"/*.zip -d "$sandbox/plugins"
cat > "$sandbox/idea.properties" <<PROPERTIES
idea.config.path=$sandbox/config
idea.system.path=$sandbox/system
idea.plugins.path=$sandbox/plugins
idea.log.path=$sandbox/log
idea.initially.ask.config=never
ide.show.tips.on.startup.default.value=false
PROPERTIES
cat "$ide/bin/idea64.vmoptions" > "$sandbox/idea.vmoptions"
printf '%s\n' '-Djb.consents.confirmation.enabled=false' '-Dide.no.platform.update=true' >> "$sandbox/idea.vmoptions"
IDEA_PROPERTIES="$sandbox/idea.properties" IDEA_VM_OPTIONS="$sandbox/idea.vmoptions" \
  "$ide/bin/idea.sh" "$sandbox/project" "$sandbox/project/lab-smoke-fixture.txt" > "$evidence/launcher.log" 2>&1 &
pid=$!

wait_for() {
  local name=$1 pattern=$2 deadline=$((SECONDS + 180))
  until (( SECONDS >= deadline )); do
    import -window root "$evidence/$name.png"
    tesseract "$evidence/$name.png" stdout --psm 11 tsv 2>/dev/null > "$evidence/$name.tsv"
    if awk -F '\t' 'NF == 12 {print $12}' "$evidence/$name.tsv" | paste -sd ' ' | grep -Ei "$pattern"; then
      return
    fi
    sleep 2
  done
  echo "Timed out waiting for $pattern; see $evidence/$name.png" >&2
  return 1
}

# IDEA's title can start with the open file or project, depending on UI settings.
deadline=$((SECONDS + 180))
window=
until (( SECONDS >= deadline )); do
  if ! kill -0 "$pid" 2>/dev/null; then
    echo "IDE exited before opening the smoke project" >&2
    exit 1
  fi
  windows=$(xdotool search --onlyvisible --name 'lab-smoke-fixture\.txt|(^|[^[:alnum:]])project([^[:alnum:]]|$)' || true)
  if [[ -n $windows ]]; then
    window=${windows%%$'\n'*}
    break
  fi
  sleep 2
done
if [[ -z $window ]]; then
  echo "Timed out waiting for the smoke project. See windows.log and desktop.png." >&2
  exit 1
fi
timeout 15 xdotool windowactivate --sync "$window"
xdotool key ctrl+shift+a
xdotool type 'Breed Lab'
wait_for action 'Breed Lab|BreedLab'
xdotool key Return
wait_for initial 'Phase: INITIAL[_ ]GATE'
wait_for approval 'Approve initial plan'
read -r x y < <(awk -F '\t' 'tolower($12) == "approve" {print $7 + int($9/2), $8 + int($10/2); exit}' "$evidence/approval.tsv")
xdotool mousemove "$x" "$y" click 1
wait_for final-phase 'Phase: IMPLEMENTOR[_ ]PLAN'
wait_for journal 'Plan approved'
