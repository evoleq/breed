# Breed Lab roadmap

Planning baseline, 2026-12-21 · [Product goal #14](https://github.com/evoleq/breed/issues/14) · [Lab bootstrap #16](https://github.com/evoleq/breed/issues/16) · [Draft PR #15](https://github.com/evoleq/breed/pull/15)

Breed Lab should let a person see how a process is composed, follow a concrete run and act at a permitted point. Gradle supplies the initial configuration under version control. Lab will also let people edit that configuration visually. Both authoring paths should produce the same validated definition. Breed remains responsible for execution.

## Delivery sequence

Numbers identify planned development missions. They do not indicate that a run was started. Lab 01–03 are earlier issue labels. Independent distribution [#18](https://github.com/evoleq/breed/issues/18) and model selection research [#22](https://github.com/evoleq/breed/issues/22) have separate scopes.

| Mission | Outcome | Evidence required |
| --- | --- | --- |
| [004 · Interactive graph](https://github.com/evoleq/breed/issues/17) | A synthetic cooperation appears as a visible component graph inside the IDEA Tool Window. | One human approval changes the graph only after kernel acceptance. |
| [005 · Local missions](https://github.com/evoleq/breed/issues/23) | Project persisted local runs onto the same graph. | Read-only historical replay first, then a separately authorized active pilot with refresh and reconnect. |
| [006 · Shared process model](https://github.com/evoleq/breed/issues/24) | Define stable identities, typed properties, connections, nesting, authority and versions. | Equivalent definitions round-trip and reproduce a run without changing its history. |
| [007 · Gradle Kotlin DSL](https://github.com/evoleq/breed/issues/25) | Configure several named missions and reusable defaults in one project. | Independent consumer, single-mission compatibility and deterministic export without dispatch. |
| [008 · Visual editing](https://github.com/evoleq/breed/issues/26) | Configure components in the inspector, add roles, bind agents and compose subgraphs. | A reviewed edit validates and reloads through the same model. |
| [009 · Orchestration decision](https://github.com/evoleq/breed/issues/27) | Evaluate sequential and parallel mission composition, joins and recovery. | Document a go/no-go decision before implementing orchestration. |

## Starting point

- The [Gradle extension](https://github.com/evoleq/breed/blob/a1dc77e605244c0c77fb048c964ba54ac2ad85c3/gradle-plugin/src/main/java/org/evoleq/breed/gradle/BreedExtension.java) holds one mission ID, project ID and verification contract ID. The [runner](runner.md) keeps a history per mission.
- In PR #15, [MissionFixture](https://github.com/evoleq/breed/blob/90072f9b0c420d968ce7afa5b3c2c22917d58683/breed-lab/src/main/kotlin/org/evoleq/breed/lab/MissionFixture.kt) already demonstrates kernel replay and an approval preview. The [local adapter](https://github.com/evoleq/breed/blob/90072f9b0c420d968ce7afa5b3c2c22917d58683/breed-lab/src/main/kotlin/org/evoleq/breed/lab/LocalMissions.kt) lists persisted missions and supports two plan gates. The [panel](https://github.com/evoleq/breed/blob/90072f9b0c420d968ce7afa5b3c2c22917d58683/breed-lab/src/main/kotlin/org/evoleq/breed/lab/ui/MissionPanel.kt) displays text and recent notices. These links pin the inspected draft, not an accepted baseline.
- Before 004, record the accepted #16 commit, target IDE, ZIP, checks and installation evidence. Reconcile reproduction notes and [Lab CI paths](https://github.com/evoleq/breed/blob/90072f9b0c420d968ce7afa5b3c2c22917d58683/.github/workflows/verify-lab.yml) with the actual runner and workflow dependencies. An earlier acceptance cannot establish compatibility for a changed candidate.

## Incorporating parallel work

Before planning implementation and again before handover, the reviewer and implementor must check the results of concurrent work against the proposed baseline. Follow [concurrent project evolution](pilot-readiness.md#p1-concurrent-project-evolution).

1. Identify the source mission, branch or PR, its latest result and the exact revision actually reviewed. Include changed contracts, negative findings, unresolved blockers and test evidence. Check for newer results even when a previous run was successful.
2. For 004, reconcile the IDEA host, component projection, fixture, plugin packaging and graphical smoke with [PR #15](https://github.com/evoleq/breed/pull/15). For 005, also check the local adapter, runner, journal compatibility, dispatch state and replay semantics. Include any other parallel work that affects these contracts.
3. In the mission plan, record each relevant result, the affected acceptance criterion, what will be reused or adapted, and how to verify it. Explain any deferral. If a necessary result is pending, keep the affected decision open and continue independent work.
4. If the source changes, review the delta before final acceptance. Resolve conflicts in the isolated candidate, repeat affected tests and attach evidence for the resulting commit. Preserve the original mission records and independent review.

## Mission 004 • See and approve a plan

Open **Breed Lab** in IDEA and select the clearly identified synthetic demo. The graph shows functional components. Phases describe the current execution. A component keeps its identity when its phase changes or a later event revisits it.

```mermaid
flowchart LR
    R(["Reviewer"]) -->|Plan proposed| H(["Human interaction"])
    H -.->|Approve initial plan| I(["Implementor"])
    style H fill:#fff0c2,stroke:#995500,stroke-width:3px,color:#241800
```

This sketch shows revision 1. The solid arrow is an observed handoff. The dashed arrow is a possible handoff of responsibility. It does not claim that a message was delivered or an agent started. A phase list, textual arrows or a static diagram cannot pass the UI gate.

| Action | Observable result |
| --- | --- |
| Open the demo | Reviewer, Human interaction and Implementor are visible. Human interaction is current at `INITIAL_GATE`, revision 1. The next action stays visible. |
| Select the gate or edge | Inspect the proposal, participant, revision and target, or the event behind an observed connection. Selection alone has no effect. |
| Approve once | Submit the displayed target and revision. Only an accepted event makes the second edge observed. At revision 2, `IMPLEMENTOR_PLAN` highlights Implementor. The approval is no longer available. |
| Replay, repeat or reject | Replay reproduces the same graph. A duplicate adds no edge. Stale, invalid and unauthorized commands leave the journal unchanged. Show the outcome and reload the confirmed view. |

### Implementation plan and gates for 004

1. **Plan.** After a separate start decision, freeze the #16 baseline. Use Breed with an independent reviewer and implementor, an isolated worktree and human approval of the plan.
2. **Project.** Extend the existing fixture tests before wiring Compose. Derive an immutable graph from a small explicit fixture topology, accepted events and the current kernel result. Keep stable component and edge IDs separate from event occurrences. Carry labels, status, action references and inspector details as data. Use existing functional abstractions where appropriate.
3. **Render.** Use host-independent Compose content inside the thin IDEA host. Show directed labeled edges, visible selection, zoom, pan and fit. Distinguish current, observed, possible and unknown states with text or shapes as well as color. Verify narrow windows and both IDE themes. The renderer must accept renamed or additional components without branching on specific roles.
4. **Interact.** Offer one typed initial approval through the demo boundary. Keep command handling outside rendering. Never interpret console output, mutate a journal from the UI or infer allowed actions from layout. Keep the demo isolated from local missions and providers.
5. **Verify.** Run deterministic tests, Lab verification and relevant Kotlin and Lean checks on the exact candidate. Install the checksum-verified ZIP in the pinned IDEA build. Capture before/after screenshots and a GUI interaction trace proving selection, approval, and the change in nodes and edges. Record run, SHA, artifact, checksum, versions and reproduction steps. Require independent review and human acceptance.

004 needs only the projection seam. Real mission access, general configuration editors, dynamic role execution, a public DSL and orchestration are separate work.

## Mission 005 • Closed missions and history on demand

The default graph answers what needs attention now. Show the current component, the last relevant handoff, the next action and any unresolved blocker or uncertain effect. A repeated edge may show a count. Selecting it reveals individual events and revisions. Offer the full timeline and replay on demand. Collapsing history must never hide an outstanding decision or discard evidence.

### Historical examples for the first read-only check

| Lab mission | Catalog view | Recorded result | Revision |
| --- | --- | --- | --- |
| 001 | Closed | HALTED | 19 |
| 002 | Closed | HALTED | 58 |
| 003 | Closed | DONE | 13 |

**Closed** groups terminal runs in the UI. Keep the actual outcome and reason visible, including any accepted risk or unresolved effect. Selecting a closed run opens a summary with evidence and the last confirmed handoff. No approval, retry, resume or agent dispatch is available in this view. These examples describe expected projections of authorized local records. Use synthetic equivalents in CI.

### Follow-up proposals

- **Archive.** Start with a reversible catalog filter. Keep archived runs searchable by mission, outcome and date where recorded. Retrieving a run restores visibility and read-only replay at the same revision. It never resumes execution. Keep the entire journal, definition provenance and evidence references intact. Decide separately whether storage migration or automatic retention rules are needed.
- **Retrospective.** Let authorized people append interviews, ratings and notes separately from the execution journal, keyed to the run and reviewed revision with author, date and questionnaire version. Use the [existing interview guide](experiments/first-self-hosted-trial.md#human-interview-after-the-experiment) with open questions before optional ratings. Preserve corrections and distinguish human feedback from inferred observations.
- **Comparison.** Compare selected runs side by side using outcome, human interventions, verification, effort and available [usage data](usage-accounting.md). Show coverage, missing values and differences in task scope. A continuation and its predecessor are related observations, not independent trials. Keep ratings by dimension and avoid an aggregate quality score.

## How the parts fit together

- **Definition.** A process describes functional components and their connections. Services, tools, human gates, verifiers, filters, transformations and whole sub-processes can be nodes. Distinguish role responsibilities, the agents assigned to them and the services they provide. Directed edges can represent communication, data flow, control or dependencies. A composite can expose its own graph on expansion.
- **Authoring.** Gradle and the visual editor share a versioned definition and validation rules. Describe configurable properties with types, constraints, defaults and secret references. Editing creates a reviewable draft. Resolve conflicts explicitly before saving. The interchange format and how edits return to Gradle remain open.
- **Execution.** Each run binds a definition revision to an instance and journal. Breed validates authority, revision and target. Saving a draft does not change a running instance. Any future live change requires explicit authorization and recorded provenance.
- **Projection.** Combine topology with evidence from the selected run. Distinguish possible paths from observed events, including loops, repeated interactions and unknowns. Keep design, execution and read-only replay distinct. Layout preferences do not change execution semantics.

## Multi-mission example for 007–009

A project declares four independently configurable missions. Each may expand into a component graph. The optional links below illustrate a proposal for 009.

```mermaid
flowchart LR
    A["Architecture"] --> B["Backend"]
    A --> F["Frontend"]
    B --> J{"Join"}
    F --> J
    J --> I["Integration"]
```

The DSL should first support named definitions, reusable role defaults, component settings, human gates and per-mission verification contracts. A second decision will determine whether to express sequence, parallelism and join policy in the DSL. Before adopting this, specify what happens when one branch halts, evidence expires, a resource is shared or an effect is uncertain. Gradle should be able to exit after configuration. Durable execution and recovery belong to Breed.
