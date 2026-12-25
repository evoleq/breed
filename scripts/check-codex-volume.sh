#!/bin/sh
# Offline local login inventory. Supply a trusted local Docker daemon and a reviewed image and CLI.
set -eu
: "${DOCKER_HOST:?Choose the intended local Docker endpoint}"
: "${PILOT_IMAGE_ID:?Expected immutable image ID}"
: "${CODEX_VOLUME:?Expected existing dedicated volume}"
: "${CODEX_BINARY:?Absolute path to the reviewed Linux CLI}"
: "${CODEX_SHA256:?Expected CLI digest}"
case "$DOCKER_HOST" in unix:///*) ;; *) exit 2 ;; esac
case "$CODEX_BINARY" in /*,*) exit 2 ;; /*) ;; *) exit 2 ;; esac
case "$CODEX_VOLUME" in *[!A-Za-z0-9._-]*|-*) exit 2 ;; esac
test "$(docker --host "$DOCKER_HOST" volume inspect --format '{{.Name}}' "$CODEX_VOLUME")" = "$CODEX_VOLUME"
test "$(docker --host "$DOCKER_HOST" image inspect --format '{{.Id}}' "$PILOT_IMAGE_ID")" = "$PILOT_IMAGE_ID"
test "$(sha256sum "$CODEX_BINARY" | cut -d' ' -f1)" = "$CODEX_SHA256"
docker --host "$DOCKER_HOST" run --rm --pull=never --network none --read-only \
  --cap-drop ALL --security-opt no-new-privileges:true --user "${PILOT_USER:-10001:10001}" \
  --pids-limit 80 --memory 256m --cpus 1 --workdir /tmp \
  --tmpfs /tmp:rw,nosuid,nodev,noexec,mode=1777 \
  --mount "type=volume,source=$CODEX_VOLUME,target=/var/lib/breed-codex,readonly,volume-nocopy" \
  --mount "type=bind,source=$CODEX_BINARY,target=/usr/local/bin/codex,readonly" \
  --entrypoint /bin/sh "$PILOT_IMAGE_ID" -c '
    set -eu
    test "$(id -u)" != 0
    export HOME=/tmp CODEX_HOME=/var/lib/breed-codex
    test -r "$CODEX_HOME" && test -x "$CODEX_HOME" || exit 2
    test ! -L "$CODEX_HOME/auth.json" || exit 2
    test ! -e "$CODEX_HOME/config.toml" && test ! -L "$CODEX_HOME/config.toml" || exit 2
    if test -e "$CODEX_HOME/auth.json"; then
      test -f "$CODEX_HOME/auth.json" && test -s "$CODEX_HOME/auth.json" && test -r "$CODEX_HOME/auth.json" || exit 2
    fi
    rc=0
    timeout 15s /usr/local/bin/codex login status >/tmp/status 2>&1 || rc=$?
    if test "$rc" = 0; then echo LOCAL_LOGIN_REPORTED; exit 0; fi
    if test "$rc" = 1 && grep -qi "not logged in" /tmp/status; then echo NO_LOCAL_LOGIN; exit 1; fi
    echo INCONCLUSIVE
    exit 2
  '
