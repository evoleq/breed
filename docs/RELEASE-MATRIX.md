# Breed Release Matrix

This matrix describes distribution and verification evidence, not a live availability report. Mission completion is distinct from integration, release and deployment.

| Component or channel | Evidence source | Release claim |
| --- | --- | --- |
| Kotlin core, workflow and runner | [Verify workflow](../.github/workflows/verify.yml) | Exact candidate checks; no publication inferred |
| Bees ’n’ Drones Gradle plugin | [Alpha guide](bees-n-drones-alpha.md), [Portal workflow](../.github/workflows/bees-n-drones-portal.yml) | Verify exact plugin version and independent resolution |
| Maven Central artifacts | [Central workflow](../.github/workflows/bees-n-drones-central.yml) | Verify exact published coordinates and consumer resolution |
| Pilot and provider adapters | [Pilot workflow](../.github/workflows/pilot.yml), [host verification](../.github/workflows/verify-pilot-hosts.yml) | Tested host and adapter scope only |
| MCP and Compose | [Compose verification](../.github/workflows/verify-mcp-compose.yml) | Tested configuration only |
| Bridge | [Bridge trial](../.github/workflows/bridge-trial.yml) | Trial evidence, not production readiness |
| Breed Lab | [Lab verification](../.github/workflows/verify-lab.yml) | Candidate checks, no distribution inferred |
| Lean formalization | [Model](../formalization-lean) | Model scope only; implementation equivalence not established |

## Evidence gates

| Stage | Required evidence |
| --- | --- |
| Mission completion | Owner decision bound to the candidate and mission rules |
| Integration | Exact integrated revision and applicable CI |
| Release | Approved distribution scope, version and channel-specific receipt |
| Consumer verification | Independent resolution or installation of exact artifact |
| Deployment | Intended environment and evidence under the [deployment review](deployment-review.md) |

See the [alpha guide](bees-n-drones-alpha.md) for documented plugin versions. Check actual channel receipts before claiming availability. Passing CI does not authorize merge, publication or deployment. This documentation snapshot makes no new historical availability claims. Automated generation is a follow-up.
