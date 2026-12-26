# MCP adapter deployment

The adapter deliberately has no Traefik labels. The initial deployment target is
Secure MCP Tunnel.

MCP has no login of its own: whoever reaches port 3000 can trigger a ping with the
stored gateway token. It therefore runs in its own network, never in the ingress
network. Only the gateway, this service and the tunnel may join it.

## Before you start

- Run the standard Bridge and MCP tests.
- Prepare the gateway as described in its [own guide](../../bridge/deploy/README.md):
  credentials, ingress network and every variable from its table for the gateway,
  except `BRIDGE_IMAGE`, which is set below.
- Work as root in one shell at the root of a clean checkout of the reviewed commit.

| Variable | Meaning |
| --- | --- |
| `BRIDGE_IMAGE`, `BRIDGE_MCP_IMAGE` | Local image names. Compose never pulls them, so build both first. |
| `BRIDGE_MCP_NETWORK` | Network only for the gateway, MCP and the tunnel. |
| `BRIDGE_MCP_SECRET_DIR` | Absolute directory with one file, `bridge-token`: the token the gateway accepts. No private key belongs here. |

## Build and start

```sh
revision=$(git rev-parse HEAD)
export BRIDGE_IMAGE="breed-bridge:$revision"
export BRIDGE_MCP_IMAGE="breed-bridge-mcp:$revision"
export BRIDGE_MCP_NETWORK=bridge-mcp
export BRIDGE_MCP_SECRET_DIR=/etc/bridge-mcp

docker build --file bridge/deploy/Dockerfile --tag "$BRIDGE_IMAGE" .
docker build --file bridge-mcp/deploy/Dockerfile --tag "$BRIDGE_MCP_IMAGE" .

install -d -o root -g 65532 -m 0750 "$BRIDGE_MCP_SECRET_DIR"
install -o root -g 65532 -m 0440 "$BRIDGE_CREDENTIALS/token" "$BRIDGE_MCP_SECRET_DIR/bridge-token"

docker network create "$BRIDGE_MCP_NETWORK"
docker compose -p bridge-gateway -f bridge/deploy/compose.gateway.yaml \
  -f bridge-mcp/deploy/compose.gateway.yaml --profile ingress up -d
docker compose -p bridge-mcp -f bridge-mcp/deploy/compose.yaml up -d
```

Every container in the MCP network can reach port 8080 of the gateway directly,
without Traefik and its rate limit. The gateway still requires the token there.

## Check and connect the tunnel

MCP only answers requests addressed to `localhost`. How the tunnel gets there
depends on the installation:

| Installation | Published port | MCP address for the tunnel |
| --- | --- | --- |
| These Compose files | None | `http://localhost:3000/mcp`, from a container that shares the network of the MCP container |
| Ansible role in solyton-ops | `127.0.0.1:13000` on the server | `http://127.0.0.1:13000/mcp`, from a process on the server |

This check uses the first way. It must print a result with `serverInfo`:

```sh
docker run --rm --network container:bridge-mcp-mcp-1 curlimages/curl:8.11.1 \
  -sS --fail-with-body --retry 10 --retry-connrefused \
  -H 'Content-Type: application/json' -H 'Accept: application/json, text/event-stream' \
  -d '{"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-03-26","capabilities":{},"clientInfo":{"name":"check","version":"1"}}}' \
  http://localhost:3000/mcp
```

A tunnel container joins with the same `--network` option. Start it again whenever
the MCP container was replaced. The real tunnel client has not been tested this way.

For a public HTTPS deployment, add an explicit Traefik route to /mcp and configure
OpenAI-compatible authentication before exposing it.
