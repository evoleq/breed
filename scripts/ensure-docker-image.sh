#!/bin/sh
set -eu

fail() {
    printf '%s\n' "breed-docker-image: $*" >&2
    exit 2
}

: "${DOCKER_HOST:?breed-docker-image: DOCKER_HOST is required}"
: "${BREED_IMAGE:?breed-docker-image: BREED_IMAGE is required}"

case "$DOCKER_HOST" in
    unix:///*) ;;
    *) fail "DOCKER_HOST must be an explicit unix:// socket" ;;
esac

case "$DOCKER_HOST" in
    unix:///var/run/docker.sock|unix:///run/docker.sock)
        fail "refusing implicit default Docker socket"
        ;;
esac

docker_cli() {
    docker --host "$DOCKER_HOST" "$@"
}

if docker_cli image inspect "$BREED_IMAGE" >/dev/null 2>&1; then
    printf '%s\n' "IMAGE_READY $BREED_IMAGE"
    exit 0
fi

: "${BREED_IMAGE_CONTEXT:?breed-docker-image: image is missing and BREED_IMAGE_CONTEXT is required}"
test -d "$BREED_IMAGE_CONTEXT" || fail "BREED_IMAGE_CONTEXT is not a directory"

docker_cli build --pull=false -t "$BREED_IMAGE" "$BREED_IMAGE_CONTEXT"
docker_cli image inspect "$BREED_IMAGE" >/dev/null 2>&1 ||
    fail "image was not available after local build"
printf '%s\n' "IMAGE_BUILT $BREED_IMAGE"
