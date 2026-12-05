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

## Build verification

The Compose job in **Verify Breed** resolves the versioned plugin from a
temporary Maven repository using a separate Gradle build. It checks MCP
initialization, tool discovery, status and HTTP restrictions. It then records a
test event through the existing pilot and checks that revision again after
replacing the container with the same volume.
