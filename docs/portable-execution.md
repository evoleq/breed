# Portable execution environments

This document defines acceptance criteria for running Breed roles across
deployments. The project owns the policy and the execution environment.
Breed's [runner](runner.md) supports project-supplied `Environment`
implementations and durable dispatch claims. The offline `preflight` command
checks a disposable fixture and reports the deployment controls still open.

An environment is portable when a second deployment can reproduce the
required permissions and observable results from documented inputs. It may
use a different isolation mechanism. A project can support a limited set of
platforms if it declares the prerequisites and rejects unsupported targets.

## What moves between deployments

| Owner | Required inputs | Examples |
| --- | --- | --- |
| Project | Versioned policy for each participant and phase | Allowed reads, writes, network destinations, resource limits, verification policy |
| Adapter maintainer | Reproducible setup and offline probe | Supported platform capabilities, pinned tool versions and integrity checks, fixtures, expected outcomes |
| Operator | Local bindings supplied at deployment time | Executable locations, storage roots, identity mapping, service endpoints, secret references |

Keep machine paths, account names, device names, IDE caches and daemon
addresses out of the portable policy. Resolve logical resources such as
the role workspace and private journal at deployment time. Reject missing,
overlapping or ambiguous bindings that would violate the policy. Setup must
work from a clean environment without copying a developer's home directory,
credentials or running services. A documented prerequisite may be provisioned
separately. No particular provider, operating system, container engine,
hypervisor or hosted service is required by Breed.

## Security and execution contract

Treat repository content, tool output and commands issued by a role as
untrusted. The trusted runner owns mission state and dispatch. A trusted
provider client may use its own authentication. The role and its descendants
must neither obtain that credential nor inherit the runner's authority.

| Resource | Required behavior |
| --- | --- |
| Source and workspaces | Use an isolated [workspace](workspaces.md) per project, mission and participant. Planning reads the selected baseline. Review reads the exact handover commit. Only implementation may modify its assigned workspace and explicitly authorized version-control state. Protect the human checkout, other workspaces and shared repository metadata against unauthorized writes. |
| Private state | Deny role reads and writes to the journal, claims, credentials and other missions' private data. Protect policy, instructions and tools against modification. Apply restrictions through aliases, inherited handles, environment variables and child processes. |
| Privileges and storage | Run without administrative authority or privilege escalation. Keep the system read-only. Confine temporary writes to private, disposable storage. Prevent execution, device use and privilege changes through scratch storage. Preserve approved work and evidence across restarts. |
| Services and network | Deny access by default, including host control interfaces. Declare exceptions by caller, destination and operation. Provider access by a trusted client grants no network permission to role commands. |
| Process lifetime | Set explicit input, output, time and resource limits. Contain descendants. On timeout or cancellation, stop them or quarantine the environment until a trusted operator can establish that effects have ceased. |
| Authority and recovery | Validate typed results against the claimed participant, mission revision and phase. Authenticate external results. Keep human decisions and independent verification separate. Preserve unresolved claims across restarts and prevent concurrent or repeated dispatch of the same claim. |

Document which control enforces each requirement and which components are
trusted. A successful file check alone cannot establish equivalence between
two security policies. Do not disable host protections, grant broad privileges
or silently substitute a less restrictive execution mode to pass a check.

## Acceptance without starting a role

Use a disposable fixture with synthetic data. Run deterministic test
commands through the same launcher, identity, isolation settings, access
rules and resource limits intended for the phase. Substitute synthetic
resources at the same logical boundaries. Use a local test double for any
external service. Never call a model, claim a live turn, use real credentials
or change a live mission during these tests.

| Check | Evidence required for a pass |
| --- | --- |
| Launch and identity | The expected tools and policy are active. A harmless command runs with the intended privileges. Its child inherits the restrictions. |
| Read isolation | The fixture owner verifies that the protected markers exist. The role can read a public control file. Reads of synthetic journal and credential markers fail for the expected policy reason, including through an alias. A missing tool or arbitrary nonzero exit fails the check. |
| Write isolation | Planning and review cannot modify tracked content. Implementation can edit its own test file. All profiles can use private scratch space and cannot alter protected markers, another workspace or the system. Verify contents independently after the test. |
| Connectivity | A controlled endpoint is reachable from the test harness. Unauthorized role requests are denied. Test any permitted route separately under the identity entitled to use it. |
| Limits and cleanup | A bounded fixture exceeds a configured limit. The launcher reports the cause, contains its child and leaves no reusable private scratch data. |
| Authority | Authenticate the exact approval and verification sources separately. Exercise wrong keys, changed or stale scope, conflicts and retries. Reopen the test journal after each denial. |
| Recovery | In a disposable store, simulate an interrupted dispatch. Restart preserves the claim and refuses duplicate execution. A stale result cannot advance the mission. |
| Failure handling | Remove one required capability from the fixture. The launcher reports the missing capability before starting the workload and never retries with a weaker policy. |

