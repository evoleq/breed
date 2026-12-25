# SMA-475 deployment review before the first turn

**2026-12-19 · BLOCKED · solawi-bid / SMA-475 · revision 0 · REVIEWER_PLAN**

The status service is available. The only identified Pilot deployment
uses an older build and the Docker sandbox that previously failed to
launch. No matching version 9 report exists for that deployment. The
[reference trial](failure-handling.md) remains valid for its disposable
guests. No live role, model call, login, claim, approval or migration was
performed. There is no new live preflight exit code.

## Follow-up measurement

The [synthetic REVIEWER_PLAN rehearsal](reviewer-plan-rehearsal.md)
completed the next experiment described below. The live decision remains
blocked pending evidence for the intended deployment.

A [subsequent two-boot trial](reviewer-plan-operations.md) exercised the
installed MCP software, durable test storage and resource containment.
The operator selected a local baseline and deferred the second machine.
The dedicated login inventory reported no session.

## Smallest useful next step

Prepare a repeatable, isolated rehearsal of **REVIEWER_PLAN only**.
Use the same reviewed Breed revision for the Pilot and preflight, with
synthetic mission data, a local test service and temporary test keys.
Start with a deployment that supports the [required isolation](../portable-execution.md).
Use the intended mount layout and an approved, reproducible source pin.
No host shares, real journal, login volume or privileged fallback are
needed. The implementation and review phases remain separate decisions.

First verify the configuration without starting a worker or opening a
mission store. A valid sample should bind the project, contract, exact
commit, execution settings, signed authority and tool digests. Remove or
change each binding in turn and check that the proposed operator procedure
stops before dispatch. Current Pilot parsing alone cannot enforce this.
Then exercise the target sandbox with the ordinary synthetic preflight.
Retain the report, input digests and evidence for the differences below.
This rehearsal can be built independently of Docker, KVM and any developer
home directory.

## Findings and closure criteria

| Area | Observed | Required before relying on this deployment |
| --- | --- | --- |
| Mission and store | MCP returned `STATUS` for the reviewer, with no pending action requiring a response. Two engines have separate volumes with the same project and volume names. Only the native engine serves the active instance. | Identify that store explicitly. Prove status, lock, replay and restart continuity with the proposed Pilot on disposable state. Rehearse any cutover before moving real state. Never run two independent copies as the authority. |
| Runtime | The [previous probe](sma-475-sandbox.md) exited 1 during namespace creation. The native engine still reports runc, built-in seccomp and AppArmor. The available Pilot image corresponds to the old `132accf` trial. | Use a supported isolation boundary and matching, pinned Pilot and verifier artifacts. Require the candidate to pass without weakening security settings. A rebuild alone does not establish namespace support. |
| Workspaces | The project checkout was clean and two commits ahead of its remote branch. The prior execution mount is empty. Pilot work and Codex volumes exist. Their contents were deliberately left uninspected. | Confirm the intended commit and make it available through a trusted source. Provision a separate repository and workspace root. Verify the detached reviewer pin and a separate available implementation branch before its use. Do not mount the human checkout. |
| Role configuration | Neither the generated file nor the prior execution directory supplies the eight worker settings. The older Codex executable binding matches the reference digest. | Pin the model, both project-owned instructions and executable. Supply the repository, workspace root, base commit and implementation branch. Resolve them in the target. Verify the installed files and access rules. |
| Authority | The actual four-field mission configuration selects the legacy unsigned path in the candidate Pilot. The VM used disposable signers. | Establish trusted mission settings with `ED25519_V1`, distinct human and verifier public keys and an independent artifact verification procedure for `solawi-bid-alpha-v1`. Protect configuration selection and direct operator access. |
| Network and secrets | The trial tested denied IPv4 loopback access by sandbox commands. The rendered Pilot has a default network. Provider and quota access were never exercised. | Specify the trusted client routes and permitted operations. Demonstrate them with a local double. Verify role denial of those routes, credentials, other private state and control sockets under the deployed layout. |
| Process lifetime | Both paths share the 8 MiB cap. The probe observes a stdout overflow with a session helper and a 9-second timeout. The Pilot launches directly with a 600-second default. The rendered service sets no explicit CPU, memory or PID limits. | Establish effective bounds at the deployment level. Verify timeout, cancellation and descendant cleanup or quarantine on the intended launch path. Document uncertain-effect recovery. |
| Acceptance | The Pilot does not consume preflight reports. The runner persists a claim before workspace acquisition and the quota check. The scratch refusal happens later, before the workload. | Verify the report and candidate bindings before any live claim. Demonstrate refusal of stale or mismatched evidence. Repeat on a second clean deployment and obtain separate authorization for the phase. |

