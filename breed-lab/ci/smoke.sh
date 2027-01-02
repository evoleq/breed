#!/usr/bin/env bash
set -euo pipefail

for check in "$(dirname "${BASH_SOURCE[0]}")"/test-*.sh; do
  bash "$check"
done
source "$(dirname "${BASH_SOURCE[0]}")/replay-navigation.sh"

ide=$(realpath "$1")
delivery=$(realpath "$2")
evidence=$(realpath -m breed-lab/build/smoke-evidence)
mkdir -p "$evidence"
sandbox=$(mktemp -d)
project="$sandbox/breed-lab-smoke/project"
pid=
cleanup() {
  xwininfo -root -tree > "$evidence/windows.log" 2>&1 || true
  import -window root "$evidence/desktop.png" 2>/dev/null || true
  if [[ -n $pid ]]; then kill "$pid" 2>/dev/null || true; fi
  if [[ -f $sandbox/log/idea.log ]]; then cp "$sandbox/log/idea.log" "$evidence/"; fi
}
trap cleanup EXIT
mkdir -p "$sandbox"/{config,plugins,home,data,cache}
mkdir -p "$project/.idea" "$sandbox/config/options"
# Keep IDE notifications in the event log of this isolated profile.
cat > "$sandbox/config/options/notifications.xml" <<'XML'
<application>
  <component name="NotificationConfiguration" showBalloons="false" />
</application>
XML
printf 'Breed Lab smoke project\n' > "$project/lab-smoke-fixture.txt"
gradle --no-daemon --max-workers=2 -Dorg.gradle.jvmargs='-Xmx1500m -XX:MaxMetaspaceSize=512m' \
  :breed-lab:writeSmokeMission -PbreedLabSmokeProject="$project" --console=plain > "$evidence/fixture.log" 2>&1
[[ -s $project/.breed-operator/lab-smoke/runtime/mission.bin ]]
zips=("$delivery"/*.zip)
[[ ${#zips[@]} == 1 && -f ${zips[0]} ]]
expected=$(cat "$delivery/SHA256SUMS")
actual=$(cd "$delivery" && sha256sum -- "${zips[0]##*/}")
[[ $actual == "$expected" ]]
unzip -q "${zips[0]}" -d "$sandbox/plugins"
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
printf '%s\n' "-Duser.home=$sandbox/home" '-Duser.language=en' '-Duser.country=US' >> "$sandbox/idea.vmoptions"
HOME="$sandbox/home" XDG_CONFIG_HOME="$sandbox/config" XDG_DATA_HOME="$sandbox/data" XDG_CACHE_HOME="$sandbox/cache" \
  IDEA_PROPERTIES="$sandbox/idea.properties" IDEA_VM_OPTIONS="$sandbox/idea.vmoptions" \
  "$ide/bin/idea.sh" "$project" "$project/lab-smoke-fixture.txt" > "$evidence/launcher.log" 2>&1 &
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

# Inspect the actual client window. Match whole OCR lines and use the first
# word's coordinates so clicking the consent label toggles its Swing checkbox.
agreement_point() {
  awk -F '\t' -v pattern="$2"  -v absent="${3:-}" -v token="${4:-}" '
    $1 == 5 && $12 != "" {
      line = $2 FS $3 FS $4 FS $5
      if (tolower($12) == token) {
        token_count[line]++
        token_point[line] = ($7 + int($9/2)) " " ($8 + int($10/2))
      }
      if (line in words) {
        words[line] = words[line] " " $12
      } else {
        point[line] = ($7 + int($9/2)) " " ($8 + int($10/2))
        words[line] = $12
      }
    }
    END {
      for (line in words)
        if (tolower(words[line]) ~ pattern && (!token || token_count[line] == 1)) {
          match_count++
          result = token ? token_point[line] : point[line]
        }
      if (absent) exit (match_count != 0)
      if (match_count != 1) exit 1
      print result
    }' "$1"
}

capture_window() {
  import -window "$1" "$evidence/$2.png"
  tesseract "$evidence/$2.png" stdout --psm 11 tsv 2>/dev/null > "$evidence/$2.tsv"
}

# In the pinned IDEA Ultimate dialog, OCR reads the enabled button as Ez.
# Require its observed bounds and the checkbox and button color transitions.
checked_agreement_continue_point() {
  local before=$evidence/agreement.png after=$evidence/agreement-checked.png
  local pixels='%wx%h %[pixel:p{35,366}] %[pixel:p{505,406}]'
  [[ $(convert "$before" -format "$pixels" info:) == '598x435 srgb(43,45,48) srgb(25,26,28)' ]] || return 1
  [[ $(convert "$after" -format "$pixels" info:) == '598x435 srgb(53,116,240) srgb(57,114,225)' ]] || return 1
  awk -F '\t' '
    $1 == 5 && $12 == "Ez" {
      count++
      if ($7 == 495 && $8 == 392 && $9 == 85 && $10 == 28) found = 1
    }
    END {
      if (count != 1 || !found) exit 1
      print 537, 406
    }' "$evidence/agreement-checked.tsv"
}

