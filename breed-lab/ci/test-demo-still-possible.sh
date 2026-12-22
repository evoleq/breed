#!/usr/bin/env bash
set -euo pipefail

ci=$(dirname "${BASH_SOURCE[0]}")
# Load the actual matchers without starting the installed IDEA smoke.
source <(sed -n '/^agreement_point() {$/,/^}$/p; /^demo_still_possible() {$/,/^}$/p' "$ci/smoke.sh")

fixture=$(mktemp -d)
trap 'rm -r -- "$fixture"' EXIT

line() {
  local region=$1 id=$2 index=0 word
  shift 2
  for word in "$@"; do
    ((index += 1))
    printf '5\t%s\t1\t1\t%s\t%s\t10\t20\t20\t10\t95\t%s\n' "$region" "$id" "$index" "$word"
  done
}

snapshot() {
  line graph 1 Synthetic demo - "${PHASE:-INITIAL_GATE}" - Revision: "${REVISION:-1}"
  line graph 2 Next responsibility: Human interaction
  line graph 3 Select the human gate to approve
  line inspector 1 Observed proposal
  line "${REGION:-inspector}" 2 "$@"
  line inspector 3 Connection: "${TYPE:-Responsibility}" transfer
  line inspector 4 Approve the initial plan to start implementor planning.
  line inspector 5 Target: "${TARGET:-reviewer-plan}"
}

verify() {
  demo_still_possible "$fixture/panel" "$fixture/action" "$fixture/muted"
}

reject() {
  if verify >/dev/null; then
    printf 'Unexpected acceptance: %s\n' "$1" >&2
    exit 1
  fi
}

line muted-action 1 Approve demo plan > "$fixture/muted"
: > "$fixture/action"
snapshot i: '[Possible' transfer > "$fixture/panel"
[[ $(verify) == '20 25' ]]
for ending in ']' "'" '’'; do
  snapshot '[Possible' "transfer$ending" > "$fixture/panel"
  [[ $(verify) == '20 25' ]]
  line inspector 6 i: '[Possible' transfer >> "$fixture/panel"
  reject "legacy ending $ending alongside OCR variant"
done
snapshot '[Possible' "transfer'" > "$fixture/panel"
line inspector 6 '[Possible' 'transfer’' >> "$fixture/panel"
reject 'mixed legacy apostrophe endings'
snapshot i: '[Possible' transfer > "$fixture/panel"
line inspector 6 i: '[Possible' transfer >> "$fixture/panel"
reject 'duplicate OCR variant'
snapshot '[Possible' 'transfer]' > "$fixture/panel"
line inspector 6 '[Possible' 'transfer]' >> "$fixture/panel"
reject 'duplicate canonical selection'
snapshot x: '[Possible' transfer > "$fixture/panel"
reject 'different OCR prefix'
snapshot '[Possible' transfer > "$fixture/panel"
reject 'missing bracket without the exact prefix'
snapshot Possible transfer > "$fixture/panel"
reject 'unselected row'
REGION=graph snapshot i: '[Possible' transfer > "$fixture/panel"
reject 'wrong region'
TARGET=implementor snapshot i: '[Possible' transfer > "$fixture/panel"
reject 'wrong target'
TYPE=Message snapshot i: '[Possible' transfer > "$fixture/panel"
reject 'wrong connection type'
PHASE=IMPLEMENTOR_PLAN snapshot i: '[Possible' transfer > "$fixture/panel"
reject 'wrong phase'
REVISION=2 snapshot i: '[Possible' transfer > "$fixture/panel"
reject 'wrong revision'
snapshot i: '[Possible' transfer > "$fixture/panel"
line inspector 6 Target: implementor >> "$fixture/panel"
reject 'conflicting target'
snapshot i: '[Possible' transfer > "$fixture/panel"
line action 1 Approve demo plan > "$fixture/action"
reject 'active approval alongside muted approval'
: > "$fixture/action"
line muted-action 2 Approve demo plan >> "$fixture/muted"
reject 'duplicate muted approval'
: > "$fixture/muted"
reject 'missing muted approval'
line muted-action 1 Approve demo plan > "$fixture/muted"
snapshot i: '[Possible' transfer extra > "$fixture/panel"
reject 'extra word in OCR variant'
snapshot i: '[Possible' 'transfer’' > "$fixture/panel"
reject 'legacy closing character on prefixed OCR variant'
snapshot i: '[Possible' transfer | awk -F '\t' '!($2 == "inspector" && $5 == 3)' > "$fixture/panel"
reject 'missing connection corroboration'
snapshot i: '[Possible' transfer | awk -F '\t' '!($2 == "graph" && $5 == 3)' > "$fixture/panel"
reject 'missing human gate instruction'
