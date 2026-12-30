# Breed Lab UI 004.e — First read-only graph adoption

**PREPARED / HOLD — proposed scope** · Product baseline `96fa5b13a8e9e2125d3f21a354829e0c3ae1e664` · Branch `feature/breed-lab-ui-004-e` · Parent `feature/breed-lab-ui-004` · [Breed #37](https://github.com/evoleq/breed/issues/37).

Preparation only. No runtime, role dispatch, implementation, installation or main merge has started. This proposed successor scope is not an approved implementation plan. The owner selected first read-only adoption of the accepted graph into the IDEA Tool Window. The exact first consumer and extraction boundary still require independent planning and human gates. A separate start first permits independent Reviewer planning to INITIAL_GATE. The owner can replace the proposal there.

## Proposed small next slice

Bring one accepted graph view from the Compose gallery into the existing IDEA Tool Window as a read-only projection. Make the accepted UI 004 work useful in the IDE while preserving the UI 003 conversation/status foundation. Start from the smallest existing Demo or Replay consumer that can faithfully use the shared renderer and real authoritative projection; decide which one at INITIAL_GATE, do not migrate every tab at once. Preserve the existing graph as a selectable fallback during the comparison if necessary.

The planning question is how much of the accepted graph rendering, layout, hit testing, selection and inspection can move from test/gallery source into a reusable production boundary without moving the editor, test drivers or filesystem proof scaffolding. Inspect actual dependencies before selecting the first consumer. If this exceeds an economical slice, propose smaller extraction/adoption missions; do not replace the implementation or silently turn this into a general graph framework rewrite.

Existing `GraphDesignPreview.kt` is a gallery host, not a production component API. Existing production `DemoPanel.kt`, `ReplayPanel.kt`, `DemoGraph.kt`, `GraphRoutes.kt`, `ReplayProjection.kt` and `BreedLabToolWindowFactory.kt` are the actual host/projection contracts. Map both sides before changing them. Graph-specific machinery and ToolKit graph interpretation must be reused where semantically appropriate, with pure model/projection separated from Compose and IDEA effects. Keep the rendering boundary suitable for later ToolKit extraction without undertaking new ToolKit development here.

## Inherited decisions and protected observations

UI 004.d is DONE at revision64, unchanged candidate96fa5b1. Its custom-group durable title editing, shared node/group dialog, scoped identity/generation/callback admission, single queue, locked atomic schema4 title patch, correlated receipt and explicit uncertainty recovery are accepted gallery behavior. UI004.c node titles remain session-only; group titles have their own durable layout contract. Do not equate these lifetimes. Ordinary title-only Reload and protected connection fixtures are separately tested. Existing creation, membership, fixed boundaries, connections, inline captions and read-only source/last-good publication remain.

Services and other functional components are graph nodes; groups are graph elements, not subgraphs. Geometry/layout remains independent of application semantics. Preserve IDs, endpoints, labels, group membership and observed-versus-possible relationships. The accepted UI003 role/name, timestamps, role-specific status, semantic colors, subdued completed state and focus remain the inspection/history foundation. No conversation or editor redesign.

Breed is authoritative for mission state, transitions, permissions and execution. This slice is read-only. No synthetic edit gesture may mutate a runtime component, mission journal or history; replay prefixes must not leak future events. Pan/zoom/selection or permitted local layout changes are distinct from semantic editing and require an explicit policy at planning. Keep configuration, approval and intervention actions out until separately authorized.

## Planning gates and reuse inventory

Before INITIAL_GATE the Reviewer independently inventories exact source lines and dependencies for accepted renderer/model/ToolKit graph projection, actual production consumer, selection/inspection bridge, lifecycle/coroutine dispatch and packaging. Classify each component as reuse unchanged, move/extract, refactor locally, retain as evidence, replace only with a counterexample, or defer. The Implementor independently plans after owner approval. Do not spend provider calls to rediscover established decisions or relabel private experiments as public APIs.

INITIAL_GATE selects the first consumer, renderer extraction boundary, read-only/layout capabilities, fallback and smallest visual variable. PLAN_GATE approves the joint incremental plan, real characterization/regression checks, source/fixture pins, bounded model/level/round budgets and visual refinement loops. Propose economical one-variable A/B Compose comparisons before an IDEA run. Announce each Showcase, use a discreet moving cursor with real cursor changes and pauses/reset explanations. Use actual user workflows, semantic observations and headless tests where possible. No automatic budget extensions.

At each refinement gate distinguish executed headless/native/host evidence from appearance and owner acceptance. Only after visual acceptance perform the necessary isolated IDEA/Jewel comparison and installed-ZIP workflow; no routine IDE relaunch per layout tweak. Final handover/review must bind exact candidate, contract and five source categories before human FINAL_GATE.

## Proposed acceptance criteria to refine during planning

1. A selected production Demo or Replay view uses the accepted graph rendering boundary and existing authoritative data, with an explicit old/new comparison and no duplicate execution semantics.
2. Projection and geometry/hit/selection contracts are deterministic and locally testable. Wrong/stale source, invalid projection, cancellation and disposal retain last-good state or documented safe state and cannot publish late results.
3. Node/group/edge/label selection connects to existing inspection while preserving identities and known/unknown facts. Actual mission001–004 replay can be checked read-only through authorized local sources; private journals/screenshots never enter Git or the plugin ZIP.
4. Pure logic and actual ToolKit Flow/Evolution/graph structures are reused; Compose renders and forwards typed interactions, IDEA adapter owns lifecycle and effects. No generic Store/framework or alternate graph model without demonstrated need and a smaller alternative.
5. Existing gallery behavior, source publication, node/group title contracts, queue/recovery, connections and JSON remain stable. Production adoption does not enable those editor effects implicitly.
6. Affected light/dark and narrow/wide views, focus/keyboard, normal/selected/read-only/error states are compared economically. Build, Plugin Verifier, installed-ZIP smoke and artifact provenance remain green for the actual candidate.

## Deferred work and evidence boundaries

UI004.d follow-ups remain explicit: ordinary title-only Reload failure feedback; receipt/context recomputation noise; nullable Install evidence and obsolete helper; targeted native/lifecycle/accessibility evidence. Do not bundle these silently into adoption unless a concrete dependency requires a small separately approved correction. Deletion/cascades, arbitrary node creation, full visual editor, group nesting/subgraphs, process execution/configuration/approvals, multi-mission orchestration, publication and IDE installation stay separate.

Current exact96 product evidence:358 headless tests, all green source/CI, independent accepted whole-slice final review, packaging and actual IDEA Tool Window smoke. Parent CI: [Core SUCCESS](https://github.com/evoleq/breed/actions/runs/52491207408) and [Lab SUCCESS](https://github.com/evoleq/breed/actions/runs/52491207421), exact `96fa5b1`. Earlier52 native8+2 remains baseline-specific; later operator presentation of96 process/light1320 with no connection mode is separate observation, not an independent review or a full new matrix. Native AfterMove acknowledgement loss/delayedclose/forceddisposal/full accessibility remain unexecuted. Original Mission004 TDD gap is historical and cannot be reconstructed. Preserve actual RED/GREEN chronology, preparation errors and supplemental-positive limitations.

## Mandatory policies and accounting

Apply [CSA policy](csa-policy.md), [human-readable evidence](human-readable-review.md), [usage accounting](usage-accounting.md), [onboarding](https://github.com/evoleq/breed/blob/69e27a23af4c06105a4ecd3d98917e8a2d51d324/docs/agent-onboarding.md), [operator shift](https://github.com/evoleq/breed/blob/69e27a23af4c06105a4ecd3d98917e8a2d51d324/docs/operator-shift.md), [interactive UI workflow](interactive-ui-mission.md) and the privately pinned CSA Coding Manifest. Existing functional structures have presumption of reuse; reusable generic additions belong in ToolKit under a separate approved task, Breed semantics stay in Breed.

Record estimates before work and actual elapsed/active time when measurable. Separate Operator, Implementor, verification, architecture review and human refinement. Include requested/enforced/observed provider/model/level, input/cache/output, known credits and partial coverage. Unknown metrics stay unknown; cached/reasoning subsets are not added; overlapping wall intervals are not active labor. Preparation grants no provider budget. A later first Reviewer proposal is GPT-6.3-astra Medium, one call up to180s, subject to owner approval and actual runner/preflight checks. No mission is started by this document.


## UI004.e integrated; UI004.f prepared · 2026-12-30

UI004.e is DONE on `1b5a03c`. Parent `4887a5e` integrates it with the Reload-feedback fix `c1bdfcb`, preserving both histories. Exact parent [Core](https://github.com/evoleq/breed/actions/runs/52699129778) and [Lab](https://github.com/evoleq/breed/actions/runs/52699129938) CI passed, with 382 Lab tests, packaging, Plugin Verifier, ZIP provenance and installed IDEA smoke. Its shared renderer and opt-in independent synthetic Demo Preview are production code; real Replay graph adoption remains separate. Current Replay still uses ComponentGraph.

[UI004.f — Read-only Replay graph adoption](breed-lab-ui-004-f.md) is prepared only on `4887a5e`. The proposed next slice uses the existing authoritative replay prefix and shared renderer, preserves old/new comparison and existing navigation/inspection, and plans private missions001–004 acceptance. Exact boundary, lifecycle/revision admission and economical visual gates require independent planning and human approval. No runtime, dispatch or implementation has started. Preserve UI 003, Demo Preview and the Reload-feedback fix; no main merge or installation is implied.
