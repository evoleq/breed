#!/usr/bin/env bash
set -euo pipefail
ci=$(dirname "${BASH_SOURCE[0]}")
# Same entrypoint exists in the old adapter: old source fails the guarded click
# assertion, never a missing popup-function error.
source <(sed -n '/^replay_click() {$/,/^}$/p; /^replay_client_geometry() {$/,/^}$/p' "$ci/smoke.sh")
fixture=$(mktemp -d)
trap 'rm -rf -- "$fixture"' EXIT
evidence=$fixture window=42 replay_width=1398 replay_height=935
mode=ok
reset() { rm -f "$fixture/last" "$fixture/selected"; : > "$fixture/trace"; }
timeout() { shift; "$@"; }
xwininfo() {
  [[ $mode != geometry-error ]] || return 1
  local origin=101
  [[ $mode != geometry-change || ! -f $fixture/last ]] || origin=102
  printf ' Absolute upper-left X: %s\n Absolute upper-left Y: 40\n Width: 1398\n Height: 935\n' "$origin"
}
replay_click_evidence() { echo evidence >> "$fixture/trace"; }
# Native observation is an explicit capability. The shell model below follows
# independently observed pinned guard first=false/repeated=false/distinct=true;
# it is not itself native IDEA evidence.
replay_popup_sample() {
  echo "sample $2" >> "$fixture/trace"
  [[ $mode != sample-error ]] || return 1
  if [[ -f $fixture/selected ]]; then echo selected; else echo initial; fi
}
xdotool() {
  echo "$*" >> "$fixture/trace"
  case $1 in
    getactivewindow)
      if [[ $mode == focus-loss && -f $fixture/last || $mode == final-focus-loss && -f $fixture/selected ]]; then echo 43; else echo 42; fi ;;
    mousemove)
      [[ $mode != move-error ]] || return 1
      [[ $mode != final-move-error || ! -f $fixture/last ]] || return 1
      local point="${@: -2}" last=''
      [[ ! -f $fixture/last ]] || last=$(cat "$fixture/last")
      if [[ -n $last && $last != "$point" && $mode != coalesced ]]; then touch "$fixture/selected"; fi
      printf '%s\n' "$point" > "$fixture/last" ;;
    getmouselocation)
      [[ $mode != receipt-error ]] || return 1
      [[ $mode != final-receipt-error || ! -f $fixture/selected ]] || return 1
      local x y
      read -r x y < "$fixture/last"
      [[ $mode != wrong-pointer ]] || x=1
      printf 'X=%s\nY=%s\nSCREEN=0\n' "$x" "$y" ;;
    click) [[ -f $fixture/selected ]] || { echo 'guarded target was not selected' >&2; return 1; } ;;
    *) return 1 ;;
  esac
}
reset
replay_click 1216 110 popup 1195 104 42 13 1205 110
[[ $(awk '/^mousemove / {n++} END {print n+0}' "$fixture/trace") == 2 ]]
[[ $(awk '/^click / {n++} END {print n+0}' "$fixture/trace") == 1 ]]
[[ $(cat "$fixture/trace") == *$'sample approach\ngetactivewindow\nmousemove '* ]]
for mode in coalesced move-error receipt-error wrong-pointer focus-loss final-focus-loss final-move-error final-receipt-error geometry-error geometry-change sample-error; do
  reset
  if replay_click 1216 110 popup 1195 104 42 13 1205 110; then echo "accepted $mode" >&2; exit 1; fi
  ! grep -q '^click ' "$fixture/trace"
done
mode=ok
# Repeated point, invalid approach, target outside OCR box/client all fail closed.
for args in '1195 104 42 13 1216 110' '1195 104 42 13 1194 110' '1390 104 42 13 1391 110' '1195 104 2 13 1196 110'; do
  reset
  read -r l t w h ax ay <<< "$args"
  if replay_click 1216 110 popup "$l" "$t" "$w" "$h" "$ax" "$ay"; then exit 1; fi
  ! grep -q '^click ' "$fixture/trace"
done
# True old single-event and repeated-event trajectories cannot pass the model.
reset
xdotool mousemove --sync --screen 0 1317 150
! xdotool click 1
xdotool mousemove --sync --screen 0 1317 150
! xdotool click 1
echo 'Replay popup trajectory checks passed'
