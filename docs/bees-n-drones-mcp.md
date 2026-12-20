# Breed MCP pilot

Bees ’n’ Drones generates `build/breed/pilot.properties` from the consuming
project's `breed { … }` configuration. Breed reads that file in the container
and keeps the mission journal in the `breed-data` volume. The existing pilot
and the MCP adapter use the same mission and verification contract.

## Use a project's generated configuration

Run `writeBreedPilotConfig` from the consuming project's Gradle window in
IntelliJ. From the Breed checkout, start Compose with the absolute path to the
generated file:

```sh
BREED_PILOT_CONFIG=/absolute/path/to/project/build/breed/pilot.properties docker compose up --build -d
```

Compose exposes `http://127.0.0.1:8740/mcp` on the local machine. Add that URL
as a Streamable HTTP MCP server in IntelliJ. In AI Assistant, enable passing
custom MCP servers to the selected agent. In Air, add the URL to the shared
MCP servers and start a fresh session. Ask Codex and Junie to call
`breed_status`. Compare the project, mission, revision, phase and next action.
[AI Assistant MCP settings](https://www.jetbrains.com/help/ai-assistant/mcp.html) ·
[Air MCP settings](https://junie.jetbrains.com/docs/junie-cli-mcp-configuration.html#configure-shared-mcp-servers-in-jetbrains-air)

The tool exposes the current action and identifiers for an open decision. The
container runs as an unprivileged user with a read-only configuration mount
and a dedicated writable volume. This pilot serves local native clients and
rejects browser origins. Remote access and tools that dispatch agents or
record decisions need a separate authorization design.

## Use the alpha image

The alpha release workflow publishes `ghcr.io/evoleq/breed:0.1.0-alpha.1` after
the Compose verification and checks the registry download. Use the same
Compose file with `BREED_MCP_IMAGE` pointing to the release tag or its digest.
When starting from a registry image, select the image and start without a
local build. The generated pilot configuration and its state volume are the
same as in the build-based setup.

## Run independent instances on one host

The published host port defaults to 8740. Set `BREED_MCP_PORT` to a free
host port for an additional instance; the internal container port stays 8740
and the host binding stays on loopback. Keep the existing instance's Compose
project name unchanged to preserve its volume and journal.

For a new instance, use a distinct Compose project name and its own generated
pilot configuration (with its own project/mission and runtime directory):

```sh
BREED_MCP_PORT=8741 \
BREED_MCP_IMAGE=ghcr.io/evoleq/breed:0.1.0-alpha.1 \
BREED_PILOT_CONFIG=/absolute/path/to/other/project/build/breed/pilot.properties \
docker compose -p breed-lab up --no-build -d
```

Register `http://127.0.0.1:8741/mcp` as a separate MCP server. Check
`breed_status` on both endpoints and verify their project and mission IDs.
Compose project names scope the named volumes independently. Never reuse
another mission's state, implementation worktree or private configuration.
Keep the same project name for subsequent restarts; do not remove its volume
unless explicitly intending to discard its persisted history. Use the same
Docker engine as the existing deployment where appropriate.

This is independent status-server deployment, not concurrent agent execution
coordination. Before live agent dispatch, each mission needs its own verified
execution configuration and preflight; shared quotas and resources remain
the operator's responsibility.

## Build verification

The Compose job in **Verify Breed** resolves the versioned plugin from a
temporary Maven repository using a separate Gradle build. It checks MCP
initialization, tool discovery, status and HTTP restrictions. It then records a
test event through the existing pilot and checks that revision again after
replacing the container with the same volume.