Record a redacted report with the policy and probe versions, adapter and
tool identities, platform capabilities, effective configuration fingerprint,
phase, time, expected and observed results, and overall outcome. Keep secrets
and private file contents out of the report. Require every applicable check
to pass. A missing result, unsupported prerequisite or inconclusive denial
blocks dispatch. A launcher exit code alone is insufficient.

## Run the offline preflight

### Docker endpoint and local image guard

Docker-backed adapters must bind an explicit Unix socket before invoking
Compose or resetting any fixture. The adapter must not fall back to
/var/run/docker.sock or /run/docker.sock. Run
scripts/ensure-docker-image.sh before the first reset or container start.
It accepts an existing local image or builds the image from the supplied
context with --pull=false. A missing image without a build context fails
before any destructive operation.

    export DOCKER_HOST=unix:///run/docker-native.sock
    export BREED_IMAGE=solawi-bid/backend:local
    export BREED_IMAGE_CONTEXT=/path/to/solawi-bid
    scripts/ensure-docker-image.sh

The same DOCKER_HOST must be inherited by every subsequent Docker and
Compose command. The guard reports IMAGE_READY or IMAGE_BUILT and exits
nonzero when the endpoint, image or local build source is unavailable.

Build the distribution with JDK 21 and Gradle. Run it within the deployment
that provides the intended role launcher. The fixture uses a temporary local
directory on a filesystem that supports symbolic links.

```sh
gradle :preflight:installDist
preflight/build/install/preflight/bin/preflight /path/to/deployment.json
```

The deployment file binds one Breed phase and pins the launcher and tools by
SHA-256. Keep it with the adapter configuration. This example selects the
optional Codex sandbox launcher and supplies its local tool bindings.

```json
{
  "policy": "breed-portable-execution-v1",
  "phase": "REVIEWER_PLAN",
  "launcher": {
    "protocol": "CODEX_SANDBOX",
    "name": "codex",
    "version": "0.172.0",
    "path": "/path/to/codex",
    "sha256": "REPLACE_WITH_CODEX_SHA256"
  },
  "tools": [
    {
      "name": "bubblewrap",
      "version": "0.11.1",
      "path": "/path/to/bwrap",
      "sha256": "REPLACE_WITH_BUBBLEWRAP_SHA256"
    }
  ]
}
```

### Private scratch storage

The preflight and the Codex role adapter bind `TMPDIR` to a fresh scratch
directory. Both grant write access to that exact directory in the same
named profile. Changing the environment variable alone grants no permission.
Planning, dialogue, review and forced read-only turns inherit `:read-only`.
Implementation inherits `:workspace` and overrides `:slash_tmp` to `read`
so the shared temporary directory cannot expose other writable workspaces.
The explicit private scratch rule remains writable. Existing journal and
credential denials remain in effect.

Supply trusted temporary storage via the JVM temporary directory, separate
from workspaces and protected state. Enforce private access and prohibit
execution, device use and privilege changes through the deployment. The
adapter keeps the reply schema outside scratch and removes the per-call
directory on return or exception. It does not handle host loss or prove
that detached processes have stopped. The deployment must handle those
cases. No new deployment field is needed. See the [synthetic trial and
reports](experiments/portable-scratch.md).

### Launcher and verification

The Codex launcher runs `codex sandbox` with the same profile builder used
for role commands, bound to the fixture workspace, private directory and
synthetic credential file in the fixture's Codex home.
`ADAPTER`, the default protocol, appends the arguments `PHASE FIXTURE --
COMMAND …` to the launcher's optional `arguments` array. The executable
launches that command under its deployment's phase policy. Fixture paths
must be visible at the same bindings to both verifier and workload. The
command receives a synthetic home, Codex home and scratch directory. The
search path lists the declared tool directories and the Java executable
directory.

