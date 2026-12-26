# MCP adapter deployment

The adapter deliberately has no Traefik labels. The initial deployment target is
Secure MCP Tunnel.

MCP has no login of its own: whoever reaches port 3000 can trigger a ping with the
stored gateway token. It therefore runs in its own network, never in the ingress
network. Only the gateway, this service and the tunnel may join it.

```sh
docker network create bridge-mcp
export BRIDGE_MCP_NETWORK=bridge-mcp
docker compose -p bridge-gateway -f bridge/deploy/compose.gateway.yaml \
  -f bridge-mcp/deploy/compose.gateway.yaml --profile ingress up -d
docker compose -p bridge-mcp -f bridge-mcp/deploy/compose.yaml up -d
```

The gateway also needs the settings from its [own guide](../../bridge/deploy/README.md).
Every container in the MCP network can reach port 8080 of the gateway, which still
requires the token.

It requires one secret:
- /run/secrets/bridge-token — the same operator token accepted by the gateway.

No private key is mounted here.

Before deployment, run the standard Bridge and MCP tests, then use MCP Inspector.
For a public HTTPS deployment, add an explicit Traefik route to /mcp and configure
OpenAI-compatible authentication before exposing it.
