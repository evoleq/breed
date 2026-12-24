# MCP adapter deployment

The adapter deliberately has no Traefik labels. The initial deployment target is
Secure MCP Tunnel, so the MCP server remains private on the existing proxy network.

It requires one secret:
- /run/secrets/bridge-token — the same operator token accepted by the gateway.

No private key is mounted here. The tunnel client or other trusted ingress is the
only component that should reach port 3000.

Before deployment, run the standard Bridge and MCP tests, then use MCP Inspector.
For a public HTTPS deployment, add an explicit Traefik route to /mcp and configure
OpenAI-compatible authentication before exposing it.