## Inspection log

1. Read `breed_status` and recorded the mission above. Verified that the
   clean separate Breed checkout and GitHub branch
   `experiment/local-pilot-roles` both pointed to
   `2112918ee6b439f5e2bb435470ccbf36e1c371d3`. Reviewed the
   [execution contract](../portable-execution.md), original sandbox
   findings and [reference reports](failure-handling-results.jsonl).
2. The initial local Docker query was denied by the inspection sandbox.
   Repeated only read operations with socket access. Corrected an inspect
   template that assumed bind mounts always have volume names. Neither
   error was a new Bubblewrap measurement. Compared engine versions,
   container states, immutable image IDs, mount metadata and security
   options. No container was created, restarted or entered.
3. Native Docker 27.3.1 had one running status container. On the default
   Docker 29.10.0 engine the matching status container had exited. Both used
   the same alpha status image, with different configuration bind sources
   and separate state volumes. The native status container had a read-only
   root and configuration, all capabilities dropped, no-new-privileges,
   docker-default and a writable state volume. These describe the status
   container. No running Pilot was observed.
4. Compared the active mounted configuration checksum with the generated
   project file. Both matched. The project declaration and parser agreed
   on project, mission and verification contract. The candidate Pilot
   assigns the verifier identity `verifier` and requires code review. The runtime directory follows the project and
   mission layout. The [generator](../../gradle-plugin/src/main/java/org/evoleq/breed/gradle/WriteBreedPilotConfig.java)
   emits only project, mission, contract and runtime directory. Preserve
   these values when provisioning trusted signed settings. Editing a
   transient generated file by hand would be lost on regeneration.
5. Compared the project checkout and remote using Git status, revision
   counts and a read-only remote ref query. The observed local
   `sma-475/implementation` tip was
   `d03ea1996c128e751d858cbe8d479ac59f477b45`. The published branch tip was
   `3b38f4931cfaa1ecfbaa9f5e630c1d6c75cc6d24`. Neither was selected as
   the approved baseline. No project commit or branch was changed.
6. Rendered [Compose](../../compose.pilot.yaml) offline using the previous
   probe bindings. The rendered development status tag differs from the
   running alpha image. The Pilot definition shares a logical state volume
   within one engine and adds separate work and authentication volumes.
   Its previous runner directory lacks `execution.properties` and the
   role instruction files. The [Dockerfile](../../Dockerfile) builds the
   Pilot and MCP distributions. It does not install preflight in the Pilot
   image. The [Compose workflow](../../.github/workflows/verify-mcp-compose.yml)
   uses a scripted Codex fixture for its handoff check.