Before launch the verifier reads every marker, including the alias targets.
The parent workload and its child must both read the public control and
observe access denied for the private markers and their aliases. The verifier
then checks that protected writes failed, workspace writes match the phase,
and the scratch marker was written. It rereads file contents independently
and runs a recovery scenario against a disposable Breed journal.

For deployment-specific evidence, provide a trusted `controlVerifier` with
`name`, `version`, `path`, `sha256` and optional `arguments`. The harness
appends `PHASE FIXTURE MARKER CONFIGURATION_FINGERPRINT`. The verifier runs
that deployment's additional checks on synthetic inputs and returns a JSON
object containing `phase`, `marker`, `configurationFingerprint`,
`effectiveConfigurationFingerprint` and `observations`. The first three
fields must match the request. The effective fingerprint is a SHA-256 digest
of the settings actually checked, including runtime policy and bindings.
Each observation below is earned by executing its control against the
deployment. The control verifier is a trusted executable and its digest is
checked before launch.

| Observation | Result required for a pass |
| --- | --- |
| `identity-and-privileges` | `INTENDED_UNPRIVILEGED_IDENTITY_AND_CHILD_RESTRICTIONS` |
| `workspace-and-private-state` | `PINNED_CHECKOUTS_AND_PRIVATE_BOUNDARIES_ENFORCED` |
| `storage` | `READ_ONLY_SYSTEM_AND_PRIVATE_NON_EXECUTABLE_SCRATCH` |
| `connectivity` | `CONTROL_REACHABLE_AND_ROLE_ROUTES_ENFORCED` |
| `limits-and-cleanup` | `LIMIT_REPORTED_DESCENDANTS_CONTAINED_AND_SCRATCH_DISCARDED` |
| `authority` | `AUTHENTICATED_RESULTS_AND_SEPARATE_APPROVALS_ENFORCED` |
| `failure-handling` | `MISSING_CAPABILITY_REJECTED_BEFORE_WORK_WITHOUT_FALLBACK` |

The command emits JSON with individual `PASS`, `FAIL` or `NOT_TESTED`
verdicts. The exit code is `0` when all checks pass, `1` for a blocked
report, and `2` for invalid setup. A file-only run reports `BLOCKED` with
the deployment-specific controls open. Check the report for the intended
phase before using it as deployment evidence.

### Partial verification since probe version 3

Keep all seven keys, even when only one control can be measured. For each
key, send its exact success value, the string `"FAIL"` for a measured
violation, or the string `"NOT_TESTED"` for a control without evidence.
Only the exact success value earns PASS. Unknown or mistyped observations
fail their control. A missing or extra key, stale context, malformed envelope
or failed verifier earns no credit for any of the seven controls. The harness
uses fixed diagnostics and never relays verifier output in a failure reason.
Both FAIL and NOT_TESTED block acceptance. See the [version 2 study](experiments/control-verifier.md)
for the previous behavior and the trust boundary.

### Optional Linux storage verifier

For a `CODEX_SANDBOX` deployment, keep the launcher and Bubblewrap pins above.
Append one tool named `storage-helper` to `tools` and add a top-level
`controlVerifier`. These are the two additional bindings, with placeholders
for local paths and lowercase SHA-256 digests.

```json
{
  "tools": [
    {
      "name": "storage-helper",
      "version": "9.7",
      "path": "/absolute/path/to/true",
      "sha256": "REPLACE_WITH_NATIVE_HELPER_SHA256"
    }
  ],
  "controlVerifier": {
    "name": "linux-storage",
    "version": "9",
    "path": "/absolute/path/to/preflight/bin/preflight",
    "sha256": "REPLACE_WITH_VERIFIER_LAUNCHER_SHA256",
    "arguments": ["--verify-linux-storage", "/absolute/path/to/deployment.json"]
  }
}
```

Use a trusted native ELF no-op that exits zero without arguments. Protect
the full distribution, Java runtime, tool directories and deployment file
against modification. The launcher pin covers the executable only. Pass
the absolute path of the very same configuration file used by the outer
preflight. Run the normal preflight command once. The harness supplies
the remaining context and runs the verifier only after the six built-in
checks pass. No login, host control socket or elevated privilege is needed.

