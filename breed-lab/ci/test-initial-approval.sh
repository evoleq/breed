#!/usr/bin/env bash
set -euo pipefail
ci=$(dirname "${BASH_SOURCE[0]}")
source <(sed -n '/^initial_approval_row() {$/,/^}$/p; /^initial_approval_point() {$/,/^}$/p' "$ci/smoke.sh")
fixture=$(mktemp -d)
trap 'rm -rf -- "$fixture"' EXIT
# Synthetic enabled button with the observed current word boxes, Graph above.
convert -size 699x467 canvas:black -fill 'srgb(56,113,225)' -draw 'rectangle 224,285 369,308' "$fixture/current.png"
if ! point=$(initial_approval_point "$ci/fixtures/initial-approval.tsv" "$fixture/current.png" 0); then
  echo 'ASSERTION FAILED: production recognition rejects current enabled approval below Graph' >&2
  exit 1
fi
[[ $point == '263 298' ]]
# Same production entrypoint characterizes legacy placement and arbitrary moves.
for top in 260 360; do
  delta=$((top - 292))
  awk -F '\t' -v OFS='\t' -v d="$delta" '{$8 += d; print}' "$ci/fixtures/initial-approval.tsv" > "$fixture/shift.tsv"
  convert -size 699x467 canvas:black -fill 'srgb(56,113,225)' -draw "rectangle 224,$((top-7)) 369,$((top+16))" "$fixture/shift.png"
  [[ $(initial_approval_point "$fixture/shift.tsv" "$fixture/shift.png") == "263 $((top+6))" ]]
done
reject() {
  local reason=$1 image=${2:-$fixture/current.png}
  cat > "$fixture/reject.tsv"
  if initial_approval_point "$fixture/reject.tsv" "$image" >/dev/null; then
    echo "ASSERTION FAILED: accepted $reason" >&2
    exit 1
  fi
}
words="$ci/fixtures/initial-approval.tsv"
awk -F '\t' '$12 != "Approve"' "$words" | reject 'missing approval'
awk -F '\t' '$12 != "plan"' "$words" | reject 'missing plan'
awk -F '\t' '$12 != "i"' "$words" | reject 'missing initial'
sed 's/plan$/Graph/' "$words" | reject 'wrong action'
sed 's/i$/later/' "$words" | reject 'wrong middle word'
{ cat "$words"; awk -F '\t' '$12 == "Approve"' "$words"; } | reject 'duplicated approval'
{ cat "$words"; awk -F '\t' '$12 == "plan"' "$words"; } | reject 'duplicated row word'
{ cat "$words"; printf '5\t1\t30\t1\t1\t1\t200\t292\t30\t13\t95\tMESSAGE:\n'; } | reject 'quoted row'
awk -F '\t' -v OFS='\t' '{$8=($12=="H" || $12=="story") ? 280 : $8; print}' "$words" | reject 'history action'
convert -size 699x467 canvas:black "$fixture/disabled.png"
cat "$words" | reject 'disabled button' "$fixture/disabled.png"
# An unrelated blue Graph or old fixed pixel cannot authorize this label.
convert -size 699x467 canvas:black -fill 'srgb(56,113,225)' -draw 'rectangle 224,253 369,276' "$fixture/graph.png"
cat "$words" | reject 'Graph color only' "$fixture/graph.png"
# Complete normal OCR is accepted too; the artifact is not a general wildcard.
awk -F '\t' -v OFS='\t' '$12=="i" {$12="initial"; $9=30} {print}' "$words" > "$fixture/full.tsv"
[[ $(initial_approval_point "$fixture/full.tsv" "$fixture/current.png") == '263 298' ]]
# Reject a second full approval, even with separate TSV line/block identities.
{ cat "$words"; awk -F '\t' -v OFS='\t' '$12=="Approve" || $12=="i" || $12=="plan" {$3+=30; $8+=16; print}' "$words"; } | reject 'multiple approval rows'
# The partial-word exception is pinned to evidence, including width and spacing.
awk -F '\t' -v OFS='\t' '$12=="i" {$9=8} {print}' "$words" | reject 'unrecognized partial initial'
# The screenshot is client-relative while OCR is panel-relative.
convert -size 1398x467 canvas:black "$fixture/current.png" -geometry +699+0 -composite "$fixture/client.png"
[[ $(initial_approval_point "$words" "$fixture/client.png" 699) == '263 298' ]]
echo 'Initial approval placement, semantic row and appearance checks passed'
