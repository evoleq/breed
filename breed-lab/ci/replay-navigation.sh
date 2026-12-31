#!/usr/bin/env bash
# agreement_point is the smoke's shared exact, region/line-aware OCR matcher.
# These decisions consume client-coordinate TSV; they never capture or click.
replay_header_target() {
  local words=$1 width=$2 height=$3 header point
  [[ $width =~ ^[0-9]+$ && $height =~ ^[0-9]+$ ]] || return 1
  (( width >= 1000 && height >= 400 )) || return 1
  header=$(awk -F '\t' -v w="$width" '
    $2 == "header" && $7 >= int(w * 9 / 14) && $7 + $9 <= w &&
      $8 >= 34 && $8 + $10 <= 67 { print }
  ' "$words") || return 1
  agreement_point - '^breed lab$' <<< "$header" >/dev/null || return 1
  if point=$(agreement_point - '^replay$' <<< "$header"); then
    printf 'visible %s\n' "$point"
    return 0
  fi
  # Duplicated Replay must not fall through to a selector click.
  agreement_point - '^replay$' absent <<< "$header" || return 1
  agreement_point - '^mission$' <<< "$header" >/dev/null || return 1
  agreement_point - '^synthetic demo$' <<< "$header" >/dev/null || return 1
  # Count all header selectors before constraining the unique point to the right.
  point=$(agreement_point - '^v$' <<< "$header") || return 1
  local x y
  read -r x y <<< "$point"
  (( x >= width * 9 / 10 && x < width && y >= 34 && y < 67 )) || return 1
  printf 'selector %s\n' "$point"
}

replay_menu_target() {
  local words=$1 width=$2 height=$3 selector_x=$4 selector_y=$5 capture_width=${6:-$2} menu point x y
  [[ $width =~ ^[0-9]+$ && $height =~ ^[0-9]+$ &&
     $selector_x =~ ^[0-9]+$ && $selector_y =~ ^[0-9]+$ ]] || return 1
  (( width >= 1000 && height >= 400 && selector_x >= width * 9 / 10 &&
     selector_x < width && selector_y >= 20 && selector_y < 67 )) || return 1
  # Context may occupy a measured, bounded strip beyond the client. The target
  # still has to be inside the client; observation never grants wider input.
  [[ $capture_width =~ ^[0-9]+$ ]] || return 1
  (( capture_width >= width && capture_width <= width + 256 )) || return 1
  # Popup pixels and selector must share the client frame. Hidden-only rows
  # sit directly below the selector; visible header names are not menu items.
  menu=$(awk -F '\t' -v w="$capture_width" -v h="$height" -v sx="$selector_x" -v sy="$selector_y" '
    $2 == "replay-menu" && $7 >= sx - 110 && $7 + $9 <= w &&
      $8 >= sy + 14 && $8 + $10 <= sy + 100 && $8 + $10 <= h { print }
  ' "$words") || return 1
  local replay_x replay_y context
  point=$(agreement_point - '^replay$' <<< "$menu") || return 1
  read -r replay_x replay_y <<< "$point"
  (( replay_x >= 0 && replay_x < width && replay_y >= 0 && replay_y < height )) || return 1
  # Full-frame PSM11 may join the first popup row to the underlying Demo.
  # Keep only the three exact read-only context words in the preceding row.
  # No fuzzy Replay match or dependency on the corrupted leading Demo token.
  context=$(awk -F '\t' -v rx="$replay_x" -v ry="$replay_y" '
    $7 >= rx - 8 && $8 < ry - 8 && $8 >= ry - 40 &&
      (tolower($12) == "preview" || tolower($12) == "(read" ||
       tolower($12) == "only)" || tolower($12) == "only),") { print }
  ' <<< "$menu") || return 1
  point=$(agreement_point - '^preview [(]read only[)],?$' <<< "$context") || return 1
  read -r x y <<< "$point"
  (( x > replay_x && x - replay_x <= 100 && y < replay_y &&
     replay_y - y <= 40 )) || return 1
  printf '%s %s\n' "$replay_x" "$replay_y"
}

# Effect order: capture header -> decide -> click visible tab OR open once ->
# observe popup (bounded) -> select. Caller retains catalog/history verification.
# Adapters own active-window checks, coordinate bounds, captures and poll pacing.
navigate_replay() {
  local target kind x y point sample deadline=$((SECONDS + 30))
  replay_capture_header || return 1
  target=$(replay_header_target "$replay_words" "$replay_width" "$replay_height") || return 1
  read -r kind x y <<< "$target"
  replay_click "$x" "$y" || return 1
  [[ $kind == selector ]] || return 0
  replay_selector_x=$x replay_selector_y=$y
  for ((sample = 0; sample < 10 && SECONDS < deadline; sample++)); do
    replay_capture_menu || return 1
    if point=$(replay_menu_target "$replay_words" "$replay_width" "$replay_height" "$x" "$y" "${replay_menu_width:-$replay_width}"); then
      read -r x y <<< "$point"
      # Exact recognizer remains authority; derive both points from its OCR box.
      local bounds left top box_width box_height approach_x
      bounds=$(awk -F '\t' -v x="$x" -v y="$y" '
        $2 == "replay-menu" && tolower($12) == "replay" &&
        $7 + int($9/2) == x && $8 + int($10/2) == y {
          print $7, $8, $9, $10; n++
        } END {if (n != 1) exit 1}' "$replay_words") || return 1
      read -r left top box_width box_height <<< "$bounds"
      approach_x=$((left + box_width / 4))
      replay_click "$x" "$y" popup "$left" "$top" "$box_width" "$box_height" "$approach_x" "$y" || return 1
      return 0
    fi
    replay_poll_pause || return 1
  done
  echo 'Could not uniquely recognize the Replay content chooser; see replay-menu evidence.' >&2
  return 1
}
