# Junie as Breed operator · UI 004.0.b

**Current assignment: C, operator analysis only.** A and B are historical.
The mission reached INITIAL_GATE. Do not repeat earlier dispatches.
Reading this file authorizes no mission transition.

## Source and execution boundaries

| Purpose | Pinned source |
| --- | --- |
| Breed policy, prototype and runner source | [feature/breed-lab-ui-004 at 64fbba0](https://github.com/evoleq/breed/tree/64fbba06e4ac4bdcebacb151487b7c1926d82c50) |
| Completed UI 004.0.a comparison | [ToolKit 7d3fd76](https://github.com/evoleq/toolkit/tree/7d3fd76be95196037e232e0add8650037bf57152/toolkit-serialization/src/commonTest/kotlin/evoleq/toolkit/serialization/graph) |
| UI 004.0.b reviewer input | [ToolKit af08af0](https://github.com/evoleq/toolkit/blob/af08af04de0faf3d42a4336f300b17d2bdcb6ace/docs/plans/GRAPH-MPP.md) on `feature/ui-004-0-b-toolkit-graph`, directly above 004.0.a |
| Installed pilot and single-turn driver | Verify against the private mission's `runner.sha256`. Record hashes independently of the Breed source pin. |

Use the host's private pilot root `~/.local/share/breed-local-pilot`. Let `M` be
`missions/breed-lab-ui-004-0-b` under that root. Preserve the existing local main
checkouts, their untracked files and any concurrent bridge work. Use the independent
Breed repository at `repositories/breed-lab-ui-004` under the pilot root. Read pinned
files with `git -C "$R" show "$PIN:docs/csa-policy.md"` where R is that repository
and PIN is the full Breed SHA above. No checkout, reset, stash, rebase or merge.
The ToolKit SHA in `M/pilot.properties` is the reviewer workspace base.
The Breed source pin is for reference only.

## A · Independent onboarding and preflight (historical assignment)

Act solely as operator. Evaluate the feasibility of each role without assuming its
authority. Use the repository and handoff materials without prior chat history.
Do not start a mission or runtime, dispatch agents, build, test, install, edit
repositories, commit, push or merge. Preserve all prior evidence.

### Read and reconstruct

Read [CSA policy](../csa-policy.md), [runner](../runner.md),
[review evidence](../human-readable-review.md), [usage](../usage-accounting.md),
[roadmap](../breed-lab-roadmap.md), [UI 004](../breed-lab-ui-004.md), the pinned
ToolKit AGENTS.md, docs/ARCHITECTURE.md, docs/MULTIPLATFORM.md and the module plan.
Use the private policy bundle supplied with the mission for the CSA Coding Manifest
0.2, Kotlin guidance and agent brief (book revision a44abc4). Report inaccessible
sources and distinguish the project's binding rules from draft recommendations.

Explain the finite structural model `r : E → List(E)`, opaque identities, ordered
references and external interpretations. Trace a label owner and one failure to
source. Explain how groups differ from nested graphs, how geometry and layout stay
independent, and how local validation composes with global validation. Direct is
provisional. Composed remains a comparison. The second-reply study is deferred.

Apply functional composition, explicit state evolution and effects, locality,
invariants, testability by construction, living documentation and laws before
patterns. Evaluate reader effort, noise, algorithmic and cognitive complexity,
maintenance and the cost of each abstraction. Verify actual ToolKit contracts
before recommending reuse. Compare with a smaller alternative.

### Role and provider assessment

For each role report competence, demonstrated technical access, native integration,
permissions, missing adapters, independence and measurable consumption.

| Role | Required capability |
| --- | --- |
| Operator | Prepare, coordinate, respect human gates, control cost and record evidence. |
| Reviewer | Independently plan, reconstruct code paths, challenge risks and define acceptance. |
| Implementor | Plan jointly, work in isolation, record TDD and corrections, hand over exact code. |
| Verifier | Bind independent checks and artifacts to the candidate through a trusted verification boundary. |

Inspect the actual provider-neutral runner interfaces and Codex coupling. Assess
Junie, Codex, Claude and Copilot integration via CLI, ACP or MCP only where supported.
Address structured replies, tool permissions, isolation, credentials, model and
effort selection, usage, uncertain outcomes and recovery. Keep bridge work separate.
Do not implement adapters. Never accept your own implementation independently or
substitute for a human decision.

### Preflight and report

Inspect local and remote refs, ancestry, dirty state, worktrees, mission inputs,
role files, hashes, pilot availability, earlier receipts, resource headroom and
remaining risks. Do not call pilot status for a fresh mission in A. An absent
runtime and reviewer workspace are expected before first use.

Report in German with source paths, revisions and line ranges. Include integration
status, role matrix, CSA reconstruction, preflight, blockers, recommendations and
the next owner decision. Record context required, files visited, implicit assumptions,
missing information, questions, navigation and opportunities to improve onboarding.
Separate measurements, observations, interpretations and hypotheses.

Keep the private report and English log under `experiments/junie-onboarding-001/`
in the pilot root. The completed files are `preflight-report.md` and
`activity-log.md`. Do not overwrite or publish either.

## B · One independent reviewer plan through INITIAL_GATE (historical)

**Activation requires a new owner instruction explicitly authorizing B, the
mission-specific runtime and reviewer workspace, and one potentially billable
Codex reviewer dispatch.** Junie remains operator. The owner chooses the pinned
Breed source above. No other checkout changes are needed.

1. Read the two private A records and the prepared mission, reviewer instructions,
   policy, pilot properties and wrapper. Keep a fresh private timestamped log under
   `M/protokoll/`. Recheck only volatile facts and essential prerequisites.
   Validate both checksum manifests from M. Verify the pins, clean reviewer input,
   ToolKit branch ancestry, configured executable, existing authentication without
   exposing secrets and the expected read-only model settings. Record free RAM,
   swap, disk and pressure. Stop on material drift, insufficient headroom or access
   failure. Never clean the host, update dependencies or substitute a provider.
2. Check for an existing runtime, workspace, prior claim or another operator.
   If a previous attempt is present, reconcile read-only and report its state.
   Never overwrite or automatically repeat an attempt. A separate failing integration
   such as `breed-sma-475` is relevant only if a required capability is unavailable.
   Report the evidence and avoid guessing the cause.
3. Only after activation, allow Breed to initialize the configured mission runtime
   and its isolated, detached reviewer worktree for project `toolkit`. Use the
   installed pilot with M's unchanged properties. Check that the new state is
   revision 0, REVIEWER_PLAN, assigned to REVIEWER, with no pending dispatch.
   Stop if already at a gate or if the expected state is absent.
4. Use the verified single-turn driver listed in `runner.sha256` (SingleKt,
   `runner.next()`, `run-read-only`) with the installed pilot libraries. Confirm
   its source and classpath before use. Dispatch **once** using the configured
   Codex reviewer `gpt-6.3-astra`, Medium, read-only. This is one Breed dispatch,
   not a guarantee of one provider request. No fallback, paid credit override,
   second dispatch, retry, quota wake-up, or implementation role. If unavailable,
   stop. Never run an unrestricted loop.
5. Require source-grounded independent planning for the ToolKit module per
   `M/reviewer.md`. Include the smallest public contract, validation and codec
   boundaries, dependency and licensing evidence, target and execution gaps,
   consumer proof, alternatives, costs, risks, acceptance criteria and owner choices.
   The earlier native execution exceptions expire at the experiment boundary.
6. Read back the persisted phase, revision, event, usage and exact detached SHA.
   At INITIAL_GATE present the reviewer plan and decision to the owner in German.
   Stop without approval. On any other result, including QUESTION, quota wait,
   UNCERTAIN or incomplete evidence, report the actual state and stop.

No builds, tests, verification runs, implementation, repository edits, commits,
pushes, merge, release, bridge changes, follow-up study or human gate decisions.
The only permitted writes in B are the private evidence and required Breed-managed
runtime and reviewer workspace. Later build work requires separate approval,
resource preflight, serial execution, one worker and pressure monitoring.

## C · Reconcile the current plan at INITIAL_GATE

**Operator only.** A and B have already run. The observed checkpoint was
revision 3, INITIAL_GATE, ToolKit af08af0. Do not replay either assignment.
Use this document's pinned revision for the [operator shift](../operator-shift.md)
and [inheritance rule](../csa-policy.md#inherited-decisions-and-reuse).
Keep the original Breed and ToolKit source pins and the existing mission bundle.
Document the policy supplement privately. Do not rewrite frozen inputs.

Read the saved reviewer proposal and prior owner decisions. Confirm the current
gate and target, role receipts and clean detached reviewer checkout. Junie remains
operator. This follow-up requests a private addendum to the existing proposal.
Do not overwrite the reviewer event or present your addendum as an independent
review. If the checkpoint changed, report the difference and stop.

Record `feature/ui-004-0-b-toolkit-graph` and its worktree allocation for the
next operator. Distinguish the detached planning copy and the read-only reviewer
worktree from any assigned implementation checkout. If none exists, say so.
Do not create a checkout or repurpose the reviewer worktree at this gate.

### Decisions to carry forward

- The owner selected a separate optional `toolkit-graph` KMP module. The module
  is planned. The existing model is implemented in commonTest. Extract and
  evolve it into commonMain. Preserve the generalized ordered-reference model,
  external interpretations, local validation with separately composable global
  validation, and separation of structure, geometry and execution authority.
- Direct is the provisional reading reference. Keep Composed as comparison
  evidence. The reply study remains deferred. Do not transfer 004.0.a's host
  exceptions. Distinguish the Windows CI task from the skipped macOS task.
- Keep public signatures, typed structural failures, policy callback migration,
  equality, JSON packaging, integration sequence, host evidence and budget open.
  A separate JSON artifact is a proposal. JSON v1 interoperability is required.

### Deliverable for the owner

Prepare a compact German decision brief and an English private inventory.
Use the [module brief](https://github.com/evoleq/toolkit/blob/af08af04de0faf3d42a4336f300b17d2bdcb6ace/docs/plans/GRAPH-MPP.md)
and the [existing graph sources](https://github.com/evoleq/toolkit/tree/af08af04de0faf3d42a4336f300b17d2bdcb6ace/toolkit-serialization/src/commonTest/kotlin/evoleq/toolkit/serialization/graph).
For each item cite exact files, symbols and lines, current behavior, proposed
destination, reuse choice, required edits and a preservation check.

| Existing evidence | Question to resolve |
| --- | --- |
| general/Snapshot.kt and SnapshotTest.kt | Which indexing, copying, lookup, incoming reference and atomic removal code can move intact? How will callback users retain their checks? |
| general/Exchange.kt and existing fixtures | How can the v1 codec move without vocabulary leakage or a dependency cycle? Compare adapter placement and publication costs. |
| typed/Contracts.kt, Context.kt and SequencingTest.kt | Which failures belong to consumers? Check Reading.then, its non-inline history and existing ToolKit alternatives before adding types. |
| typed/Direct.kt, Composed.kt and Validation.kt | Preserve owner direction, first rejection, independent cycle detection and parallel p2 identity. Keep domain rules in callers. |
| Earlier graph variants, BreedProjection, fixtures and tests | Which evidence stays frozen? How will external consumers exercise the extracted artifact without friend access or a second maintained implementation? |

Distinguish graph isomorphism, identity-preserving structural equality,
enumeration order and wire equality. Give counterexamples for permuting rows,
reversing arrow endpoints and changing only JSON formatting. Preserve ordered
references. Do not infer ordered snapshot equality from v1 serialization.

Replace the broad estimate with a breakdown for extraction, necessary contract
changes, consumer tests, integration and target verification. Separate optional
packaging work and quantify unknowns only when supported. List only genuine
owner decisions. Log usage as below and return to the owner at the same gate.

**No new dispatch or gate transition.** No approval, implementation, repository
change, build, test, study, publish or merge. Only private log and addendum writes.

## Accounting for all assignments

Record timestamps, role, actual agent, provider, model, effort, transport, calls,
unique receipt references, input, cached subset, output, credits and units, elapsed
time, interventions, corrections and quota before and after where available.
Separate Junie operator effort from delegated reviewer usage. Mark unavailable
values unknown. Deduplicate overlapping receipts and preserve unsuccessful attempts.
Keep raw logs, credentials, personal paths and private reports out of Git.