accept_agreement() {
  local dialog=$1 point x y
  xprop -id "$dialog" WM_CLASS | grep -Fx 'WM_CLASS(STRING) = "jetbrains-idea", "jetbrains-idea"' > /dev/null
  timeout 15 xdotool windowactivate --sync "$dialog"
  for ((attempt = 0; attempt < 15; attempt++)); do
    capture_window "$dialog" agreement
    if agreement_point "$evidence/agreement.tsv" '^jetbrains user agreement$' > /dev/null; then
      break
    fi
    sleep 1
  done
  agreement_point "$evidence/agreement.tsv" '^jetbrains user agreement$' > /dev/null
  # The second uppercase I can be read as a vertical bar.
  point=$(agreement_point "$evidence/agreement.tsv" '^i confirm that [i|] have read and accept the terms of this user agreement$')
  read -r x y <<< "$point"
  [[ $(xdotool getactivewindow) == "$dialog" ]]
  xdotool mousemove --window "$dialog" "$x" "$y" click 1

  sleep 1
  capture_window "$dialog" agreement-checked
  if ! point=$(agreement_point "$evidence/agreement-checked.tsv" '^continue$'); then
    point=$(checked_agreement_continue_point)
  fi
  read -r x y <<< "$point"
  [[ $(xdotool getactivewindow) == "$dialog" ]]
  xdotool mousemove --window "$dialog" "$x" "$y" click 1
}

trust_project_point() {
  local image=$1 tsv=$2 parent=$3
  # Match the exact fixture and parent names even when OCR changes the quotes
  # or reads the warning icon and "Trust and" as "A. Tustand".
  agreement_point "$tsv" '^(trust and|a[.] tustand) open project [^[:alnum:]]+project[^[:alnum:]]+[?]$' > /dev/null || return 1
  agreement_point "$tsv" "^.*trust all projects in [^[:alnum:]]+$parent[^[:alnum:]]+ folder$" > /dev/null || return 1
  # The observed layout has the parent-folder checkbox unchecked. Require
  # that appearance and keep the click inside the single-project button.
  [[ $(convert "$image" -format '%wx%h %[pixel:p{73,127}] %[pixel:p{272,156}]' info:) == \
    '639x199 srgb(43,45,48) srgb(57,114,225)' ]] || return 1
  # Tesseract misreads the white label on the blue button. Its unique bounds,
  # the separate Don't Open control and the checked project heading identify it.
  awk -F '\t' '
    $1 == 5 && $7 == 219 && $8 == 152 && $9 == 113 && $10 == 28 { blue++ }
    $1 == 5 && $7 >= 530 && $8 >= 152 && tolower($12) == "don\047t" { exitButton++ }
    END { if (blue != 1 || exitButton != 1) exit 1 }
  ' "$tsv" || return 1
  printf '%s %s\n' 275 166
}

# Confirm the full-size window belongs
# to this launch and that IDEA assigned the frame to the exact fixture path.
is_smoke_project_frame() {
  local width=$1 height=$2 properties=$3
  (( width >= 1000 && height >= 700 )) &&
    grep -Fx 'WM_CLASS(STRING) = "jetbrains-idea", "jetbrains-idea"' "$properties" > /dev/null &&
    grep -Fx "_NET_WM_PID(CARDINAL) = $pid" "$properties" > /dev/null &&
    grep -F "Project frame set to Project(name=project, containerState=PRE_INIT, componentStore=$project)" \
      "$sandbox/log/idea.log" > /dev/null 2>&1
}

trust_smoke_project() {
  local dialog=$1 point x y
  xprop -id "$dialog" WM_CLASS _NET_WM_PID _NET_WM_WINDOW_TYPE > "$evidence/trust-window.log"
  capture_window "$dialog" trust
  grep -Fx 'WM_CLASS(STRING) = "jetbrains-idea", "jetbrains-idea"' "$evidence/trust-window.log" > /dev/null
  grep -Fx "_NET_WM_PID(CARDINAL) = $pid" "$evidence/trust-window.log" > /dev/null
  [[ $(realpath "$project") == "$project" && -f $project/lab-smoke-fixture.txt ]]
  if ! point=$(trust_project_point "$evidence/trust.png" "$evidence/trust.tsv" breed-lab-smoke); then
    echo "Unrecognized IDEA fixture trust controls. See trust.png and trust.tsv." >&2
    return 1
  fi
  read -r x y <<< "$point"
  xdotool mousemove --window "$dialog" "$x" "$y"
  [[ $(xdotool getactivewindow) == "$dialog" ]]
  xdotool click 1
}

# IDEA's title can start with the open file or project, depending on UI settings.
deadline=$((SECONDS + 180))
window=
agreement=
trust=
until (( SECONDS >= deadline )); do
  if ! kill -0 "$pid" 2>/dev/null; then
    echo "IDE exited before opening the smoke project" >&2
    exit 1
  fi
  dialogs=$(xdotool search --onlyvisible --name '^IntelliJ IDEA User Agreement$' || true)
  if [[ -n $dialogs ]]; then
    if [[ $dialogs == *$'\n'* || ( -n $agreement && $dialogs != "$agreement" ) ]]; then
      echo "Ambiguous IDEA agreement window" >&2
      exit 1
    fi
    if [[ -z $agreement ]]; then
      agreement=$dialogs
      if [[ ${BREED_LAB_CI_ACCEPT_AGREEMENT:-} != 1 ]]; then
        echo "Automatic agreement acceptance is reserved for the disposable CI profile" >&2
        exit 1
      fi
      accept_agreement "$agreement"
    fi
    sleep 2
    continue
  fi
  # The 2026.3 trust prompt has a descriptive title. Keep multiple matches
  # ambiguous and only send trust input to a small, recognized prompt.
  dialogs=$(xdotool search --onlyvisible --name '^Trust and Open Project' || true)
  if [[ -n $dialogs ]]; then
    if [[ $dialogs == *$'\n'* ]]; then
      echo "Ambiguous IDEA fixture trust window" >&2
      exit 1
    fi
    if xwininfo -id "$dialogs" > "$evidence/startup-window-bounds.log" 2>&1 &&
       xprop -id "$dialogs" WM_CLASS _NET_WM_PID > "$evidence/startup-window-owner.log" 2>&1; then
      width=$(awk '$1 == "Width:" {print $2}' "$evidence/startup-window-bounds.log")
      height=$(awk '$1 == "Height:" {print $2}' "$evidence/startup-window-bounds.log")
      if [[ $width =~ ^[0-9]+$ && $height =~ ^[0-9]+$ ]]; then
        if is_smoke_project_frame "$width" "$height" "$evidence/startup-window-owner.log"; then
          window=$dialogs
          break
        fi
        if (( width < 1000 && height < 400 )); then
          if [[ -n $trust && $dialogs != "$trust" ]]; then
            echo "Ambiguous IDEA fixture trust window" >&2
            exit 1
          fi
          if [[ -z $trust && $(xdotool getactivewindow) == "$dialogs" ]]; then
            trust_smoke_project "$dialogs"
            trust=$dialogs
          fi
        fi
      fi
    fi
    sleep 2
    continue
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
# Frame assignment can happen during PRE_INIT. Wait for the editor to
# render before trying the shortcut, and give the popup time to appear.
timeout 15 xdotool windowactivate --sync "$window"
wait_for project-editor 'lab-smoke-fixture[.]txt'

