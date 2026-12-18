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

## Run the two local roles

The optional [pilot Compose file](../compose.pilot.yaml) adds the existing
Breed pilot to the same Compose project as the MCP status service. Use the same
Docker context, Compose project name and `BREED_PILOT_CONFIG` for both. They
open the same `breed-data` volume. The pilot has separate volumes for its Git
checkout, worktrees and Codex login. It uses a trusted Linux Codex executable
from `BREED_PILOT_CODEX_EXECUTABLE` that supports named permission profiles.
The role sandbox denies shell access to the mission journal and the Codex
credential file.

Set `BREED_PILOT_EXECUTION_DIR` to a directory with `execution.properties`
and the two project-owned role instructions. Keep the Gradle-generated file
as the source of the mission identity and verification contract. For example:

```properties
repository=/var/lib/breed-work/source
workspaceRoot=/var/lib/breed-work/worktrees
baseCommit=REPLACE_WITH_EXACT_BASE_COMMIT
implementationBranch=pilot/example-mission
codexExecutable=/usr/local/bin/codex
model=REPLACE_WITH_PINNED_MODEL
reviewerInstructions=reviewer.md
implementorInstructions=implementor.md
```

Provide a source checkout and an existing implementation branch in the pilot's
work volume. The pilot provisions a detached worktree for the reviewer and a
separate branch worktree for the implementor. Relative paths in
`execution.properties` resolve from that file's directory. The execution file
can set worker configuration. The project, mission, journal location and
verification contract come from the Gradle file.

Build the pilot image and check Codex's Linux sandbox before opening a mission
turn. This probe uses the same container settings as the roles and needs no
ChatGPT login. The command below uses the sandbox interface of Codex 0.172.0.

```sh
compose=(docker compose -p breed-example -f compose.yaml -f compose.pilot.yaml)
"${compose[@]}" build pilot
"${compose[@]}" run --rm -T --entrypoint /bin/sh pilot -es <<'SH'
probe=$(mktemp)
printf 'breed-sandbox-probe\n' > "$probe"
codex -c 'permissions.probe.extends=":read-only"' \
  -c "permissions.probe.filesystem={\"$probe\"=\"deny\"}" \
  sandbox -P probe -- /bin/sh -ec '! grep -Fxq breed-sandbox-probe "$1"' sh "$probe"
SH
```

If the kernel or Docker's security policy prevents the sandbox from starting,
stop before dispatching a role and inspect the sandbox error. The operator can
then authenticate Codex in its dedicated volume and start a read-only run:

```sh
"${compose[@]}" run --rm -T --entrypoint /usr/local/bin/codex pilot login --device-auth
"${compose[@]}" run --rm -T pilot /config/pilot.properties run-read-only
```

The pilot runs ordinary handoffs until a human decision, verification boundary
or blocked effect requires attention. Air reads the resulting phase through
`breed_status`. The trusted operator records human decisions through the
[pilot interface](runner.md#local-pilot-entry-point) and explicitly starts
the next run. A separate scheduler can use `wake-at` and `resume-due` for
quota waits in a write-enabled deployment. During a read-only trial, use
`run-read-only` again once the displayed quota reset is due.

## Build verification

The Compose job in **Verify Breed** resolves the versioned plugin from a
temporary Maven repository using a separate Gradle build. It checks MCP
initialization, tool discovery, status and HTTP restrictions. It then records a
test event through the existing pilot and checks that revision again after
replacing the container with the same volume.
