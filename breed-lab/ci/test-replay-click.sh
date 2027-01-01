#!/usr/bin/env bash
set -euo pipefail
ci=$(dirname "${BASH_SOURCE[0]}")
# Extract the real maintained effect adapter; baseline has the same entry point.
source <(sed -n '/^replay_click() {$/,/^}$/p; /^replay_client_geometry() {$/,/^}$/p; /^replay_click_evidence() {$/,/^}$/p' "$ci/smoke.sh")
fixture=$(mktemp -d)
trap 'rm -rf -- "$fixture"' EXIT
evidence=$fixture window=42 replay_width=1398 replay_height=935
active=42 pointer_x=1317 pointer_y=150 mode=ok
# Explicit command boundary: execute the function stub, never a desktop tool.
timeout() { shift; "$@"; }
xwininfo() {
  if [[ $mode == geometry-change && -f $fixture/moved ]]; then
    printf '  Absolute upper-left X: 102\n  Absolute upper-left Y: 40\n  Width: 1398\n  Height: 935\n'
    return
  fi
  [[ $mode != geometry-error ]] || return 1
  printf '  Absolute upper-left X: 101\n  Absolute upper-left Y: 40\n  Width: 1398\n  Height: 935\n'
}
# Keep diagnostics out of the input trace; no popup ownership restriction.
replay_click_evidence() { echo evidence >> "$fixture/trace"; }
xdotool() {
  echo "$*" >> "$fixture/trace"
  case "$1" in
    getactivewindow)
      if [[ $mode == focus-loss && -f $fixture/moved ]]; then echo 43
      else echo "$active"; fi ;;
    mousemove)
      [[ $mode != move-error ]] || return 1
      touch "$fixture/moved" ;;
    getmouselocation)
      [[ $mode != observe-error ]] || return 1
      if [[ $mode == malformed ]]; then echo 'X=bad'; return; fi
      [[ $mode != wrong-screen ]] || { printf 'X=1317\nY=150\nSCREEN=1\n'; return; }
      printf 'X=%s\nY=%s\nSCREEN=0\nWINDOW=99\n' "$pointer_x" "$pointer_y" ;;
    click) [[ $mode != click-error ]] ;;
    *) return 1 ;;
  esac
}
reset_trace() { : > "$fixture/trace"; rm -f "$fixture/moved"; }
reject() { if replay_click "$@"; then echo 'Unexpected click acceptance' >&2; exit 1; fi; }
# FIRST behavioral assertion also runs on old production: its combined relative
# move/click returns 0, but lacks screen conversion and pre-click observation.
reset_trace
replay_click 1216 110
expected=$'getactivewindow\nmousemove --sync --screen 0 1317 150\ngetmouselocation --shell\ngetactivewindow\nclick 1\nevidence'
[[ $(cat "$fixture/trace") == "$expected" ]] || {
  echo 'Missing verified root movement / pointer observation before native click' >&2; exit 1;
}
for mode in move-error observe-error malformed wrong-screen focus-loss geometry-change geometry-error; do
  reset_trace
  reject 1216 110
  ! grep -q '^click ' "$fixture/trace"
done
mode=ok pointer_x=1316
reset_trace
reject 1216 110
! grep -q '^click ' "$fixture/trace"
pointer_x=1317 active=43
reset_trace
reject 1216 110
! grep -Eq '^(mousemove|click) ' "$fixture/trace"
active=42
for point in '-1 110' '1398 110' '1216 935' 'bad 110'; do
  reset_trace
  read -r x y <<< "$point"
  reject "$x" "$y"
  ! grep -Eq '^(mousemove|click) ' "$fixture/trace"
done
# A failed native click remains failure and still records post-attempt evidence.
mode=click-error
reset_trace
reject 1216 110
[[ $(tail -n 2 "$fixture/trace") == $'click 1\nevidence' ]]
mode=ok
# Geometry/tool failure also aborts before input.
xwininfo() { return 1; }
reset_trace
reject 1216 110
! grep -Eq '^(mousemove|click) ' "$fixture/trace"
echo 'Replay click adapter checks passed'