find_action_tabs() {
  awk -F '\t' '
    $1 == 5 && $12 == "All" { all[++n] = $8; left[n] = $7 }
    $1 == 5 && $12 == "Actions" { actions[++m] = $8; right[m] = $7; bottom[m] = $8 + $10 }
    END {
      for (i = 1; i <= n; i++)
        for (j = 1; j <= m; j++)
          if (actions[j] - all[i] >= -6 && actions[j] - all[i] <= 6 &&
              right[j] > left[i] && right[j] - left[i] < 650) {
            matches++
            row = bottom[j]
            x = left[i]
          }
      if (matches != 1) exit 1
      print x, row
    }' "$1"
}

popup=
for attempt in {1..5}; do
  [[ $(xdotool getactivewindow) == "$window" ]]
  xdotool key --clearmodifiers ctrl+shift+a
  # Poll after each keypress so a delayed popup is not toggled closed.
  for sample in {1..4}; do
    sleep 1
    capture_window root find-action
    if popup=$(find_action_tabs "$evidence/find-action.tsv"); then break 2; fi
  done
done
if [[ -z $popup ]]; then
  echo "Find Action popup did not appear. See find-action.png and find-action.tsv." >&2
  exit 1
fi
focus=$(xdotool getwindowfocus)
xdotool type 'Breed Lab'
deadline=$((SECONDS + 30))
action_verified=
read -r left row <<< "$popup"
until (( SECONDS >= deadline )); do
  capture_window root action
  # The footer describes the selected result. The selected Actions tab can
  # disappear from OCR after typing, so use the popup geometry captured above.
  if agreement_point <(awk -F '\t' -v left="$left" -v row="$row" '
    $1 == 5 && $7 >= left - 25 && $7 < left + 240 && $8 > row + 180
  ' "$evidence/action.tsv") '^activate breed lab window$' >/dev/null; then
    action_verified=yes
    break
  fi
  sleep 1
done
if [[ -z $action_verified || $(xdotool getwindowfocus) != "$focus" ]]; then
  echo "Could not verify the selected Breed Lab window action. See action.png and action.tsv." >&2
  exit 1
fi
xdotool key --clearmodifiers Return
# Match the phase beside its label, including when OCR puts the two
# in separate TSV blocks. A phase in the transition or journal is insufficient.
has_unique_phase() {
  awk -F '\t' -v phase="$2" '
    $1 == 5 && $12 != "" {
      words[++n] = tolower($12)
      x[n] = $7
      right[n] = $7 + $9
      y[n] = $8 + int($10/2)
    }
    function adjacent(i, j) {
      return x[j] >= right[i] && x[j] - right[i] <= 40 &&
             y[j] - y[i] >= -4 && y[j] - y[i] <= 4
    }
    END {
      split(phase, parts, "_")
      for (i = 1; i <= n; i++) {
        if (words[i] !~ /^phas(e)?:?$/) continue
        for (j = 1; j <= n; j++) {
          if (!adjacent(i, j)) continue
          if (words[j] == phase ||
              (phase == "initial_gate" && words[j] == "iniial_gate") ||
              (phase == "implementor_plan" && words[j] == "implemen1or_plan")) matches++
          if (words[j] == parts[1])
            for (k = 1; k <= n; k++)
              if (words[k] == parts[2] && adjacent(j, k)) matches++
        }
      }
      if (matches != 1) exit 1
    }' "$1"
}

recorded_approval_point() {
  agreement_point "$1" '^approval recorded at revision 2$' >/dev/null || return 1
  # The receipt can move History vertically. Require one aligned status row
  # below its heading. CI also reads "History" as "H story" and "STATUS:" as "STAIUS:".
  awk -F '\t' '
    $1 == 5 && $12 != "" {
      line = $2 FS $3 FS $4 FS $5
      if (!(line in words)) {
        left[line] = $7
        top[line] = $8
        words[line] = tolower($12)
      } else {
        words[line] = words[line] " " tolower($12)
        point[line] = ($7 + int($9/2)) " " ($8 + int($10/2))
      }
    }
    END {
      for (line in words) {
        if (words[line] ~ /^(history|h i?story)$/) {
          headings++
          heading = line
        }
        if (words[line] ~ /^sta[ti]us:( |$)/) {
          statuses++
          status = line
        }
      }
      if (headings != 1 || statuses != 1 || words[status] !~ /^sta[ti]us: approved$/ ||
          top[status] <= top[heading] || left[status] < left[heading] - 4 ||
          left[status] > left[heading] + 4) exit 1
      print point[status]
    }' "$1"
}

# Pure decision over panel-coordinate OCR. PSM11 splits the label into blocks;
# join only vertically aligned words, then require the entire semantic row.
initial_approval_row() {
  awk -F '\t' '
    $1 == 5 && $12 != "" {
      n++; x[n]=$7; y[n]=$8; w[n]=$9; h[n]=$10; text[n]=tolower($12)
      if (text[n] == "approve") { approvals++; a=n }
      if (text[n] == "history" || text[n] == "h") { histories++; history_y=$8 }
    }
    END {
      if (approvals != 1 || histories != 1 || y[a]+h[a] >= history_y) exit 1
      # Include every word on the row, including quoted/message prefixes.
      for (i=1; i<=n; i++)
        if (y[i]-y[a] >= -5 && y[i]-y[a] <= 5) row[++count]=i
      for (i=1; i<=count; i++) for (j=i+1; j<=count; j++)
        if (x[row[j]] < x[row[i]]) { t=row[i]; row[i]=row[j]; row[j]=t }
      if (count != 3 || row[1] != a) exit 1
      b=row[2]; c=row[3]
      # Pinned PSM11 evidence reads initial as a 1px-wide i at +56.
      # Accept that measured artifact only, never arbitrary missing label text.
      initial=(text[b] == "initial" ||
        (text[b] == "i" && w[b] == 1 && x[b]-x[a] == 56 && y[b]-y[a] == 3))
      if (!initial || text[c] != "plan" || x[b] <= x[a]+w[a] ||
          x[c] <= x[b]+w[b] || x[c]-x[a] < 50 || x[c]-x[a] > 140 ||
          w[a] <= 0 || h[a] <= 0 || w[c] <= 0) exit 1
      print x[a]+int(w[a]/2), y[a]+int(h[a]/2), x[a]-7, x[c]+w[c]+5
    }' "$1"
}

# Effect adapter: enabled blue fill must surround the discovered label on both
# sides in the original capture. No fixed vertical position grants a click.
initial_approval_point() {
  local point x y left right offset=${3:-0}
  point=$(initial_approval_row "$1") || return 1
  read -r x y left right <<< "$point"
  (( left >= 0 && right > left )) || return 1
  [[ $(convert "$2" -format "%[pixel:p{$((offset + left)),$y}] %[pixel:p{$((offset + right)),$y}]" info:) == \
    'srgb(56,113,225) srgb(56,113,225)' ]] || return 1
  printf '%s %s\n' "$x" "$y"
}

wait_for_lab_panel() {
  local name=$1 phase=$2 deadline=$((SECONDS + 180))
  local width height point scale
  local -a preprocess
  until (( SECONDS >= deadline )); do
    [[ $(xdotool getactivewindow) == "$window" ]] || return 1
    import -window "$window" "$evidence/$name.png"
    read -r width height < <(identify -format '%w %h\n' "$evidence/$name.png")
    # The fresh profile opens Breed Lab on the right. Keep the full client
    # height so History below approval remains observable; exclude the project tree.
    panel_x=$((width / 2))
    # Enlarge antialiased glyphs before binarizing; thresholding native pixels
    # first erases parts of initial/History. Final receipt capture stays unchanged.
    scale=1
    preprocess=()
    if [[ $name == initial ]]; then
      scale=3
      preprocess=(-resize 300%)
    fi
    convert "$evidence/$name.png" -crop "$((width - panel_x))x${height}+$panel_x+0" +repage \
      "${preprocess[@]}" -colorspace gray -threshold 65% -negate "$evidence/$name-panel.png"
    # All validators and click bounds consume native panel pixels. Normalize
    # every TSV box (including non-word rows), preserving text and row identities.
    tesseract "$evidence/$name-panel.png" stdout --psm 11 tsv 2>/dev/null |
      awk -F '\t' -v OFS='\t' -v scale="$scale" '
        NR > 1 { for (i=7; i<=10; i++) $i=int($i/scale) }
        { print }
      ' > "$evidence/$name.tsv"
    if [[ $name == initial ]]; then
      # Recognize the full approval row and its enabled appearance together.
      point=$(initial_approval_point "$evidence/$name.tsv" "$evidence/$name.png" "$panel_x") || point=
    else
      # The final screenshot must show the recorded approval and its history.
      point=$(recorded_approval_point "$evidence/$name.tsv") || point=
    fi
    if has_unique_phase "$evidence/$name.tsv" "$phase" && [[ -n $point ]]; then
      read -r panel_click_x panel_click_y <<< "$point"
      if (( panel_click_x >= 0 && panel_click_x < width - panel_x &&
            panel_click_y >= 0 && panel_click_y < height )); then
        return 0
      fi
    fi
    sleep 2
  done
  echo "Timed out verifying $name in Breed Lab. See $name-panel.png and $name.tsv." >&2
  return 1
}

wait_for_lab_panel initial initial_gate
xdotool mousemove --window "$window" "$((panel_x + panel_click_x))" "$panel_click_y"
[[ $(xdotool getactivewindow) == "$window" ]]
xdotool click 1
wait_for_lab_panel final-phase implementor_plan
[[ -s $project/.breed-operator/lab-smoke/runtime/mission.bin ]]

# Read the tab, graph and inspector independently. Map scaled OCR boxes
# back to client coordinates and keep line IDs distinct across regions.
demo_region() {
  local name=$1 region=$2 left=$3 top=$4 width=$5 height=$6 mode=$7
  local image="$evidence/$name-$region.png"
  local scale=2
  local -a contrast=()
  local -a border=()
  local inset=0
  if [[ $region == action ]]; then
    contrast=(-threshold 65%)
  elif [[ $region == replay-menu ]]; then
    # Native menu fills/frame edges must not become OCR glyph boxes. Preserve
    # the light text while removing those lower-luminance surfaces.
    contrast=(-threshold 50%)
  elif [[ $region == replay-control ]]; then
    contrast=(-threshold 65%)
    scale=3
  elif [[ $region == observed-proposal ]]; then
    scale=3
    inset=10
    border=(-bordercolor white -border "$inset")
  elif [[ $region == muted-action ]]; then
    # The disabled label peaks at gray 79 on a gray 26 background.
    contrast=(-threshold 15%)
    scale=3
  fi
  convert "$evidence/$name.png" -crop "${width}x${height}+${left}+${top}" +repage \
    -colorspace gray "${contrast[@]}" -negate -resize "$((scale * 100))%" "${border[@]}" "$image" || return 1
  tesseract "$image" stdout --psm "$mode" tsv 2>/dev/null |
    awk -F '\t' -v OFS='\t' -v scale="$scale" -v inset="$inset" -v region="$region" -v x="$left" -v y="$top" '
      $1 == 5 && $12 != "" {
        $2 = region
        $7 = x + int(($7 - inset) / scale)
        $8 = y + int(($8 - inset) / scale)
        $9 = int($9 / scale)
        $10 = int($10 / scale)
        sub(/^[‘’]/, "", $12)
        print
      }'
}

demo_words() {
  local name=$1 region=$2 width height left inspector
  read -r width height < <(identify -format '%w %h\n' "$evidence/$name.png")
  left=$((width * 9 / 14))
  inspector=$((height - 137))
  if [[ $region == header ]]; then
    demo_region "$name" header "$left" 34 "$((width - left))" 33 11
  elif [[ $region == muted-action ]]; then
    demo_region "$name" muted-action "$((left + 20))" 115 140 24 7
  elif [[ $region == action ]]; then
    demo_region "$name" "$region" "$left" 68 "$((width - left))" 110 11
  else
    demo_region "$name" graph "$left" 68 "$((width - left))" "$((inspector - 68))" 11
    demo_region "$name" inspector "$left" "$inspector" "$((width - left))" 111 6
  fi
}

replay_control_words() {
  local name=$1 control=$2 width height left
  read -r width height < <(identify -format '%w %h\n' "$evidence/$name.png")
  left=$((width * 9 / 14))
  case "$control" in
    catalog) demo_region "$name" replay-control "$((left + 15))" 99 93 24 7 ;;
    approval) demo_region "$name" replay-approval "$left" 68 "$((width - left))" "$((height - 68))" 11 ;;
    prev|refresh) demo_region "$name" replay-control "$left" 68 "$((width - left))" 105 11 ;;
    *) return 1 ;;
  esac
}

