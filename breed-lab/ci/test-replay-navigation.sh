#!/usr/bin/env bash
set -euo pipefail
ci=$(dirname "${BASH_SOURCE[0]}")
# Exercise maintained production boundaries without executing IDEA.
source <(sed -n '/^agreement_point() {$/,/^}$/p; /^replay_click() {$/,/^}$/p; /^replay_capture_menu() {$/,/^}$/p; /^replay_client_geometry() {$/,/^}$/p' "$ci/smoke.sh")
source "$ci/replay-navigation.sh"
fixture=$(mktemp -d)
trap 'rm -rf -- "$fixture"' EXIT
row() {
  local region=$1 id=$2 x=$3 y=$4 word index=0
  shift 4
  for word in "$@"; do
    ((index += 1))
    printf '5\t%s\t%s\t1\t1\t%s\t%s\t%s\t40\t10\t95\t%s\n' "$region" "$id" "$index" "$x" "$y" "$word"
    ((x += 45))
  done
}
# Supersedes the incorrect all-four-items assumption: visible tabs stay in header.
menu() {
  row replay-menu 3 1194 82 Demo Preview '(read' 'only)'
  row replay-menu 4 1195 104 "${1:-Replay}"
}
cp "$ci/fixtures/replay-overflow-header.tsv" "$fixture/header"
menu > "$fixture/menu"
[[ $(replay_header_target "$fixture/header" 1400 900) == 'selector 1289 52' ]]
[[ $(replay_menu_target "$fixture/menu" 1400 900 1289 52) == '1215 109' ]]
reject() {
  local reason=$1
  shift
  if "$@" > /dev/null; then
    echo "Unexpected acceptance: $reason" >&2
    exit 1
  fi
}
# Exact labels, region, uniqueness and bounds are authority, never fixture IDs.
row header 8 1180 48 Replay >> "$fixture/header"
[[ $(replay_header_target "$fixture/header" 1400 900) == 'visible 1200 53' ]]
row header 9 1230 48 Replay >> "$fixture/header"
reject 'duplicate visible Replay' replay_header_target "$fixture/header" 1400 900
cp "$ci/fixtures/replay-overflow-header.tsv" "$fixture/header"
awk -F '\t' '$12 != "v"' "$fixture/header" > "$fixture/missing"
reject 'missing selector' replay_header_target "$fixture/missing" 1400 900
row header 10 1320 48 v >> "$fixture/header"
reject 'duplicate selector' replay_header_target "$fixture/header" 1400 900
cp "$fixture/missing" "$fixture/header"
row header 10 1100 48 v >> "$fixture/header"
reject 'selector outside right edge' replay_header_target "$fixture/header" 1400 900
cp "$ci/fixtures/replay-overflow-header.tsv" "$fixture/header"
sed 's/header/editor/g' "$fixture/header" > "$fixture/wrong"
reject 'wrong header region' replay_header_target "$fixture/wrong" 1400 900
reject 'invalid dimensions' replay_header_target "$fixture/header" invalid 900
reject 'wrong geometry' replay_header_target "$fixture/header" 2000 900
for label in Replays 'Replay history'; do
  menu "$label" > "$fixture/bad-menu"
  reject 'wrong target' replay_menu_target "$fixture/bad-menu" 1400 900 1289 52
done
for label in Replay; do
  menu > "$fixture/bad-menu"
  row replay-menu 9 1195 130 "$label" >> "$fixture/bad-menu"
  reject 'duplicate menu label' replay_menu_target "$fixture/bad-menu" 1400 900 1289 52
done
for excluded in Preview '(read' 'only)' Replay; do
  awk -F '\t' -v word="$excluded" '$12 != word' "$fixture/menu" > "$fixture/bad-menu"
  reject 'missing menu context/item' replay_menu_target "$fixture/bad-menu" 1400 900 1289 52
done
sed 's/replay-menu/editor/g' "$fixture/menu" > "$fixture/bad-menu"
reject 'editor text' replay_menu_target "$fixture/bad-menu" 1400 900 1289 52
for spec in '1195 20' '1195 500' '10 104' '-10 104' '1390 104'; do
  menu Wrong > "$fixture/bad-menu"
  read -r x y <<< "$spec"
  row replay-menu 9 "$x" "$y" Replay >> "$fixture/bad-menu"
  reject 'out of menu/client bounds' replay_menu_target "$fixture/bad-menu" 1400 900 1289 52
done
reject 'invalid selector coordinates' replay_menu_target "$fixture/menu" 1400 900 -1 52

