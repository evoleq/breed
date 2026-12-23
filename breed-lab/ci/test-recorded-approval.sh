#!/usr/bin/env bash
set -euo pipefail

ci=$(dirname "${BASH_SOURCE[0]}")
# Exercise the smoke matchers without launching IDEA.
source <(sed -n '/^agreement_point() {$/,/^}$/p; /^recorded_approval_point() {$/,/^}$/p' "$ci/smoke.sh")

row() {
  local y=$1 left=$2 word index=0
  shift 2
  for word in "$@"; do
    ((index += 1))
    printf '5\t1\t%s\t1\t1\t%s\t%s\t%s\t48\t9\t95\t%s\n' "$y" "$index" "$left" "$y" "$word"
    ((left += 56))
  done
}

snapshot() {
  row 116 309 Approval recorded at revision "${revision:-2}"
  case ${heading:-History} in
    'H story') row "$((top - 48))" 225 H story ;;
    *) row "$((top - 48))" 225 "${heading:-History}" ;;
  esac
  row "$((top - 24))" 225 MESSAGE: Review the plan
  row "$top" "${column:-225}" "$@"
}

fixture=$(mktemp)
trap 'rm -f -- "$fixture"' EXIT

verify() {
  cat > "$fixture"
  recorded_approval_point "$fixture"
}

reject() {
  local reason=$1
  if verify >/dev/null; then
    echo "Unexpected acceptance: $reason" >&2
    exit 1
  fi
}

# Both CI layouts split History and read the second T in STATUS as I.
for top in 312 288; do
  [[ $(heading='H story' snapshot STAIUS: Approved | verify) == "305 $((top + 4))" ]]
done
top=205
[[ $(snapshot STATUS: Approved | verify) == '305 209' ]]
snapshot STATUS: | reject 'missing value'
snapshot STATUS: Pending | reject 'wrong status'
snapshot MESSAGE: Approved | reject 'message only'
snapshot MESSAGE: STATUS: Approved | reject 'quoted status'
snapshot STATUS: Approved Approved | reject 'repeated value'
snapshot STATUS: Approved later | reject 'extended value'
heading=Overview snapshot STATUS: Approved | reject 'missing heading'
column=325 snapshot STATUS: Approved | reject 'another column'
revision=3 snapshot STATUS: Approved | reject 'wrong receipt'
{ snapshot STATUS: Approved; row 229 225 STATUS: Approved; } | reject 'duplicate status'
{ snapshot STATUS: Pending; row 229 225 STATUS: Approved; } | reject 'conflicting statuses'
{ snapshot STATUS: Approved; row 229 225 History; } | reject 'duplicate heading'
{ snapshot STATUS: Approved; row 229 225 Approval recorded at revision 2; } | reject 'duplicate receipt'
{ row 100 225 STATUS: Approved; snapshot MESSAGE: Pending; } | reject 'outside history'
echo 'History approval checks passed'
