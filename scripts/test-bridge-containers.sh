#!/usr/bin/env bash
# Disposable identities only. Builds a local test image, never publishes or activates an ingress.
set -euo pipefail
umask 077
cd "$(dirname "$0")/.."
[[ $# == 0 ]] || { echo "Usage: bash scripts/test-bridge-containers.sh" >&2; exit 2; }
context=$(docker context inspect --format '{{.Endpoints.docker.Host}}')
[[ ${DOCKER_HOST:-$context} == unix://* ]] || { echo 'Select a local Docker Engine.' >&2; exit 2; }

project=breed-trial-$(openssl rand -hex 8)
BRIDGE_TEST_DIR=$(mktemp -d)
export BRIDGE_TEST_DIR
export BRIDGE_TEST_IMAGE="breed-bridge:$project"
compose=(docker compose --env-file /dev/null -p "$project" -f bridge/deploy/compose.test.yaml)
cleanup() {
    "${compose[@]}" down --timeout 5 || echo "Check test project $project" >&2
    docker image rm "$BRIDGE_TEST_IMAGE" >/dev/null 2>&1 || true
    rm -rf -- "$BRIDGE_TEST_DIR"
}
trap cleanup EXIT
trap 'exit 130' INT
trap 'exit 143' TERM
"${compose[@]}" --profile probe config --quiet
# Validate the operator templates without joining a network or starting either stack.
(
    export BRIDGE_IMAGE="$BRIDGE_TEST_IMAGE" BRIDGE_TARGET=demo-client
    export BRIDGE_CLIENT_NAME=gateway.test BRIDGE_HTTP_NAME=site.test
    export BRIDGE_TRUSTED_NETWORK=example-ingress BRIDGE_ENTRYPOINT=edge BRIDGE_RESOLVER=example
    for role in gateway client; do
        BRIDGE_CREDENTIALS="$BRIDGE_TEST_DIR/$role" docker compose --env-file /dev/null \
            -p "$project-$role" -f "bridge/deploy/compose.$role.yaml" --profile ingress config --quiet
    done
    export BRIDGE_MCP_NETWORK=example-mcp BRIDGE_CREDENTIALS="$BRIDGE_TEST_DIR/gateway"
    docker compose --env-file /dev/null -p "$project-gateway" -f bridge/deploy/compose.gateway.yaml \
        -f bridge-mcp/deploy/compose.gateway.yaml --profile ingress config --quiet
    BRIDGE_MCP_IMAGE="$BRIDGE_TEST_IMAGE" BRIDGE_MCP_SECRET_DIR="$BRIDGE_TEST_DIR/gateway" \
        docker compose --env-file /dev/null -p "$project-mcp" -f bridge-mcp/deploy/compose.yaml config --quiet
)
docker build --file bridge/deploy/Dockerfile --tag "$BRIDGE_TEST_IMAGE" .
"${compose[@]}" --profile probe pull probe edge

make_test_identity() {
    local role=$1 peer=$2 purpose=$3
    local dir=$BRIDGE_TEST_DIR/$role
    openssl rand -hex 32 > "$dir/password"
    openssl req -new -x509 -newkey ec -pkeyopt ec_paramgen_curve:prime256v1 \
        -nodes -days 1 -subj "/CN=$role.test" -keyout "$BRIDGE_TEST_DIR/$role.key" \
        -addext "subjectAltName=DNS:$role.test" -addext 'basicConstraints=critical,CA:FALSE' \
        -addext "extendedKeyUsage=$purpose" -out "$BRIDGE_TEST_DIR/$peer/peer.pem"
    openssl pkcs12 -export -name identity -inkey "$BRIDGE_TEST_DIR/$role.key" \
        -in "$BRIDGE_TEST_DIR/$peer/peer.pem" -passout "file:$dir/password" -out "$dir/identity.p12"
}
mkdir "$BRIDGE_TEST_DIR"/{gateway,client,edge}
make_test_identity gateway client serverAuth
make_test_identity client gateway clientAuth
openssl req -new -x509 -newkey ec -pkeyopt ec_paramgen_curve:prime256v1 \
    -nodes -days 1 -subj '/CN=site.test' -keyout "$BRIDGE_TEST_DIR/edge/site.key" \
    -addext 'subjectAltName=DNS:site.test' -addext 'basicConstraints=critical,CA:FALSE' \
    -addext 'extendedKeyUsage=serverAuth' -out "$BRIDGE_TEST_DIR/edge/site.pem"
openssl rand -hex 32 > "$BRIDGE_TEST_DIR/gateway/token"
# The private parent stays 0700. Only its role-specific children enter read-only test mounts.
chmod 0755 "$BRIDGE_TEST_DIR"/{gateway,client,edge}
chmod 0444 "$BRIDGE_TEST_DIR"/{gateway,client,edge}/*

probe() { "${compose[@]}" run --rm --no-deps -T probe "$1"; }
"${compose[@]}" up -d gateway edge
probe before
"${compose[@]}" up -d client
probe live
"${compose[@]}" stop client
probe after
