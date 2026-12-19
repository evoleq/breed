#!/bin/sh
set -eu

ROOT=$(CDPATH= cd -- "$(dirname "$0")" && pwd)
FAKE=$(mktemp -d)
trap 'rm -rf "$FAKE"' EXIT
cat > "$FAKE/docker" <<'EOF'
#!/bin/sh
set -eu
test "$1" = "--host"
test "$2" = "unix:///run/docker-test.sock"
shift 2
case "$*" in
  "image inspect fixture:local") test "${IMAGE_EXISTS:-0}" = 1 || test -f "${BUILD_MARKER:-/dev/null}" ;;
  "build --pull=false -t fixture:local "*)
    test "${BUILD_CALLED:-0}" = 0
    : "${BUILD_MARKER:?}"
    : > "$BUILD_MARKER"
    ;;
  *) exit 99 ;;
esac
EOF
chmod +x "$FAKE/docker"

IMAGE_EXISTS=1 PATH="$FAKE:$PATH" DOCKER_HOST=unix:///run/docker-test.sock \
    BREED_IMAGE=fixture:local "$ROOT/ensure-docker-image.sh" | grep -Fx 'IMAGE_READY fixture:local'

MARKER="$FAKE/built"
PATH="$FAKE:$PATH" DOCKER_HOST=unix:///run/docker-test.sock \
    BREED_IMAGE=fixture:local BREED_IMAGE_CONTEXT="$ROOT" BUILD_MARKER="$MARKER" \
    "$ROOT/ensure-docker-image.sh" | grep -Fx 'IMAGE_BUILT fixture:local'
test -f "$MARKER"

if PATH="$FAKE:$PATH" DOCKER_HOST=unix:///var/run/docker.sock \
    BREED_IMAGE=fixture:local "$ROOT/ensure-docker-image.sh" >/dev/null 2>&1; then
    echo "default socket was accepted" >&2
    exit 1
fi

echo "PASS explicit endpoint and local image guard"