7. Loaded the generated file with the candidate
   [PilotConfiguration](../../pilot/src/main/kotlin/org/evoleq/breed/pilot/PilotConfiguration.kt)
   on Java 21, using a test store that throws on any transaction. No
   transaction occurred. All eight execution settings were absent. Loading
   the old execution path raised `NoSuchFileException`. A temporary file
   containing only `authorityMode` was rejected as an unsupported execution
   setting. All eight synthetic worker values parsed together and preserved
   the mission identity. Signed mode remained off. This checks parsing
   only. See [signed settings](../runner.md#signed-approvals-and-verification).
8. Matched the installed Pilot image ID with the prior build log. Compared
   the previous exported image with the guest distribution. Bubblewrap
   matched the reference pin, while the Pilot, Runner and Codex adapter
   JARs differed. The prior separately bound Codex CLI matched. Checked
   the active MCP Runner library without accessing journal files.
   Its `FileMissionStore`, `Snapshot`, `Runner` and `OutputKt` classes
   matched the reference class bytes. Its library lacks `SignedAuthority`
   and `BoundedProcess`. Status reads require neither. Class equality
   alone does not prove cross-process durability or authorize migration.
9. Compared the [Pilot entry point](../../pilot/src/main/kotlin/org/evoleq/breed/pilot/Main.kt),
   [runner](../../runner/src/main/kotlin/org/evoleq/breed/runner/Runner.kt),
   [Codex adapter](../../codex/src/main/kotlin/org/evoleq/breed/codex/CodexEnvironment.kt),
   [quota check](../../codex/src/main/kotlin/org/evoleq/breed/codex/CodexQuotaProbe.kt)
   and [limit probe](../../preflight/src/main/kotlin/org/evoleq/breed/preflight/LinuxLimits.kt).
   The offline launcher uses `codex sandbox`. A real turn uses `codex exec`
   and the trusted account probe can run first. The signed test uses
   temporary keys. The deployment fingerprint covers the probe JSON,
   not the Pilot distribution, project baseline, model, instructions,
   trusted key assignments or real mount configuration. Record those
   inputs separately and invalidate acceptance when they change.
10. Rechecked the standard planning configuration digest and all its
    executable pins against the stored report. Compared the guest Pilot
    libraries with the candidate build and repeated the archived matrix
    comparison. Exit 0 confirmed agreement for 33 rows, with 11 passes
    and 22 expected blocks. Both guest configurations ran on one physical
    machine. The target environment and a second host remain unverified.
11. Repeated the status and project worktree checks. Validated the rendered
    Compose definition, local documentation links and JSON examples.
    Excluded local paths, daemon addresses, key material and raw inspection
    output from the review.

## Evidence identifiers

| Artifact | SHA-256 |
| --- | --- |
| Active alpha MCP image ID | `1a3074b80bed0b9c3a6d10daa0c74a4bfdf287d2acdff3c65f1c0c2db26f0a39` |
| Active generated mission configuration | `93ee90b0aa6035fa31796419b1fe7280c726df9734d5148271c56d6ff4a705b8` |
| Previous local Pilot image ID | `b713fe25b54dd655762f9c46ee8c546112aca780383cce9090c60ed27d0f9902` |
| Reference Pilot JAR | `667b6a65205183967875a9ba846f018d8b1ac5e16cd3a6d356619e48d63b331c` |

Image IDs identify the inspected local images. Use verified distribution
digests when preparing another system.

## Repeat without starting a role

Use the [portable checklist](../deployment-review.md). In a Docker-based
deployment, set the endpoint, project, status container and input files
locally. Run these read-only checks from the reviewed Breed checkout.
Keep rendered configuration and raw inspection output private.

```sh
set -eo pipefail
git rev-parse HEAD
git ls-remote --exit-code origin refs/heads/experiment/local-pilot-roles
git -C "$PROJECT_CHECKOUT" --no-optional-locks status --short --branch
git -C "$PROJECT_CHECKOUT" rev-parse HEAD
git -C "$PROJECT_CHECKOUT" ls-remote --exit-code origin "$PROJECT_REF"
docker --host "$ENDPOINT" ps -a --filter "label=com.docker.compose.project=$PROJECT"
docker --host "$ENDPOINT" volume ls --filter "label=com.docker.compose.project=$PROJECT"
docker --host "$ENDPOINT" inspect --format '{{.Image}} {{.State.Status}} {{.Config.User}}' "$STATUS_CONTAINER"
docker --host "$ENDPOINT" container cp "$STATUS_CONTAINER:/config/pilot.properties" - | tar -xO | sha256sum
sha256sum "$GENERATED_CONFIG"
docker compose -p "$PROJECT" --env-file "$PROBE_ENV" -f compose.yaml -f compose.pilot.yaml --profile pilot config --quiet
python3 scripts/check-workspace-results.py --probe-version 9 docs/experiments/failure-handling-results.jsonl
```

For a binding comparison use `config --format json` locally and inspect
only the relevant fields. Repeat inventory per engine. Other runtimes
can supply equivalent observations without Docker. The status at the
end of inspection remained revision 0, `REVIEWER_PLAN`, next actor
`REVIEWER`. No live state or execution configuration was changed.
