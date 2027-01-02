#!/usr/bin/env bash
set -euo pipefail
ci=$(dirname "${BASH_SOURCE[0]}")
# Exercise the real polling workflow and matchers with deterministic capture/OCR
# effects. Native image recognition is a separate integration check.
source <(sed -n '/^agreement_point() {$/,/^}$/p; /^has_unique_phase() {$/,/^}$/p; /^recorded_approval_point() {$/,/^}$/p; /^initial_approval_row() {$/,/^}$/p; /^initial_approval_point() {$/,/^}$/p; /^wait_for_lab_panel() {$/,/^}$/p' "$ci/smoke.sh")
evidence=$(mktemp -d)
trap 'rm -rf -- "$evidence"' EXIT
window=42
row() {
  local y=$1 left=$2 word index=0
  shift 2
  for word in "$@"; do
    ((index += 1))
    printf '5\t1\t%s\t1\t1\t%s\t%s\t%s\t48\t9\t95\t%s\n' "$y" "$index" "$left" "$y" "$word"
    ((left += 56))
  done
}
xdotool() { printf '%s\n' "${active_window:-42}"; }
import() { :; }
identify() { printf '1398 935\n'; }
convert() {
  local previous= argument
  printf '1\n' > "$evidence/scale"
  for argument in "$@"; do
    if [[ $previous == -crop ]]; then printf '%s\n' "$argument" > "$evidence/crop"; fi
    if [[ $previous == -resize && $argument == 300% ]]; then printf '3\n' > "$evidence/scale"; fi
    previous=$argument
  done
  if [[ $* == *pixel:p* ]]; then
    printf 'srgb(56,113,225) srgb(56,113,225)\n'
  fi
}
tesseract() {
  local geometry crop_width crop_height
  geometry=$(cat "$evidence/crop")
  crop_width=${geometry%%x*}
  crop_height=${geometry#*x}; crop_height=${crop_height%%+*}
  # OCR boxes are panel-relative, clipped by the actual requested acquisition.
  printf 'level\tpage_num\tblock_num\tpar_num\tline_num\tword_num\tleft\ttop\twidth\theight\tconf\ttext\n'
  awk -F '\t' -v OFS='\t' -v w="$crop_width" -v h="$crop_height" -v scale="$(cat "$evidence/scale")" \
    '$7 >= 0 && $8 >= 0 && $7+$9 <= w && $8+$10 <= h {
      for (i=7; i<=10; i++) $i *= scale
      print
    }' "$evidence/observation.tsv"
}
# One deterministic failed observation exhausts the real retry loop.
sleep() { SECONDS=$((SECONDS + 181)); }
snapshot() {
  row 160 225 Phase: "${observed_phase:-IMPLEMENTOR_PLAN}"
  row 116 225 Approval recorded at revision 2
  row 420 225 History
  row 445 225 MESSAGE: Review the plan
  row 470 225 "${status_label:-STATUS:}" "${status_value:-Approved}"
}
reject() {
  local reason=$1
  if wait_for_lab_panel final-phase implementor_plan >/dev/null 2>&1; then
    echo "ASSERTION FAILED: accepted $reason" >&2; exit 1
  fi
}
snapshot > "$evidence/observation.tsv"
# At 1398x935 the old 699x467 crop loses the status row at y=470.
if ! wait_for_lab_panel final-phase implementor_plan; then
  echo 'ASSERTION FAILED: lower-half History status was not acquired and accepted' >&2
  exit 1
fi
[[ $(cat "$evidence/crop") == '699x935+699+0' ]]
[[ $panel_x == 699 && $panel_click_x == 305 && $panel_click_y == 474 ]]
status_value=Pending snapshot > "$evidence/observation.tsv"; reject 'wrong status'
status_label=MESSAGE: snapshot > "$evidence/observation.tsv"; reject 'message only'
snapshot | awk -F '\t' '$12 != "STATUS:" && $12 != "Approved"' > "$evidence/observation.tsv"; reject 'missing status'
{ snapshot; row 500 225 STATUS: Approved; } > "$evidence/observation.tsv"; reject 'duplicate status'
observed_phase=INITIAL_GATE snapshot > "$evidence/observation.tsv"; reject 'wrong phase'
# A valid initial approval can also move below the former half-height limit.
{
  row 160 225 Phase: INITIAL_GATE
  row 500 225 Approve initial plan
  row 550 225 History
} > "$evidence/observation.tsv"
wait_for_lab_panel initial initial_gate
[[ $panel_click_y == 504 ]]
# Feed an out-of-panel matcher point to test the workflow's final bounds guard.
initial_approval_point() { printf '250 935\n'; }
if wait_for_lab_panel initial initial_gate >/dev/null 2>&1; then
  echo 'ASSERTION FAILED: accepted pointer outside panel height' >&2; exit 1
fi
initial_approval_point() { printf '699 504\n'; }
if wait_for_lab_panel initial initial_gate >/dev/null 2>&1; then
  echo 'ASSERTION FAILED: accepted pointer outside panel width' >&2; exit 1
fi
active_window=99
if wait_for_lab_panel initial initial_gate >/dev/null 2>&1; then
  echo 'ASSERTION FAILED: accepted inactive project window' >&2; exit 1
fi
echo 'Panel acquisition, lower-half matchers and coordinate guards passed (effect stubs)'
