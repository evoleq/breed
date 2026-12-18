# Portable execution environments

This document defines acceptance criteria for running Breed roles across
deployments. The project owns the policy and the execution environment.
Breed's [runner](runner.md) already supports project-supplied `Environment`
implementations and durable dispatch claims. The preflight checks and reports
below are requirements for deployments. Breed does not yet provide a common
preflight command or enforce these checks automatically.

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
| Recovery | In a disposable store, simulate an interrupted dispatch. Restart preserves the claim and refuses duplicate execution. A stale result cannot advance the mission. |
| Failure handling | Remove one required capability from the fixture. The launcher reports the missing capability before starting the workload and never retries with a weaker policy. |

Record a redacted report with the policy and probe versions, adapter and
tool identities, platform capabilities, effective configuration fingerprint,
phase, time, expected and observed results, and overall outcome. Keep secrets
and private file contents out of the report. Require every applicable check
to pass. A missing result, unsupported prerequisite or inconclusive denial
blocks dispatch. A launcher exit code alone is insufficient.

## When to rely on the result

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
isolation check on one machine. Cross-deployment reproduction and the
remaining controls are still open.
