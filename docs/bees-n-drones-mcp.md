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

## Run independent instances on one host

The published host port defaults to 8740. Set `BREED_MCP_PORT` to a free
host port for an additional instance; the internal container port stays 8740
and the host binding stays on loopback. Keep the existing instance's Compose
project name unchanged to preserve its volume and journal.

For a new instance, use a distinct Compose project name and its own generated
pilot configuration (with its own project/mission and runtime directory):

```sh
BREED_MCP_PORT=8741 \
BREED_PILOT_CONFIG=/absolute/path/to/other/project/build/breed/pilot.properties \
docker compose -p breed-lab up --build -d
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

Use the [offline preflight](portable-execution.md#run-the-offline-preflight)
to check the intended environment with synthetic data before opening a
mission turn. After verifying the report for the intended deployment and
phase, the operator can authenticate Codex in its dedicated volume and
start a read-only run.

```sh
compose=(docker compose -p breed-example -f compose.yaml -f compose.pilot.yaml)
"${compose[@]}" build pilot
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

### Allow the role sandbox

Codex and Claude Code both start a sandbox inside the container. Docker's
default profiles block it. Pass [compose.sandbox.yaml](../compose.sandbox.yaml)
as the last Compose file to allow it. This is a deliberate choice for each
deployment and never applied automatically. It changes three settings:

- [Seccomp](../docker/sandbox-seccomp.json): the Moby default at commit
  `8c7b0d245fcc96dcb12ded02e1c2a976933cda90` plus `clone`, `mount`,
  `pivot_root`, `umount2` and `unshare`.
- [AppArmor](../docker/sandbox-apparmor): the Moby default with mounts allowed.
  It must be loaded on the host first. Otherwise the container does not start.
- `systempaths=unconfined`: Docker no longer masks parts of `/proc` and `/sys`
  in the container. The sandbox needs this to mount its own `/proc`. File
  permissions and the unprivileged user still protect these paths.

This exposes more kernel interfaces to role commands. All capabilities stay
dropped and the container is not privileged. The
[host onboarding](pilot-host-onboarding.md) covers loading and checking both.
A passing host check does not replace the offline preflight for a deployment.

### Use Claude Code for the roles

[compose.claude.yaml](../compose.claude.yaml) runs the same pilot with a pinned
Claude Code release from the image. Use it in place of `compose.pilot.yaml`.
The saved sign-in stays in its own `breed-pilot-claude` volume. In
`execution.properties`, replace the Codex executable and the model:

```properties
provider=claude
claudeExecutable=/usr/local/bin/claude
model=claude-opus-5-6
```

Follow the [host onboarding](pilot-host-onboarding.md) on every machine. It
covers the host check, the work volume, the sign-in and the first run.

To mix providers, pass `compose.pilot.yaml` first and `compose.claude.yaml`
second. Then set the provider and model per role as described in the
[runner guide](runner.md#local-pilot-entry-point).

The image contains Git and a Java runtime, but no project build tools. Role
commands have no network. Verify the candidate outside the pilot.

## Build verification

The Compose job in **Verify Breed** resolves the versioned plugin from a
temporary Maven repository using a separate Gradle build. It checks MCP
initialization, tool discovery, status and HTTP restrictions. It then records a
test event through the existing pilot and checks that revision again after
replacing the container with the same volume.
