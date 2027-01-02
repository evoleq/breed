# Breed Lab roadmap

Planning baseline, 2026-12-21 · Status updated 2027-01-02 · [Product goal #14](https://github.com/evoleq/breed/issues/14) · [Lab bootstrap #16](https://github.com/evoleq/breed/issues/16) · [Merged PR #15](https://github.com/evoleq/breed/pull/15)

Breed Lab should let a person see how a process is composed, follow a concrete run and act at a permitted point. Gradle supplies the initial configuration under version control. Lab will also let people edit that configuration visually. Both authoring paths should produce the same validated definition. Breed remains responsible for execution.

## UI delivery status · 2027-01-02

**UI 004 is delivered as the local graph editor in the normal plugin.** Open
**Breed Lab → Editor → Editor öffnen / anzeigen**. Delivery baseline is
[`2bddb67`](https://github.com/evoleq/breed/commit/2bddb670d3b6686f494f85dec1e1e65c52b40a7a).
[Core CI](https://github.com/evoleq/breed/actions/runs/53021157393) and
[Lab CI](https://github.com/evoleq/breed/actions/runs/53021157327) passed on that
candidate. The accepted implementation is in the production source set, and the
plugin has been installed and activated in the owner's IDE. UI 004 was subsequently merged through [PR #82](https://github.com/evoleq/breed/pull/82)
at [`e520396`](https://github.com/evoleq/breed/commit/e5203969af6b3577e6a33b096790479172401b18).
[Core](https://github.com/evoleq/breed/actions/runs/53196427254) and
[Lab CI](https://github.com/evoleq/breed/actions/runs/53196427220) passed on main.
Delivery and integration do not rewrite historical mission outcomes. See [the editor guide](local-graph-editor.md) for storage limits.

This status supersedes preparation-only statements in the dated UI-004 entries
below. Those entries retain their original scope, decisions and evidence limits.
The original **Mission 004** and **UI 004** are distinct sequences.

| Remaining UI milestone | Bounded outcome | Status |
| --- | --- | --- |
| [UI 005 · Mission graph and editor completion](breed-lab-ui-005.md) | Bring the accepted read-only renderer to a selected Mission-tab run; complete local connection editing and persistence in independently accepted slices. | First read-only stage integrated through PR #83; replay diagnostics integrated through PR #84 at 1337b67. Further editor capabilities remain separately scoped. |
| [UI 006 · IDE workflow](breed-lab-ui-006.md) | Improve mission/source selection, navigation, focus and historical catalog access around the delivered graph. | Compact catalog increment delivered through PR #85; OCR correction through PR #86 at 01933fe. Manual source feedback, focus and historical filters remain follow-ups. |
| [UI 007 · Edit arrow endpoints](breed-lab-ui-007.md) | Change source/target of an existing editable local-editor arrow without replacing its identity or weakening read-only evidence. | Preparation only on 01933fe; no start or implementation. |

UI 004 receives no further alphabetic delivery prerequisites. Unfinished scope
formerly prepared as UI 004.g is transferred to UI 005's read-only Mission-tab
slice. UI 005 and UI 006 delivered bounded slices; UI 007 now prepares endpoint editing. They are not a promise to implement
every research idea or every process feature before they can finish.

## Earlier integration baseline · 2026-12-23

- **004 is integrated.** The interactive synthetic component graph was accepted as `DONE` and merged through [PR #29](https://github.com/evoleq/breed/pull/29) after [PR #15](https://github.com/evoleq/breed/pull/15). The integration landed at [`d03242e`](https://github.com/evoleq/breed/commit/d03242e56233fbf86ba45470f65b441552355f8a). The historical TDD evidence gap accepted at Mission 004 closure remains recorded separately.
- **005 was accepted through 005.1.** The implementation candidate is [`b6389f4`](https://github.com/evoleq/breed/commit/b6389f48e6a6f78bc494e1b7d7dfe9dc8aae2ce4). The original cooperation reached `HALTED` at its round limit after the correction and private GUI check. The separately authorized completion cooperation, recorded as [005.1 in #23](https://github.com/evoleq/breed/issues/23), independently verified the unchanged candidate, received an accepting review and closed as `DONE` at revision 14. Before integration, [Verify Breed](https://github.com/evoleq/breed/actions/runs/50943953101) and [Verify Breed Lab](https://github.com/evoleq/breed/actions/runs/50943953155) passed on its exact commit.
- **Real missions 001–004 were checked in the graph.** In an isolated IDEA Ultimate 2026.3.0.1 profile, the operator installed the checksum-verified CI ZIP from `b6389f4` and inspected each authorized local mission, its terminal state and historical revisions in the Tool Window. Missions 001 and 002 are `HALTED`; 003 and 004 are `DONE`. The private journals and GUI screenshots remain with the operator. CI separately exercises the installed plugin with synthetic data. The integration candidate was later checked against the same four histories, including external 004.
- **CSA Replay Integration 001 is DONE.** [PR #32](https://github.com/evoleq/breed/pull/32) brought 005 and CSA 001–002 into [`1206105`](https://github.com/evoleq/breed/commit/12061054d68b2963e7f8cab6d39485cf9dbb6204). [Verify Breed](https://github.com/evoleq/breed/actions/runs/51098307562) and [Verify Breed Lab](https://github.com/evoleq/breed/actions/runs/51098307498) passed on the merge. Read-only replay is available. The active pilot remains separate.
- **[UI 001](breed-lab-ui-001.md) delivered its first slice.** Completion UI 001.1 closed as DONE on `0d6395d`. [PR #33](https://github.com/evoleq/breed/pull/33) landed at [b26c172](https://github.com/evoleq/breed/commit/b26c172d36b25ac05d61022905a4df05a1884cc8). [Breed](https://github.com/evoleq/breed/actions/runs/51175321114) and [Lab](https://github.com/evoleq/breed/actions/runs/51175321033) passed. The accepted historical TDD evidence gap remains. The full design in the original brief exceeds that delivery.
- **[UI 002](breed-lab-ui-002.md) was accepted through UI 002.1.** The verification cooperation closed as DONE on [ad36963](https://github.com/evoleq/breed/commit/ad36963cf595c435f855a1ac26d01d1e4f005e9c). The developer gallery and Mission tab share the adaptive header. Rich cards remain in the gallery. [PR #34](https://github.com/evoleq/breed/pull/34) landed at [64d607e](https://github.com/evoleq/breed/commit/64d607e964ac10694752e0284fd676726231b248). [Core](https://github.com/evoleq/breed/actions/runs/51301566741) and [Lab](https://github.com/evoleq/breed/actions/runs/51301566974) passed. The accepted B1 and B2 evidence gaps remain.

## Delivery sequence

Numbers identify development missions and their original intended outcomes. The status column records subsequent delivery; it does not rewrite the original plans. Lab 01–03 are earlier issue labels. Independent distribution [#18](https://github.com/evoleq/breed/issues/18) and model selection research [#22](https://github.com/evoleq/breed/issues/22) have separate scopes.

| Mission | Intended outcome | Evidence required | Status |
| --- | --- | --- | --- |
| [004 · Interactive graph](https://github.com/evoleq/breed/issues/17) | A synthetic cooperation appears as a visible component graph inside the IDEA Tool Window. | One human approval changes the graph only after kernel acceptance. | `DONE`; merged through #29. |
| [005 · Local missions](https://github.com/evoleq/breed/issues/23) | Project persisted local runs onto the same graph. | Read-only historical replay first, then a separately authorized active pilot with refresh and reconnect. | Original run `HALTED`; completion 005.1 `DONE` on `b6389f4`; integrated via #32. |
| [UI 001 · Follow a mission](breed-lab-ui-001.md) | Keep the service graph visible, select a source and follow its conversation at a chosen revision. | Stable controls, accessible graph, synchronized history and authorized read-only replay on 001–004. | First slice merged via #33. |
| [UI 002 · Component previews](breed-lab-ui-002.md) | Iterate with the owner on a real Compose component using safe example data. | Compare two small edits in a running preview and check fidelity in IDEA. | Accepted through UI 002.1 with two documented historical exceptions. |
| [UI 003 · Visual foundations](breed-lab-ui-003.md) | Establish a first vocabulary for spacing, type, contrast, roles, status and interaction. | Try narrow and wide layouts in both themes with text cues independent of color. | DONE on 6208c69. Owner visual acceptance, independent review and CI passed. Merged through [PR #36](https://github.com/evoleq/breed/pull/36) at `87bc7e0`. Provisional until exercised in UI 004 and 005. |
| [UI 004 · Process graph refinement](breed-lab-ui-004.md) | Design service nodes, directed edges, selection and inspection on the accepted UI 003 foundation. | Small matched Compose comparisons with human refinement gates, then isolated IDEA integration. | Delivered in normal plugin on `2bddb67`; merged through [PR #82](https://github.com/evoleq/breed/pull/82) at `e520396`. Historical scope correction remains preserved. |
| [UI 004.0.c · ToolKit integration](breed-lab-ui-004-0-c.md) | Feed the existing Compose graph from published 0.8.0 snapshots and typed Breed interpretations. | Prove consumption, preserve schema 4 and compare the same scene at a human gate. | Delivered and integrated into UI 004; published ToolKit 0.8.0 is consumed. The original preparation entry is historical. |
| [UI 005 · Mission graph and editor completion](breed-lab-ui-005.md) | Read-only selected-mission adoption and bounded local editor completion. | Reuse current renderer; verify source/revision, persistence and connection edits separately. | First selected-mission read-only stage integrated through PR #83; diagnostics integrated through PR #84 at 1337b67; endpoint editing is prepared separately as UI 007; connection persistence and profiles remain follow-up slices. |
| [UI 006 · IDE workflow](breed-lab-ui-006.md) | Mission/source selection, focus, navigation and historical catalog access. | Preserve selection, source provenance and read-only history; diagnose focus collapse before lifecycle changes. | Compact catalog increment delivered through [PR #85](https://github.com/evoleq/breed/pull/85) and [PR #86](https://github.com/evoleq/breed/pull/86) at 01933fe. Remaining IDE-workflow proposals stay separately scoped. |
| [UI 007 · Edit arrow endpoints](breed-lab-ui-007.md) | Reconnect an existing editable local arrow through the accepted interaction vocabulary. | Typed atomic edit, stable edge/label identity, cancellation/stale guards and matched Compose showcase; explicit persistence boundary. | Prepared on 01933fe only; not started. |
| [006 · Shared process model](https://github.com/evoleq/breed/issues/24) | Define stable identities, typed properties, connections, nesting, authority and versions. | Equivalent definitions round-trip and reproduce a run without changing its history. | Planned. |
| [007 · Gradle Kotlin DSL](https://github.com/evoleq/breed/issues/25) | Configure several named missions and reusable defaults in one project. | Independent consumer, single-mission compatibility and deterministic export without dispatch. | Planned. |
| [008 · Visual editing](https://github.com/evoleq/breed/issues/26) | Configure components in the inspector, add roles, bind agents and compose subgraphs. | A reviewed edit validates and reloads through the same model. | Planned. |
| [009 · Orchestration decision](https://github.com/evoleq/breed/issues/27) | Evaluate sequential and parallel mission composition, joins and recovery. | Document a go/no-go decision before implementing orchestration. | Planned. |

## How the UI evolves

Bring one small rendered change to each design discussion. Record the owner's decision and compare the next version under the same conditions. UI 003 supplies starting values. UI 004 and 005 can change them substantially. Document what stayed local, which other views needed repair and whether a shared rule earned its cost. Keep a view-specific exception local until a second example warrants sharing.

Use the accepted UI 003 conversation cards for actor, addressee, time, content and available action. Connect replies only on evidence. UI 004 links graph selection to inspection. UI 005 can follow the same story across revisions.

### Graph refinements within the existing sequence

The UI 004 interaction rounds below are delivered history. Remaining rounds are proposals for separate human decisions within UI 005/006/007 or the separate process missions. They preserve previous gates, budgets and evidence. No round starts by being listed here.

| Parent and proposed round | Smallest comparison or check |
| --- | --- |
| [UI 004.a–c · Graph interaction](breed-lab-ui-004.md#graph-interaction-contract) | Delivered editor interactions; use their existing production implementation and regression evidence. Outstanding editor capabilities are assigned below, without reopening UI 004. |
| UI 005.a · Runtime projection | Follow one handoff from sender to recipient to the existing card and back. Compare live, historical and missing evidence for the same graph. |
| UI 005.b · Human action | Compare an actionable gate with stale, unauthorized and replay views. Start with a synthetic preview. Connecting an actual approval, reply or intervention requires separate authorization. |
| 006.a · Process semantics | Give the shared model stable references for the applicable Coding Manifest, typed steps, flows, effects and invariants. Test agreement between definition, event and projection. |
| 008.a · Manifest-aware editing | Apply the same validated rules to a visual draft and its 007 Gradle counterpart. Explain one violation at the affected element and show the change before saving. |
| 008.b · Bulk editing and exchange | Compare multi-edit, copy/paste and selection export/import on a draft. Preview identity conflicts, external links and the scope of undo before applying changes. |

UI 006 delivered compact catalog selection; its remaining source/focus/history work stays separate. UI 007 owns the proposed endpoint reconnect increment formerly listed under UI 005. Process missions 006–009 retain their own sequence. The [recursive graph contract](breed-lab-ui-004.md#recursive-graph-and-independent-layout) separates persisted geometry from content. Graphs can contain graphs directly. Each edge owns its labels. Groups are special nodes with explicit membership and their own incident edges. Membership implies neither routing nor execution. An encapsulated subgraph behind a node is a separate SystemTools idea. No group gesture creates one.

## Historical starting point for 004

- The [Gradle extension](https://github.com/evoleq/breed/blob/a1dc77e605244c0c77fb048c964ba54ac2ad85c3/gradle-plugin/src/main/java/org/evoleq/breed/gradle/BreedExtension.java) holds one mission ID, project ID and verification contract ID. The [runner](runner.md) keeps a history per mission.
- In the accepted [PR #15](https://github.com/evoleq/breed/pull/15), [MissionFixture](https://github.com/evoleq/breed/blob/3d4b328716ebeb137b30f32f8797e928d0880736/breed-lab/src/main/kotlin/org/evoleq/breed/lab/MissionFixture.kt) demonstrated kernel replay and an approval preview. The [local adapter](https://github.com/evoleq/breed/blob/3d4b328716ebeb137b30f32f8797e928d0880736/breed-lab/src/main/kotlin/org/evoleq/breed/lab/LocalMissions.kt) listed persisted missions and supported two plan gates. The [panel](https://github.com/evoleq/breed/blob/3d4b328716ebeb137b30f32f8797e928d0880736/breed-lab/src/main/kotlin/org/evoleq/breed/lab/ui/MissionPanel.kt) displayed text and recent notices. These links pin the accepted 004 starting point.
- The 004 plan required an accepted #16 baseline, pinned IDE and ZIP, checks and installation evidence. The [Lab CI workflow](https://github.com/evoleq/breed/blob/3d4b328716ebeb137b30f32f8797e928d0880736/.github/workflows/verify-lab.yml) and the eventual [004 PR](https://github.com/evoleq/breed/pull/29) record how those prerequisites were checked. Each later candidate still needs its own verification.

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

### Original implementation plan and gates for 004

1. **Plan.** After a separate start decision, freeze the #16 baseline. Use Breed with an independent reviewer and implementor, an isolated worktree and human approval of the plan.
2. **Project.** Extend the existing fixture tests before wiring Compose. Derive an immutable graph from a small explicit fixture topology, accepted events and the current kernel result. Keep stable component and edge IDs separate from event occurrences. Carry labels, status, action references and inspector details as data. Use existing functional abstractions where appropriate.
3. **Render.** Use host-independent Compose content inside the thin IDEA host. Show directed labeled edges, visible selection, zoom, pan and fit. Distinguish current, observed, possible and unknown states with text or shapes as well as color. Verify narrow windows and both IDE themes. The renderer must accept renamed or additional components without branching on specific roles.
4. **Interact.** Offer one typed initial approval through the demo boundary. Keep command handling outside rendering. Never interpret console output, mutate a journal from the UI or infer allowed actions from layout. Keep the demo isolated from local missions and providers.
5. **Verify.** Run deterministic tests, Lab verification and relevant Kotlin and Lean checks on the exact candidate. Install the checksum-verified ZIP in the pinned IDEA build. Capture before/after screenshots and a GUI interaction trace proving selection, approval, and the change in nodes and edges. Record run, SHA, artifact, checksum, versions and reproduction steps. Require independent review and human acceptance.

004 used the projection seam. Real mission access became the separate 005 candidate. General configuration editors, dynamic role execution, a public DSL and orchestration remain separate work.

## Mission 005 • Closed missions and history on demand

This section retains the original design intent. The status above records the integrated baseline. The dedicated Closed catalog grouping and the follow-up proposals below are still open.

The default graph answers what needs attention now. Show the current component, the last relevant handoff, the next action and any unresolved blocker or uncertain effect. A repeated edge may show a count. Selecting it reveals individual events and revisions. Offer the full timeline and replay on demand. Collapsing history must never hide an outstanding decision or discard evidence.

### Historical examples checked in the private GUI run

| Lab mission | Recorded result | Terminal revision | Historical view checked |
| --- | --- | --- | --- |
| 001 | HALTED | 19 | `INITIAL_GATE` at r1, reopen and refresh. |
| 002 | HALTED | 58 | `QUESTION` at r57, `INITIAL_GATE` at r1, reopen and refresh. |
| 003 | DONE | 13 | `IMPLEMENT` at r9, `INITIAL_GATE` at r1, reopen and refresh. |
| 004 | DONE | 49 | `FINAL_GATE` at r48, `INITIAL_GATE` at r1, refresh and regular IDE restart. |

The operator checked these authorized local records with the `b6389f4` CI ZIP in an isolated IDE profile. Historical views offered no executable approval action. The private checks cover graph selection, navigation, refresh and reconnect; their raw journals and screenshots stay with the operator. CI uses synthetic equivalents. A dedicated **Closed** catalog grouping remains a follow-up proposal: it should preserve the actual outcome and reason, including accepted risk or unresolved effects, and open a read-only summary without approval, retry, resume or agent dispatch.

### Follow-up proposals

- **Archive.** Start with a reversible catalog filter. Keep archived runs searchable by mission, outcome and date where recorded. Retrieving a run restores visibility and read-only replay at the same revision. It never resumes execution. Keep the entire journal, definition provenance and evidence references intact. Decide separately whether storage migration or automatic retention rules are needed.
- **Mission and experiment archive in Breed Lab.** As a later extension to the catalog, browse a hierarchy such as `Experiment → Breed Lab → A3.1` or `Mission → Breed Lab → UI 001`. Derive the tree from qualified tag names per repository. Show the resolved commit, study or mission record and available runs. Select a historical revision to replay the corresponding mission in the execution graph. Keep this outside UI 002.
  - Link each run explicitly to its repository, full commit, mission ID and authorized journal revision. Distinguish an experiment report commit from the product revisions it studied. Support several runs per revision.
  - A tag preserves committed history. It cannot supply an external journal. When a link is missing, inaccessible or inconsistent, show the available metadata, explain why replay is unavailable and never substitute a current run. Browsing must neither switch the user's checkout nor dispatch work.
  - Check that a tagged revision remains discoverable without its source branch, two runs can be distinguished and the selected run reproduces the recorded graph. Check an unavailable journal and a moved tag separately. Preserve private access boundaries.
- **Retrospective.** Let authorized people append interviews, ratings and notes separately from the execution journal, keyed to the run and reviewed revision with author, date and questionnaire version. Use the [existing interview guide](experiments/first-self-hosted-trial.md#human-interview-after-the-experiment) with open questions before optional ratings. Preserve corrections and distinguish human feedback from inferred observations.
- **Comparison.** Compare selected runs side by side using outcome, human interventions, verification, effort and available [usage data](usage-accounting.md). Show coverage, missing values and differences in task scope. A continuation and its predecessor are related observations, not independent trials. Keep ratings by dimension and avoid an aggregate quality score.

## Agent onboarding

Use the [onboarding plan](agent-onboarding.md) and [private record](examples/agent-onboarding.md) for incoming agents. The [Junie case](https://github.com/evoleq/breed/blob/308cd58fc9da3ef821d854aefcd36647593b29d3/docs/experiments/junie-operator-ui-004-0-b.md) illustrates the difference between operating Breed and providing a native role adapter. Follow the [operator shift procedure](operator-shift.md) when control changes.

## Future work · Shared memory

Deferred research question. Outside UI 004.0.b. No storage design or implementation selected.

**Memory experiment.** First measure onboarding with existing versioned records alone. Compare that baseline with private agent notes, group knowledge scoped to a mission or team, and shared project knowledge. Determine what each scope needs to retain across sessions. A reviewer must be able to inspect common facts independently without inheriting an implementor's conclusions.

Before any pilot, specify authorship, source revisions, read and write permissions, conflict resolution, expiry, correction and deletion. Keep private data isolated. Breed remains authoritative for mission state and human approvals. Remembered instructions cannot grant permissions.

Compare successful reconstruction, missed decisions, redundant work, human corrections, time and tokens per role. Include stale information and unauthorized cross-group disclosure as failure cases. Keep the simplest approach supported by evidence.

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

## UI 004.c preparation on 2026-12-28

[UI 004.c — Contextual editing](breed-lab-ui-004-c.md) is prepared only on product baseline `23199a4`. UI 004.b is DONE and integrated into the UI-004 feature branch by fast-forward, with new parent CI green. UI 004.0.c, 004.a and 004.b remain outside main at preparation time. The next owner-approved start is Reviewer planning to INITIAL_GATE, not implementation.

Retain the accepted conversation foundation, group interactions, directed draft connections, contextual target ownership, inline labels and functional ToolKit composition. The next planning decision selects a small editing slice and makes deletion and storage semantics explicit. No runtime configuration or history may be edited by synthetic draft gestures. Real delayed-save window closure, historical TDD gaps and separate runner recovery integration remain follow-ups.

## UI 004.c accepted and UI 004.d prepared · 2026-12-28

UI 004.c is DONE on `a31b976` and integrated by fast-forward into UI 004. Exact-SHA parent [Core](https://github.com/evoleq/breed/actions/runs/52396148034) and [Lab](https://github.com/evoleq/breed/actions/runs/52396147898) CI are green. Its session-only node-title editor remains in the Compose gallery/test source set; this does not establish production Tool Window adoption or completion of all contextual editing.

[UI 004.d — Contextual group editing](breed-lab-ui-004-d.md) is prepared only on that baseline. Proposed first slice is editing an existing synthetic group title, reusing current title, group-definition and publication ownership. Group-kind support and persistence are explicit planning decisions at INITIAL_GATE. Existing edge-caption editing is retained. Creation/deletion, broader property editing and production adoption remain separate. No runtime or role dispatch has started.

Carry forward long-title/status clipping, callback invocation-count coverage, historical TDD/native-evidence limitations and separate runner recovery reconciliation. [CI image task #72](https://github.com/evoleq/breed/issues/72) tracks a pinned reusable GUI-test environment after a measured 26m7s Ubuntu package download in an otherwise green Lab run. Image construction and maintenance should be separate from ordinary product CI, without silently freezing security updates forever.


## UI 004.d accepted; UI 004.e preparation · 2026-12-29

UI004.d is DONE at revision64 on `96fa5b13a8e9e2125d3f21a354829e0c3ae1e664` and fast-forwarded into the UI004 parent branch. Its accepted custom-group title editing remains a gallery/test-source feature, with explicit JSON/recovery/callback contracts; production adoption is not implied. Parent CI: [Core SUCCESS](https://github.com/evoleq/breed/actions/runs/52491207408) and [Lab SUCCESS](https://github.com/evoleq/breed/actions/runs/52491207421), exact `96fa5b1`. The original source candidate has358green Lab tests, packaging/Verifier/ZIP and actual IDEA Tool Window smoke, plus accepted whole-slice final review.

[UI004.e — First read-only graph adoption](breed-lab-ui-004-e.md) is prepared only on this product baseline. Proposed first scope is one existing production Demo or Replay consumer using the accepted renderer and authoritative read-only projection, with extraction and consumer choice at INITIAL_GATE. This is a new bounded proposal, not inherited implementation authority. No runtime or role dispatch has started. Preserve editor and conversation foundations; no synthetic runtime editing, deletion or generic rewrite.

Carry forward ordinary Reload failure presentation, receipt/context noise, nullable/obsolete-helper maintenance and native/lifecycle/accessibility limits. Previous52native8+2 stays pinned to its original candidate;96operator Showcase is separately scoped process/light1320/no-connection presentation, not a full independently reviewed matrix. Historical TDD gaps are not reconstructed. Main integration, publishing and IDE installation remain separate.


## UI004.e integrated; UI004.f prepared · 2026-12-30

UI004.e is DONE on `1b5a03c`. Parent `4887a5e` integrates it with the Reload-feedback fix `c1bdfcb`, preserving both histories. Exact parent [Core](https://github.com/evoleq/breed/actions/runs/52699129778) and [Lab](https://github.com/evoleq/breed/actions/runs/52699129938) CI passed, with 382 Lab tests, packaging, Plugin Verifier, ZIP provenance and installed IDEA smoke. Its shared renderer and opt-in independent synthetic Demo Preview are production code; real Replay graph adoption remains separate. Current Replay still uses ComponentGraph.

[UI004.f — Read-only Replay graph adoption](breed-lab-ui-004-f.md) is prepared only on `4887a5e`. The proposed next slice uses the existing authoritative replay prefix and shared renderer, preserves old/new comparison and existing navigation/inspection, and plans private missions001–004 acceptance. Exact boundary, lifecycle/revision admission and economical visual gates require independent planning and human approval. No runtime, dispatch or implementation has started. Preserve UI 003, Demo Preview and the Reload-feedback fix; no main merge or installation is implied.


## UI 005 delivered; UI 006 prepared · 2027-01-02

UI 005's first selected-mission read-only stage was integrated through
[PR #83](https://github.com/evoleq/breed/pull/83). The bounded Replay diagnostic
correction was integrated through [PR #84](https://github.com/evoleq/breed/pull/84)
at [1337b67](https://github.com/evoleq/breed/commit/1337b67d289fb66a9f7f267f6c8b41b1b5f50255).
Exact-main [Core](https://github.com/evoleq/breed/actions/runs/53256929419) and
[Lab](https://github.com/evoleq/breed/actions/runs/53256929396) CI passed, including
471 Lab tests and installed-IDE smoke. Historical acceptance and known API
warnings retain their original scope.

[UI 006](breed-lab-ui-006.md) is prepared only on that baseline. Its first proposal
makes multiple missions discoverable through compact expandable entries, known
and manual source selection, and return without losing source/mission context.
Independent planning must select the smallest coherent slice. Focus diagnosis,
historical catalog filters and broader hierarchy are separately chosen work.
No runtime or role dispatch has started; implementation and visual decisions
still require their human gates. Retain the delivered graph/editor/conversation,
ToolKit ownership and Breed's sole execution authority. No indefinite series of
delivery prerequisites is introduced.
