# Evoleq Bridge MCP

A thin MCP boundary over the already-tested Breed Bridge protocol.

The only exposed tool is bridge_ping(nonce). The tool validates the nonce locally,
then calls the gateway internal /v1/ping endpoint with the gateway operator token.
No mission operation, process execution, file access or model invocation is exposed.

Production MCP transport uses Streamable HTTP at /mcp. The server is intended to
remain private and be reached through Secure MCP Tunnel. A public deployment would
require a stable HTTPS endpoint and appropriate authentication.

Required environment:
BRIDGE_GATEWAY_URL
BRIDGE_GATEWAY_TOKEN_FILE
MCP_PORT (default 3000)
MCP_BIND_HOST (default 0.0.0.0)

Use MCP Inspector against http://localhost:3000/mcp for local protocol testing.
