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
  local words=$1 width=$2 height=$3 selector_x=$4 selector_y=$5 menu label point x y
  [[ $width =~ ^[0-9]+$ && $height =~ ^[0-9]+$ &&
     $selector_x =~ ^[0-9]+$ && $selector_y =~ ^[0-9]+$ ]] || return 1
  (( width >= 1000 && height >= 400 && selector_x >= width * 9 / 10 &&
     selector_x < width && selector_y >= 34 && selector_y < 67 )) || return 1
  # A content chooser below the right header, not editor/history Replay text.
  # No header crop: the separate popup is observed in the client-sized root crop.
  menu=$(awk -F '\t' -v w="$width" -v h="$height" -v sx="$selector_x" '
    $2 == "replay-menu" && $7 >= int(w * 9 / 14) && $7 + $9 <= w &&
      $7 + $9 <= sx + 100 && $8 >= 67 && $8 + $10 <= 387 && $8 + $10 <= h { print }
  ' "$words") || return 1
  local replay_x replay_y
  point=$(agreement_point - '^replay$' <<< "$menu") || return 1
  read -r replay_x replay_y <<< "$point"
  # The pinned content list must expose all four exact tab names in one column.
  # Missing/ambiguous context is an observation failure, never a guessed click.
  for label in '^mission$' '^synthetic demo$' '^demo preview [(]read only[)]$'; do
    point=$(agreement_point - "$label" <<< "$menu") || return 1
    read -r x y <<< "$point"
    (( x - replay_x >= -40 && x - replay_x <= 40 &&
       y != replay_y && y - replay_y >= -160 && y - replay_y <= 160 )) || return 1
  done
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
  for ((sample = 0; sample < 10 && SECONDS < deadline; sample++)); do
    replay_capture_menu || return 1
    if point=$(replay_menu_target "$replay_words" "$replay_width" "$replay_height" "$x" "$y"); then
      read -r x y <<< "$point"
      replay_click "$x" "$y" || return 1
      return 0
    fi
    replay_poll_pause || return 1
  done
  echo 'Could not uniquely recognize the Replay content chooser; see replay-menu evidence.' >&2
  return 1
}