replay_latest_prev_point() {
  # At the head, Prev is enabled and Next drops out at 65% contrast.
  # Refresh anchors the navigation row. Its full label must be unique.
  agreement_point "$1" '^(prev )?(next )?refresh replay$' '' refresh >/dev/null || return 1
  awk -F '\t' '
    tolower($12) == "prev" {
      prev++; px = $7; py = $8 + $10 / 2; right = $7 + $9
    }
    tolower($12) == "next" { next_labels++ }
    tolower($12) == "refresh" {
      refresh++; tx = $7; ty = $8 + $10 / 2
    }
    END {
      if (prev != 1 || refresh != 1 || next_labels ||
          right >= tx || tx - right > 200 || py - ty < -5 || py - ty > 5) exit 1
      print int((px + right) / 2), int(py)
    }' "$1"
}

demo_observed_proposal_words() {
  local name=$1 width height
  read -r width height < <(identify -format '%w %h\n' "$evidence/$name.png")
  demo_region "$name" observed-proposal "$((width * 9 / 14 + 19))" "$((height - 167))" 139 14 7
}

demo_still_possible() {
  local words=$1 action_words=$2 muted_words=$3
  local approval='^approve demo plan$'
  local selected="^([[]possible transfer[]'’]|i: [[]possible transfer)$"
  local point
  # Count both spellings together so a canonical row cannot mask an OCR variant.
  point=$(agreement_point "$words" "$selected") || return 1
  agreement_point <(awk -F '\t' '$2 == "inspector"' "$words") "$selected" >/dev/null || return 1
  agreement_point "$words" '^connection:' >/dev/null || return 1
  agreement_point "$words" '^target:' >/dev/null || return 1
  local inspector
  inspector=$(awk -F '\t' '$2 == "inspector"' "$words") || return 1
  agreement_point - '^connection: responsibility transfer$' <<< "$inspector" >/dev/null || return 1
  agreement_point - '^target: reviewer-plan$' <<< "$inspector" >/dev/null || return 1
  local graph
  graph=$(awk -F '\t' '$2 == "graph"' "$words") || return 1
  agreement_point - '^synthetic demo' <<< "$graph" >/dev/null || return 1
  agreement_point - '^synthetic demo [-·] initial_gate [-·] revision: 1$' <<< "$graph" >/dev/null || return 1
  agreement_point - '^next responsibility: human interaction$' <<< "$graph" >/dev/null || return 1
  agreement_point - '^select the human gate to approve$' <<< "$graph" >/dev/null || return 1
  agreement_point <(awk -F '\t' '$2 == "muted-action"' "$muted_words") "$approval" >/dev/null || return 1
  agreement_point "$action_words" "$approval" absent || return 1
  printf '%s\n' "$point"
}

