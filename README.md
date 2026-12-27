# Breed — Compositional Agent Evolution

A small, provider-independent library for project-owned human–AI cooperation. An agent's role, local context, capabilities and environment belong to the adopting project. GitHub, Jira, MCP, local processes and runners are optional boundaries, never dependencies of the kernel. Craigory remains independent; its integration contract is deliberately open.

Contributors and agents must follow the [Breed CSA policy](docs/csa-policy.md) during planning, implementation and independent review.

See the [interactive UI mission template](docs/interactive-ui-mission.md) for owner-guided refinement and [live Showcases from workflow tests](docs/interactive-ui-mission.md#workflow-tests-and-showcases).

## First vertical slice

- `core`: pure event-driven evolution of one cooperation, with independently prepared plans, human approval, bounded dialogue, escalation, review, evidence references, idempotent event replay and revocation.
- `workflow`: phase-specific task projection and a pure in-memory simulation of agent handoffs.
- `runner`: project-owned execution boundary, local subprocess adapter, persistent mission journal and durable dispatch claims. See [runner integration](docs/runner.md).
- `formalization-lean`: abstract phase and authorization model (previous commit verified in Lean; Kotlin refinement not proven).

The first protocol is a reference workflow, not a universal fixed topology. There is no global scheduler. Future protocols should compose local transitions and define synchronization/ownership explicitly. A local mission can have a logically authoritative event history without a centrally hosted service.

## Test locally

With a JDK and Kotlin compiler available:

```sh
bash scripts/test-kotlin.sh
```

Gradle (JDK 21, Gradle 8.14.3 or compatible; wrapper not yet included): `gradle check`.

Lean (install the pinned toolchain with elan):

```sh
cd formalization-lean
lake build
```

Kotlin scenarios are executable without external dependencies. Gradle and Lean verification must still be run on a host with those tools. Kotlin and Lean are not yet proven equivalent. The first core uses Kotlin types directly; integration with released Evoleq/Toolkit artifacts is a future slice, not a claimed dependency.

## Local pilot

See [pilot entry point](docs/runner.md#local-pilot-entry-point) to inspect, run or resume a persisted mission from the command line.

The [Bees ’n’ Drones MCP pilot](docs/bees-n-drones-mcp.md) lets IntelliJ agents
read the same mission status from a local Breed container.

## Adopt in another project

See [project integration](docs/integration.md). Breed is a library, not a central service. Project-specific prompts, roles, approvals, configuration, CI, credentials and execution environments remain with the adopting project. The current slice can be included as a Gradle composite build; published modules and a language-independent CLI are planned, not available releases.

## Effect boundaries / next slice

The simulator is **not** a production runner. The new runner module supplies local durable claims, result persistence and a bounded subprocess boundary. Before connecting live agents, add authenticated participant mapping, external sandbox/capability enforcement, explicit uncertain-effect reconciliation and cross-mission resource locks. Role tags alone do not authenticate humans. Evidence references are structural claims, not independently verified test results. Turn budgets limit modeled turns, not actual money or compute.

A project can run a cooperation pipeline independently of its verification pipeline. An agent requests work and returns evidence; a CI adapter later delivers a verification receipt bound to the exact repository revision and approved verification policy. A failed receipt can open a correction task; a passing receipt may enable independent review and a final human decision. Green alone must not trigger merge, deployment, ticket closure, or bypass a required approval. The independent verification-receipt event and real CI adapters are **not implemented in this slice**. No long-running paid runner is required while waiting for a human or external result.

Neither GitHub nor any other provider is required. GitHub-hosted and self-hosted runners, local subprocesses, or another CI system can implement the same contract. MCP exposes tools; an agent runner executes an agent; a transport delivers messages; these are distinct boundaries.

`.github/workflows/verify.yml` is an optional verification example, not part of the cooperation kernel and not a live agent workflow. The initial Kotlin CI job passed; the initial Lean job failed during setup because the manifest was missing. The subsequent runner commit 32b55bd7 passed both Kotlin and Lean CI. See [explicit agent and runner output](docs/output-contract.md) for the output contract; its tests run as part of `gradle check` in the workflow's Kotlin job.

## Managed workspaces

Additional agent checkouts belong under a project-configured workspace root, grouped by project, mission and participant. See [workspace management](docs/workspaces.md) for the Git worktree adapter and lifecycle limits.