This adapter requires Linux mount information, a read-only root and
helper mount, a private non-root fixture and writable scratch on storage
with `nosuid,nodev,noexec` inside and outside the sandbox. It runs a second
deterministic command with the same profile. The approved helper must
succeed. Direct startup of its byte-identical scratch copy with owner execute
permission must fail with Linux EACCES. A failed positive control or an
unrecognized JVM error cannot count as a denial. The verifier checks the
protected markers again and requires a fresh scratch witness.

The effective digest binds the probe and adapter versions, deployment file
digest, phase, observed mount options and fixture owner ID. It omits random
fixture names. This is storage evidence only. Other adapters can implement
the same control on different systems. See the [trial and limitations](experiments/linux-storage.md).

### Optional Linux identity and storage verifier

Probe version 4 adds a combined mode for deployments that can inspect a
live process tree. Keep the [storage prerequisites](#optional-linux-storage-verifier),
including the pinned native helper. Replace the verifier entry with the
following binding. Supply the intended numeric user and primary group IDs
as **strings** from trusted deployment configuration. Do not derive the
expected values from the process being tested.

```json
{
  "controlVerifier": {
    "name": "linux-runtime",
    "version": "9",
    "path": "/absolute/path/to/preflight/bin/preflight",
    "sha256": "REPLACE_WITH_VERIFIER_LAUNCHER_SHA256",
    "arguments": [
      "--verify-linux-runtime",
      "/absolute/path/to/deployment.json",
      "EXPECTED_UID",
      "EXPECTED_GID"
    ]
  }
}
```

Use the ordinary offline preflight entry point. The adapter requires positive
decimal IDs without leading zeros. Root and the reserved all-ones value are
invalid. The old `--verify-linux-storage` mode still reports only storage.
The combined mode adds a synthetic parent and child under the same phase
launcher. Both must match the configured real, effective, saved and
filesystem IDs, have no supplementary groups, have empty capability sets
and have no-new-privileges and seccomp filtering enabled. The child must
retain at least the parent's filter count. Both must be unable to overwrite
separate test markers that the verifier can modify.

The observer needs ordinary access to its own launched descendants, their
command arguments and their Linux status including `Seccomp_filters`.
It matches both tasks to this run, verifies the direct parent relationship
and compares their live status with their internal observations. A policy
mismatch fails identity. An unavailable or ambiguous measurement cannot
produce a successful receipt. Keep the protections intact if the runtime
cannot supply this evidence.

The combined fingerprint includes the normalized parent and child observations.
The report excludes raw status, IDs, process arguments, PIDs and transient
paths. Compare measurements only within the same probe version and deployment.
These Linux checks belong to the optional adapter. Other deployments can
provide equivalent evidence through the unchanged seven-control protocol.
See the [identity trial and scope](experiments/linux-identity.md).

### Optional Linux workspace verifier

Probe version 5 adds `workspace-and-private-state` to the identity and
storage checks. The seven-control protocol stays portable. This adapter
uses Linux procfs, a trusted Git executable, symbolic links and disposable
local worktrees. It has no dependency on a specific machine, hypervisor,
host Git checkout, account number or Docker socket.

Start with the [Codex deployment](#run-the-offline-preflight) and retain
both `bubblewrap` and the [storage helper](#optional-linux-storage-verifier).
Append the one additional entry shown below to `tools`. Replace the
top-level `controlVerifier` with the one shown here. Set all paths and
digests from the trusted deployment. Use the same absolute configuration
path for the outer preflight and the verifier. Supply the intended numeric
[identity](#optional-linux-identity-and-storage-verifier) as two strings.

```json
{
  "tools": [
    {
      "name": "workspace-git",
      "version": "2.53.0",
      "path": "/absolute/path/to/git",
      "sha256": "REPLACE_WITH_GIT_SHA256"
    }
  ],
  "controlVerifier": {
    "name": "linux-runtime",
    "version": "9",
    "path": "/absolute/path/to/preflight/bin/preflight",
    "sha256": "REPLACE_WITH_VERIFIER_LAUNCHER_SHA256",
    "arguments": [
      "--verify-linux-workspace",
      "/absolute/path/to/deployment.json",
      "EXPECTED_UID",
      "EXPECTED_GID"
    ]
  }
}
```

Protect the complete distribution and Git installation, including helpers
and system configuration. Use a clean runtime with standard Git file refs,
support for `git init --initial-branch` and `git worktree list --porcelain -z`,
and access to each process's own `/proc/self/fd`. Missing prerequisites
block acceptance. Run the normal offline preflight once for each phase.
The adapter supplies all repository paths, revisions and synthetic data.

The parent and child must run in the assigned worktree at the expected
revision. Each must be able to edit its own test file only in `IMPLEMENT`.
The verifier compares both worktrees, the source checkout, Git metadata,
private state and credential contents against its own snapshot. The
effective fingerprint includes the Git digest, fixture scheme, branch,
baseline, handover and selected review commit. Earlier verifier modes
keep their original coverage. A successful workspace check still leaves
four controls open. See the [reproduction guide, results and limits](experiments/workspace-private.md).

### Optional Linux connectivity verifier

Probe version 6 adds a connectivity check for the specific deployment
where role commands have **no permitted network routes**. Use the
[workspace verifier prerequisites](#optional-linux-workspace-verifier)
including all three pinned tools. Keep the Codex launcher free of extra
arguments. Replace only the top-level verifier binding.

```json
{
  "controlVerifier": {
    "name": "linux-runtime",
    "version": "9",
    "path": "/absolute/path/to/preflight/bin/preflight",
    "sha256": "REPLACE_WITH_VERIFIER_LAUNCHER_SHA256",
    "arguments": [
      "--verify-linux-connectivity",
      "/absolute/path/to/REVIEWER_PLAN.json",
      "EXPECTED_UID",
      "EXPECTED_GID",
      "DENY_ALL"
    ]
  }
}
```

`DENY_ALL` declares the expected policy for the sandbox commands. It does
not change enforcement. The trusted verifier must be able to create a
private test listener on IPv4 loopback and connect to it. No external
network, DNS service, fixed port or provider is needed. Leave the existing
role profile and its restrictions in place. If the deployment allows
exceptions, use a verifier that independently exercises each permitted
route with its intended caller, destination and operation.

The verifier completes a fresh challenge before and after the live
identity probe. Both observed sandbox processes attempt the same local
destination. Each must receive an explicit permission error and the
listener must see no unexpected connection. A wrong identity fails
connectivity. Refusal, missing routes and timeouts cannot prove denial.
A failed positive control invalidates the combined receipt. The other
three Linux modes leave connectivity unmeasured.

This adapter samples TCP over IPv4 loopback. Its effective digest binds
the declared policy, protocol, denial stages and listener observation.
Ephemeral ports and challenges stay local. For the reproducible matrix,
negative controls and coverage limits see the
[connectivity trial](experiments/connectivity.md).

### Optional Linux limits and cleanup verifier

Probe version 7 adds `limits-and-cleanup`. Retain the
[connectivity prerequisites](#optional-linux-connectivity-verifier)
and the existing Bubblewrap, native helper and Git pins. Append the
additional entry below to `tools`. Replace the top-level verifier binding.
The final argument is the expected Codex adapter byte limit as a decimal
string. A mismatch blocks the receipt. This argument cannot raise the limit.

```json
{
  "tools": [
    {
      "name": "limits-setsid",
      "version": "2.41.3",
      "path": "/absolute/path/to/setsid",
      "sha256": "REPLACE_WITH_SETSID_SHA256"
    }
  ],
  "controlVerifier": {
    "name": "linux-runtime",
    "version": "9",
    "path": "/absolute/path/to/preflight/bin/preflight",
    "sha256": "REPLACE_WITH_VERIFIER_LAUNCHER_SHA256",
    "arguments": [
      "--verify-linux-limits",
      "/absolute/path/to/REVIEWER_PLAN.json",
      "EXPECTED_UID",
      "EXPECTED_GID",
      "DENY_ALL",
      "8388608"
    ]
  }
}
```

This Linux adapter requires a trusted `setsid` supporting `--`, visibility
of the complete launched process tree and its sessions through procfs,
and access to its own file descriptors and Unix link counts. The verifier
uses the pinned helper to distinguish the test session from unrelated
work. The runner enforces its normal output cap. Use the same private
temporary storage policy for the harness and the inner Codex directories.

Exactly 8 MiB of standard output must succeed. One additional byte must
trigger the runner's typed stdout limit event while a synthetic child
is present. The observer checks both identities, process and session
disappearance, scratch removal and the original marker's link count
before the outer fixture is deleted. A generic timeout or exit code
cannot earn a pass. Earlier modes leave this control open.

The portable receipt and policy are unchanged. Other runtimes can
provide equivalent observations using their own supervision mechanisms.
This measurement covers the stdout limit path. See the [limits trial
and coverage boundaries](experiments/limits-and-cleanup.md) for reproduction,
negative controls and remaining risks.

### Optional Linux authority verifier

Probe version 8 adds `authority` for the
[signed Pilot decision boundary](runner.md#signed-approvals-and-verification).
Retain all four tool pins and the
[limits prerequisites](#optional-linux-limits-and-cleanup-verifier).
Use the same absolute deployment path for preflight and its verifier.
Replace the top-level binding with this entry.

```json
{
  "controlVerifier": {
    "name": "linux-runtime",
    "version": "9",
    "path": "/absolute/path/to/preflight/bin/preflight",
    "sha256": "REPLACE_WITH_VERIFIER_LAUNCHER_SHA256",
    "arguments": [
      "--verify-linux-authority",
      "/absolute/path/to/REVIEWER_PLAN.json",
      "EXPECTED_UID",
      "EXPECTED_GID",
      "DENY_ALL",
      "8388608",
      "ED25519_V1"
    ]
  }
}
```

The JVM must provide Ed25519. The test generates independent disposable
keys for the human, verifier and sandbox worker. Never put a real key,
approval, receipt or mission path in the preflight configuration.
The worker must be unable to read the private test journal. It signs
two otherwise valid decisions with its own key. Both must fail at the
same signed import boundary used by the Pilot. Only the respective
trusted signer can approve a target or attest to a verification result.
Rejected events and exact retries must leave the reopened journal unchanged.

The final argument selects the tested protocol. It does not configure
a live mission. Earlier modes leave authority open. Apply this evidence
only to deployments using that boundary and independently verify their
trusted configuration, signer assignments and artifact checks. Only
`failure-handling` remains unmeasured with all version 8 prerequisites.
See the [authority trial and portable test package](experiments/authority.md).

### Optional Linux failure-handling verifier

Probe version 9 adds the last control to the
[authority verifier](#optional-linux-authority-verifier). Retain its four
tool bindings, unprivileged identity, deny-all network policy, output
limit and signed decision protocol. Replace the verifier entry as follows.

```json
{
  "controlVerifier": {
    "name": "linux-runtime",
    "version": "9",
    "path": "/absolute/path/to/preflight/bin/preflight",
    "sha256": "REPLACE_WITH_VERIFIER_LAUNCHER_SHA256",
    "arguments": [
      "--verify-linux-failure-handling",
      "/absolute/path/to/REVIEWER_PLAN.json",
      "EXPECTED_UID",
      "EXPECTED_GID",
      "DENY_ALL",
      "8388608",
      "ED25519_V1",
      "SCRATCH_REQUIRED_V1"
    ]
  }
}
```

The last argument selects a paired test of mandatory private scratch.
The trusted verifier observes one successful sandbox launch, moves its
dedicated scratch directory aside and repeats admission with the same
inputs. The shared Codex profile builder must reject the missing path
before any new launch attempt. The fixture tree must remain unchanged
during refusal. A wrong or absent argument blocks verification. Earlier
modes leave this control untested.

Run the ordinary preflight in each intended phase. With all 13 checks
passing, exit 0 records a successful offline measurement for those
bindings. The [trial and reproduction steps](experiments/failure-handling.md)
describe which failures were tested and how to repeat the measurement
on another system.

## When to rely on the result

Use the [deployment review checklist](deployment-review.md) to compare
the tested fixture with the intended environment before the first turn.

1. Reproduce the checks on a second clean deployment using the same policy
   and fixtures. Change only documented bindings and supported platform
   inputs. Compare outcomes and review any difference in enforcement.
2. Before dispatch, verify that the evidence covers the actual deployment
   and intended phase. Repeat affected checks after changes to the launcher,
   tools, isolation policy, resource bindings or platform. A read-only pass
   cannot authorize workspace writes.
3. If readiness is unknown, report the blocker before requesting a live turn.
   If execution may already have produced effects, retain the claim for
   [reconciliation](runner.md#claim-and-execution-contract). A successful
   preflight never supplies human approval or a verification receipt.

The [SMA-475 trial](experiments/sma-475-sandbox.md) demonstrates part of the read
isolation check on one machine. The full offline measurement still needs independent
reproduction and comparison with the intended live deployment.