wait_for_demo() {
  local name=$1 required=$2 forbidden=${3:-} region=${4:-panel} required_action=${5:-}
  local approval='^approve demo plan$' match_words
  local deadline=$((SECONDS + 90))
  until (( SECONDS >= deadline )); do
    [[ $(xdotool getactivewindow) == "$window" ]] || return 1
    import -window "$window" "$evidence/$name.png"
    local words="$evidence/$name-lab.tsv"
    if [[ $region == replay-control ]]; then
      replay_control_words "$name" "$required" > "$words" || return 1
    else
      demo_words "$name" "$region" > "$words" || return 1
    fi
    match_words=$words
    if [[ $required == "$approval" || $forbidden == "$approval" || -n $required_action ]]; then
      local action_words="$evidence/$name-action.tsv"
      local muted_words="$evidence/$name-muted-action.tsv"
      demo_words "$name" action > "$action_words" || return 1
      demo_words "$name" muted-action > "$muted_words" || return 1
      if [[ $required == "$approval" ]]; then
        match_words=$action_words
      fi
      # Check absence in both renderings. For presence use the rendering
      # corresponding to the expected enabled or disabled control.
      if [[ $forbidden == "$approval" ]] &&
        { ! agreement_point "$action_words" "$approval" absent ||
          ! agreement_point "$muted_words" "$approval" absent; }; then
        sleep 2
        continue
      fi
    fi
    if [[ $forbidden == replay-approval ]]; then
      local replay_actions="$evidence/$name-replay-approval.tsv"
      replay_control_words "$name" approval > "$replay_actions" || return 1
      if ! agreement_point "$replay_actions" '^approve( (initial |demo )?plan)?$' absent; then
        sleep 2
        continue
      fi
    fi
    if demo_point=$(
      if [[ $name == demo-still-possible ]]; then
        demo_still_possible "$words" "$action_words" "$muted_words"
      elif [[ $region == replay-control ]]; then
        case "$required" in
          catalog) agreement_point "$match_words" '^lab-smoke$' ;;
          prev) replay_latest_prev_point "$match_words" ;;
          refresh) agreement_point "$match_words" '^(prev )?(next )?refresh replay$' '' refresh ;;
        esac
      else
        agreement_point "$match_words" "$required"
      fi
    ) &&
      { [[ -z $required_action ]] || agreement_point "$muted_words" "$required_action" >/dev/null; } &&
      { [[ -z $forbidden || $forbidden == "$approval" || $forbidden == replay-approval ]] ||
        agreement_point "$words" "$forbidden" absent; }; then
      return 0
    fi
    sleep 2
  done
  echo "Timed out verifying $name; see $name.png and $name-lab.tsv." >&2
  return 1
}

