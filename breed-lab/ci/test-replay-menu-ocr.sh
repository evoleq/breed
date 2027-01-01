#!/usr/bin/env bash
set -euo pipefail
ci=$(dirname "${BASH_SOURCE[0]}")
# Actual native-menu pixels from the synthetic installed IDE. Build a sparse
# root capture with their measured geometry; no live desktop or pointer needed.
source <(sed -n '/^agreement_point() {$/,/^}$/p; /^demo_region() {$/,/^}$/p; /^replay_capture_menu() {$/,/^}$/p; /^replay_client_geometry() {$/,/^}$/p' "$ci/smoke.sh")
source "$ci/replay-navigation.sh"
fixture=$(mktemp -d)
trap 'rm -rf -- "$fixture"' EXIT
convert -size 1600x1000 canvas:black "$ci/fixtures/native-replay-popup.png"   -geometry +1280+106 -composite "$fixture/root.png"
evidence=$fixture window=42 replay_width=1398 replay_height=935
replay_selector_x=1289 replay_selector_y=52
xdotool() { [[ $* == getactivewindow ]]; printf '42\n'; }
xwininfo() { printf ' Absolute upper-left X: 101\n Absolute upper-left Y: 40\n Width: 1398\n Height: 935\n'; }
import() { [[ $1 == -window && $2 == root && $# == 3 ]]; cp "$fixture/root.png" "$3"; }
replay_capture_menu
[[ $replay_menu_width == 1499 ]]
point=$(replay_menu_target "$replay_words" "$replay_width" "$replay_height" "$replay_selector_x" "$replay_selector_y" "$replay_menu_width")
read -r x y <<< "$point"
# The recognized exact Replay word must yield a point in its actual pixel box.
(( x >= 1250 && x <= 1296 && y >= 103 && y <= 119 ))
printf 'Real native-menu OCR and bounded capture passed: %s\n' "$point"