# Native observation: only hidden entries; full-frame OCR joined the first
# popup row to underlying content. Preserve its block grouping and word boxes.
[[ $(replay_menu_target "$ci/fixtures/replay-hidden-menu.tsv" 1400 900 1288 32) == '1215 90' ]]
# The same pixels in the client frame have a different origin, not a y fudge.
awk -F '\t' -v OFS='\t' '{$8 += 20; print}' "$ci/fixtures/replay-hidden-menu.tsv" > "$fixture/client-menu"
[[ $(replay_menu_target "$fixture/client-menu" 1400 900 1288 52) == '1215 110' ]]
reject 'mixed capture and selector frames' replay_menu_target "$ci/fixtures/replay-hidden-menu.tsv" 1400 900 1288 52
# Real click adapter: reject focus loss/invalid coordinates before any input.
window=42 replay_width=1400 replay_height=900 active=42
xdotool() {
  if [[ $1 == getactivewindow ]]; then printf '%s\n' "$active"
  else printf '%s\n' "$*" >> "$fixture/input"; fi
}
: > "$fixture/input"
replay_click 1215 109
[[ $(cat "$fixture/input") == 'mousemove --window 42 1215 109 click 1' ]]
: > "$fixture/input"
active=43
reject 'inactive window' replay_click 1215 109
active=42
reject 'negative click' replay_click -1 160
reject 'outside client click' replay_click 1400 160
[[ ! -s $fixture/input ]]

# Real root-capture adapter: geometry translates the root crop, while the
# OCR and eventual click remain client-relative (no desktop origin added twice).
evidence=$fixture
xdotool() {
  case "$1" in
    getactivewindow) printf '%s\n' "$active" ;;
    getwindowgeometry) return 1 ;; # Decorated origin must never be used.
    *) return 1 ;;
  esac
}
xwininfo() {
  printf '  Absolute upper-left X:  120\n  Absolute upper-left Y:  100\n  Width: 1400\n  Height: 900\n'
}
import() { echo "import $*" >> "$fixture/capture"; }
convert() { echo "convert $*" >> "$fixture/capture"; }
identify() { printf '1400 900'; }
demo_region() {
  echo "region $*" >> "$fixture/capture"
  menu
}
: > "$fixture/capture"
replay_selector_x=1289 replay_selector_y=52
replay_capture_menu
[[ $(cat "$fixture/capture") == "import -window root $fixture/replay-menu-root.png
convert $fixture/replay-menu-root.png -crop 1400x900+120+100 +repage $fixture/replay-menu.png
region replay-menu replay-menu 1179 66 221 86 6" ]]
[[ $(replay_menu_target "$replay_words" 1400 900 1289 52) == '1215 109' ]]
: > "$fixture/capture"
active=43
reject 'focus loss before root capture' replay_capture_menu
[[ ! -s $fixture/capture ]]
active=42
identify() { printf '1390 900'; }
reject 'root crop clipped by desktop edge' replay_capture_menu
identify() { printf '1400 900'; }
xwininfo() { printf '  Absolute upper-left X: 120\n  Absolute upper-left Y: 100\n  Width: 1390\n  Height: 900\n'; }
: > "$fixture/capture"
reject 'client geometry differs from captured window' replay_capture_menu
[[ ! -s $fixture/capture ]]

# Explicit capture/click capabilities drive the actual navigation workflow.
replay_capture_header() {
  echo header >> "$fixture/trace"
  replay_words="$fixture/header" replay_width=1400 replay_height=900
}
replay_capture_menu() {
  echo menu >> "$fixture/trace"
  replay_words="$fixture/current-menu"
}
replay_click() { echo "click $1 $2" >> "$fixture/trace"; }
replay_poll_pause() { echo poll >> "$fixture/trace"; }
scenario() { : > "$fixture/trace"; navigate_replay; }
cp "$ci/fixtures/replay-overflow-header.tsv" "$fixture/header"
row header 8 1180 48 Replay >> "$fixture/header"
scenario
[[ $(cat "$fixture/trace") == $'header\nclick 1200 53' ]]
cp "$ci/fixtures/replay-overflow-header.tsv" "$fixture/header"
cp "$fixture/menu" "$fixture/current-menu"
scenario
[[ $(cat "$fixture/trace") == $'header\nclick 1289 52\nmenu\nclick 1215 109' ]]
# A delayed popup is observed again, never toggled open/shut on each poll.
replay_capture_menu() {
  echo menu >> "$fixture/trace"
  if [[ $(cat "$fixture/trace") == *poll* ]]; then replay_words="$fixture/menu"
  else replay_words="$fixture/empty"; fi
}
: > "$fixture/empty"
scenario
[[ $(cat "$fixture/trace") == $'header\nclick 1289 52\nmenu\npoll\nmenu\nclick 1215 109' ]]
replay_capture_menu() { echo menu >> "$fixture/trace"; replay_words="$fixture/empty"; }
reject 'unrecognized menu times out closed' scenario
[[ $(awk '/^click / {n++} END {print n+0}' "$fixture/trace") == 1 ]]
[[ $(awk '/^menu$/ {n++} END {print n+0}' "$fixture/trace") == 10 ]]
# Elapsed-time bound is independent of the sample bound; still one open.
replay_poll_pause() { echo poll >> "$fixture/trace"; SECONDS=$((SECONDS + 31)); }
reject 'deadline expires without selecting' scenario
[[ $(awk '/^menu$/ {n++} END {print n+0}' "$fixture/trace") == 1 ]]
[[ $(awk '/^click / {n++} END {print n+0}' "$fixture/trace") == 1 ]]
cp "$fixture/missing" "$fixture/header"
reject 'no selector means no click' scenario
[[ $(cat "$fixture/trace") == header ]]
replay_capture_header() { return 1; }
reject 'capture/focus failure' scenario
[[ ! -s $fixture/trace ]]
echo 'Replay navigation checks passed'