click_demo_point() {
  local x y
  read -r x y <<< "$demo_point"
  [[ $(xdotool getactivewindow) == "$window" ]]
  xdotool mousemove --window "$window" "$x" "$y" click 1
}

wait_for_demo demo-tab '^[‘’]?synthetic demo$' '' header
click_demo_point
wait_for_demo demo-before '^observed proposal$' '' panel '^approve demo plan$'
grep -Ei 'initial.gate' "$evidence/demo-before-lab.tsv"
click_demo_point
wait_for_demo demo-proposal '^connection: plan proposal$' '' panel '^approve demo plan$'
agreement_point "$evidence/demo-proposal-lab.tsv" '^select the human gate to approve$' >/dev/null
agreement_point "$evidence/demo-proposal-lab.tsv" '^event: reviewer-plan$' >/dev/null
agreement_point "$evidence/demo-proposal-lab.tsv" '^target: reviewer-plan$' >/dev/null
printf '%s\n' 'Opened INITIAL_GATE, selected the observed proposal and verified its event and target.' > "$evidence/demo-trace.txt"

wait_for_demo demo-transfer '^possible transfer$' '' panel '^approve demo plan$'
click_demo_point
wait_for_demo demo-possible '^connection: responsibility transfer$' '' panel '^approve demo plan$'
wait_for_demo demo-disabled '^select the human gate to approve$' '' panel '^approve demo plan$'
demo_point=$(agreement_point "$evidence/demo-disabled-muted-action.tsv" '^approve demo plan$')
click_demo_point
wait_for_demo demo-still-possible '' '' panel '^approve demo plan$'
wait_for_demo demo-human '^human interaction [(]next[)]$' '' panel '^approve demo plan$'
click_demo_point
wait_for_demo demo-selected '^approve demo plan$' '^select the human gate to approve$'
agreement_point "$evidence/demo-selected-lab.tsv" '^human interaction .+ human$' >/dev/null
printf '%s\n' 'Inspected the possible transfer, verified the visible approval control did not advance the gate when clicked, then selected the human gate to enable it.' >> "$evidence/demo-trace.txt"

click_demo_point
wait_for_demo demo-after '^next responsibility: implementor$' '^approve demo plan$'
grep -Ei 'implementor.plan' "$evidence/demo-after-lab.tsv"
agreement_point "$evidence/demo-after-lab.tsv" '^demo approval recorded$' >/dev/null
printf '%s\n' 'Approved the selected gate and observed IMPLEMENTOR_PLAN with responsibility assigned to Implementor.' >> "$evidence/demo-trace.txt"
wait_for_demo demo-observed '^observed transfer$' '^approve demo plan$'
click_demo_point
wait_for_demo demo-confirmed '^connection: responsibility transfer$' '^approve demo plan$'
agreement_point "$evidence/demo-confirmed-lab.tsv" '^expected revision: 1$' >/dev/null
agreement_point <(demo_observed_proposal_words demo-confirmed) '^observed proposal$' >/dev/null
printf '%s\n' 'Selected the observed transfer and verified the accepted event in the inspector.' >> "$evidence/demo-trace.txt"

replay_source="$project/.breed-operator/lab-smoke"
replay_manifest() {
  find "$replay_source" -type f -print0 | sort -z | xargs -0 sha256sum
}
replay_manifest > "$evidence/replay-source-before.txt"
# Navigation alone differs; all catalog/history/read-only checks below remain.
replay_capture_header() {
  [[ $(xdotool getactivewindow) == "$window" ]] || return 1
  import -window "$window" "$evidence/replay-tab.png" || return 1
  read -r replay_width replay_height < <(identify -format '%w %h\n' "$evidence/replay-tab.png")
  replay_words="$evidence/replay-tab-lab.tsv"
  demo_words replay-tab header > "$replay_words"
}

# xwininfo reports the selected X client, unlike decorated window geometry.
# Parse data only; never eval window-tool output.
replay_client_geometry() {
  local geometry
  geometry=$(xwininfo -id "$window") || return 1
  awk '
    /Absolute upper-left X:/ { x=$NF; nx++ }
    /Absolute upper-left Y:/ { y=$NF; ny++ }
    /^[[:space:]]*Width:/ { w=$NF; nw++ }
    /^[[:space:]]*Height:/ { h=$NF; nh++ }
    END {
      if (nx != 1 || ny != 1 || nw != 1 || nh != 1 ||
          x !~ /^[0-9]+$/ || y !~ /^[0-9]+$/ ||
          w !~ /^[0-9]+$/ || h !~ /^[0-9]+$/ || w < 1 || h < 1) exit 1
      print x, y, w, h
    }' <<< "$geometry"
}

replay_capture_menu() {
  [[ $(xdotool getactivewindow) == "$window" ]] || return 1
  # Root includes sibling Swing popups. Map its pixels back to the same X
  # client used by header import and verified root input; no fixed y correction.
  local geometry client_x client_y client_w client_h left top crop_height root_w root_h root_geometry
  geometry=$(replay_client_geometry) || return 1
  read -r client_x client_y client_w client_h <<< "$geometry"
  [[ $client_w == "$replay_width" && $client_h == "$replay_height" ]] || return 1
  [[ $replay_selector_x =~ ^[0-9]+$ && $replay_selector_y =~ ^[0-9]+$ ]] || return 1
  left=$((replay_selector_x - 110))
  top=$((replay_selector_y + 14))
  crop_height=86
  (( left >= 0 && left < client_w && top + crop_height <= client_h )) || return 1
  import -window root "$evidence/replay-menu-root.png" || return 1
  root_geometry=$(identify -format '%w %h' "$evidence/replay-menu-root.png") || return 1
  read -r root_w root_h <<< "$root_geometry"
  [[ $root_w =~ ^[0-9]+$ && $root_h =~ ^[0-9]+$ ]] || return 1
  (( client_x + client_w <= root_w && client_y + client_h <= root_h )) || return 1
  # Swing popups are root siblings and can extend beyond the client. Keep a
  # bounded observed strip, with the same client-relative coordinate origin.
  replay_menu_width=$((root_w - client_x))
  (( replay_menu_width <= client_w + 256 )) || replay_menu_width=$((client_w + 256))
  convert "$evidence/replay-menu-root.png" -crop "${replay_menu_width}x${client_h}+${client_x}+${client_y}" \
    +repage "$evidence/replay-menu.png" || return 1
  [[ $(identify -format '%w %h' "$evidence/replay-menu.png") == "$replay_menu_width $client_h" ]] || return 1
  [[ $(xdotool getactivewindow) == "$window" ]] || return 1
  replay_words="$evidence/replay-menu.tsv"
  demo_region replay-menu replay-menu "$left" "$top" "$((replay_menu_width - left))" "$crop_height" 6 > "$replay_words"
}

# Root evidence includes sibling popup windows; the active client need not own
# the window under the pointer. Diagnostics never authorize another click.
replay_click_evidence() {
  local prefix=$1
  xdotool getmouselocation --shell > "$prefix-after-pointer.log" 2>&1 || true
  xwininfo -id "$window" > "$prefix-after-client.log" 2>&1 || true
  xwininfo -root -tree > "$prefix-after-tree.log" 2>&1 || true
  import -window root "$prefix-after-root.png"
}

# Native row pixels are evidence of a processed visual transition, not an EDT
# acknowledgement or proof of Replay activation. No cursor is included by import.
replay_popup_sample() {
  local prefix=$1 stage=$2
  timeout 3s import -window root "$prefix-$stage-root.png" || return 1
  timeout 3s convert "$prefix-$stage-root.png" -crop "${box_width}x${box_height}+$((client_x + left))+$((client_y + top))" \
    +repage "$prefix-$stage-row.png" || return 1
  timeout 3s convert "$prefix-$stage-row.png" rgba:- | sha256sum
}

replay_click() {
  local x=$1 y=$2 geometry client_x client_y client_w client_h root_x root_y
  local pointer observed_x observed_y screen status prefix log
  local intent=${3:-direct} left=${4:-} top=${5:-} box_width=${6:-} box_height=${7:-}
  local approach_x=${8:-} approach_y=${9:-} baseline sample stage target_x target_y
  [[ $x =~ ^[0-9]+$ && $y =~ ^[0-9]+$ ]] || return 1
  if [[ $intent == popup ]]; then
    local value
    for value in "$left" "$top" "$box_width" "$box_height" "$approach_x" "$approach_y"; do
      [[ $value =~ ^[0-9]+$ ]] || return 1
    done
    (( box_width >= 4 && box_height > 0 && left + box_width <= replay_width &&
       top + box_height <= replay_height && x >= left && x < left + box_width &&
       y >= top && y < top + box_height && approach_x >= left &&
       approach_x < left + box_width && approach_y >= top && approach_y < top + box_height &&
       (approach_x != x || approach_y != y) )) || return 1
  else
    [[ $intent == direct ]] || return 1
  fi
  (( x < replay_width && y < replay_height )) || return 1
  replay_click_sequence=$((${replay_click_sequence:-0} + 1))
  prefix="$evidence/replay-click-$replay_click_sequence"
  log="$prefix.log"
  geometry=$(replay_client_geometry) || return 1
  read -r client_x client_y client_w client_h <<< "$geometry"
  [[ $client_w == "$replay_width" && $client_h == "$replay_height" ]] || return 1
  root_x=$((client_x + x)) root_y=$((client_y + y))
  printf 'client_origin=%s,%s client_size=%s,%s client_target=%s,%s screen=0 root_origin=0,0 root_target=%s,%s\n' \
    "$client_x" "$client_y" "$client_w" "$client_h" "$x" "$y" "$root_x" "$root_y" > "$log"
  [[ $(xdotool getactivewindow) == "$window" ]] || return 1
  if [[ $intent == popup ]]; then
    baseline=$(replay_popup_sample "$prefix" baseline) || return 1
  fi
  # Popup seed and final motion use the same verified root-frame boundary.
  for stage in approach final; do
    [[ $intent == popup || $stage == final ]] || continue
    target_x=$x target_y=$y
    if [[ $stage == approach ]]; then target_x=$approach_x target_y=$approach_y; fi
    root_x=$((client_x + target_x)) root_y=$((client_y + target_y))
    if [[ $intent == popup ]]; then
      [[ $(xdotool getactivewindow) == "$window" ]] || return 1
      [[ $(replay_client_geometry) == "$geometry" ]] || return 1
    fi
    # Supersedes combined --window move/click: finish root motion, then obtain a
    # receipt before native XTEST input. No --window click (SendEvent to main).
    timeout 3s xdotool mousemove --sync --screen 0 "$root_x" "$root_y" >> "$log" 2>&1 || return 1
    pointer=$(timeout 3s xdotool getmouselocation --shell) || return 1
    printf '%s\n' "$pointer" >> "$log"
    # Parse data without eval; require one numeric coordinate per field.
    pointer=$(awk -F= '
      $1 == "X" { x=$2; nx++ }
      $1 == "Y" { y=$2; ny++ }
      $1 == "SCREEN" { s=$2; ns++ }
      END {
        if (nx != 1 || ny != 1 || ns != 1 || x !~ /^[0-9]+$/ ||
            y !~ /^[0-9]+$/ || s !~ /^[0-9]+$/) exit 1
        print x, y, s
      }' <<< "$pointer") || return 1
    read -r observed_x observed_y screen <<< "$pointer"
    [[ $observed_x == "$root_x" && $observed_y == "$root_y" && $screen == 0 ]] || return 1
    [[ $(xdotool getactivewindow) == "$window" ]] || return 1
    # Reject geometry changes during motion; recognition and input share a frame.
    [[ $(replay_client_geometry) == "$geometry" ]] || return 1
    if [[ $intent == popup && $stage == approach ]]; then
      sample=$(replay_popup_sample "$prefix" approach) || return 1
    fi
  done
  if [[ $intent == popup ]]; then
    # X receipt alone cannot exclude AWT coalescing. Require a native row-pixel
    # transition before the button, bounded by samples AND elapsed time. No sleep,
    # retries of motion, second click, or plugin/IDE-private execution capability.
    local attempt deadline=$((SECONDS + 8)) changed=false
    for ((attempt=0; attempt<10 && SECONDS<deadline; attempt++)); do
      sample=$(replay_popup_sample "$prefix" "selected-$attempt") || return 1
      [[ $(xdotool getactivewindow) == "$window" ]] || return 1
      [[ $(replay_client_geometry) == "$geometry" ]] || return 1
      printf 'popup_sample=%s baseline=%s observed=%s\n' "$attempt" "$baseline" "$sample" >> "$log"
      if [[ $sample != "$baseline" ]]; then changed=true; break; fi
    done
    [[ $changed == true ]] || return 1
    pointer=$(timeout 3s xdotool getmouselocation --shell) || return 1
    printf '%s\n' "$pointer" >> "$log"
    awk -F= -v rx="$root_x" -v ry="$root_y" '
      $1 == "X" {nx++; x=$2} $1 == "Y" {ny++; y=$2} $1 == "SCREEN" {ns++; s=$2}
      END {exit !(nx == 1 && ny == 1 && ns == 1 && x == rx && y == ry && s == "0")}
    ' <<< "$pointer" || return 1
  fi
  status=0
  timeout 3s xdotool click 1 >> "$log" 2>&1 || status=$?
  printf 'native_click_status=%s\n' "$status" >> "$log"
  replay_click_evidence "$prefix" || return 1
  return "$status"
}

replay_poll_pause() { sleep 1; }

navigate_replay
wait_for_demo replay-catalog catalog '' replay-control
click_demo_point
wait_for_demo replay-latest 'revision: 2' replay-approval
wait_for_demo replay-prev prev replay-approval replay-control
click_demo_point
wait_for_demo replay-gate 'revision: 1' replay-approval
wait_for_demo replay-refresh refresh '' replay-control
click_demo_point
wait_for_demo replay-restored 'revision: 1' replay-approval
replay_manifest > "$evidence/replay-source-after.txt"
cmp "$evidence/replay-source-before.txt" "$evidence/replay-source-after.txt"
