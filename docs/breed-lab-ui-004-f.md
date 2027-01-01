# Breed Lab UI 004.f — Read-only Replay graph adoption

**PREPARED / HOLD — proposed scope** · Product baseline `4887a5e148a6ad01e83866ac03b7118c53fc9f95` · Branch `feature/breed-lab-ui-004-f` · Parent `feature/breed-lab-ui-004` · [Breed #37](https://github.com/evoleq/breed/issues/37).

Preparation only. No runtime, role dispatch, implementation, local build/test, installation or main merge has started. The proposed next slice brings existing read-only Replay data to the accepted shared graph renderer. It is not an approved implementation plan. A separate owner start permits independent Reviewer planning to INITIAL_GATE, where the owner may change or reduce this proposal.

## Baseline and required delta

UI004.e is DONE on `1b5a03c` (private closure revision 95). Its opt-in independent synthetic Demo Preview is installed and observed; it is not an adoption of real mission replay. Existing Replay still uses ComponentGraph. The combined parent `4887a5e` preserves both UI004.e and the separately developed Reload-feedback correction `c1bdfcb` through an explicit two-parent merge. Both integration and parent CI passed. Parent [Core](https://github.com/evoleq/breed/actions/runs/52699129778) and [Lab](https://github.com/evoleq/breed/actions/runs/52699129938) establish 382 tests, zero failures or ignored tests, packaging/Plugin Verifier/ZIP provenance and real installed legacy Mission/Demo/Replay smoke. These facts do not establish the proposed new Replay rendering.

The useful next increment is one read-only Replay consumer backed by the existing authoritative projectReplay/ReplayProjection and shared ToolKit-backed projection/read/renderer/hit boundaries. Keep the existing Replay implementation as the comparison/fallback while the smallest adoption path is selected. Do not copy DemoPreview into another independent framework or treat replay as a Demo source.

## Source-pinned reuse inventory for planning

All paths below are relative to `breed-lab/src` at the product baseline.

| Existing component | Decision to carry forward | Planning question |
| --- | --- | --- |
| main/kotlin/org/evoleq/breed/lab/ReplayProjection.kt: projectReplay, ReplayProjection, ReplaySelection, ReplayPosition | Reuse authority and prefix interpretation. Existing aggregated edge/event-ID relationships remain evidence. | Map the selected frame into shared typed nodes/edges/labels without future-event leakage or count-based identity. |
| main/kotlin/org/evoleq/breed/lab/ui/ReplayPanel.kt | Preserve Prev/Next, Refresh, origin/latest invalidation, last handoff, question, timeline and details. | Smallest opt-in old/new graph comparison; selection must still resolve to the actual prefix evidence. |
| main/kotlin/org/evoleq/breed/lab/host/ReplayRequests.kt and BreedLabToolWindowFactory.kt | Retain source/request/lifecycle ownership and existing authorized sources. | Determine stale/source/revision token ownership and revocation without competing runtime authority. |
| main/kotlin/org/evoleq/breed/lab/ui/GraphProjection.kt, GraphReadModel.kt, GraphRenderer.kt, GraphHitGeometry.kt, GraphRouting.kt | Reuse shared model, routing, paint, pick and focus semantics unchanged where possible. | Identify the narrow generic boundary; no second renderer, tuple model or validator. |
| main/kotlin/org/evoleq/breed/lab/ui/DemoPreviewProjection.kt, DemoPreviewPublication.kt, DemoPreviewViewport.kt, DemoPreviewPanel.kt and host/DemoPreviewHost.kt | Retain as working consumer and source/lifetime evidence. | Extract genuinely common contracts only if required; do not reuse Demo-specific scope or fixed-fixture assumptions as Replay semantics. |
| test/kotlin/org/evoleq/breed/lab/ReplayGraphTest.kt, host/ReplayRequestsTest.kt, ui/DemoPreviewCallbackTest.kt and ui/GraphReloadFeedbackTest.kt | Preserve authoritative replay, source request, callback admission and Reload-feedback regression scenarios. | Add focused characterization before changing contracts; test source/revision replacement, prefix details and actual installed host effects. |

INITIAL_GATE must classify each affected component as reuse unchanged, narrowly extract/refactor, retain as evidence or defer, with exact source lines and the smallest adequate alternative. Generic graph additions belong in ToolKit only under a separately approved task; Breed replay meaning remains in Breed. Published ToolKit 0.8.0 and actual resolved contracts are the starting point; no new API or dependency is assumed.

## Protected behavior and invariants

- Breed remains the authority for states, permissions and execution. Replay and its comparison render observations only. No approval, intervention, editing, command dispatch, journal writes or execution controls enter the graph view.
- The selected source, mission/run and accepted revision define identity. A prefix cannot reveal later messages, transfers, outcomes, effects or counts. Historical unavailable effects stay unknown. Keep observed transfers distinct from possible paths; do not invent resources or topology absent from available evidence.
- Aggregate edges keep their owning identity and exact contributing event IDs for the selected prefix. Selecting a node/edge/label must lead to the corresponding existing details/timeline; a label remains associated with its owning edge. Explicitly handle removed or invalidated selections.
- Source and revision changes invalidate obsolete callbacks and late results, including when a later frame looks equal. Update accepted projection/evidence together. Define unavailable/last-good-stale/recovered policy for same-source failure versus source replacement before implementing it. A drawable stale graph must not permit current inspection or masquerade as a fresh frame.
- Geometry and local viewport are independent of replay meaning. Any local layout preference is a presentation-only capability and requires an explicit policy; durable layout editing is outside this slice. No source journal is modified by pan, zoom, Fit or selection.
- Preserve the accepted UI003 actor/role/name/time/status conversation design, existing Demo Preview, legacy Demo approval, gallery editing/JSON/title/recovery/connection contracts and the ordinary Reload-feedback correction. No conversation or visual-editor redesign.

## Proposed acceptance criteria

1. One separately identifiable read-only Replay comparison consumes the shared renderer and real ReplayProjection data without a duplicate execution or graph framework. INITIAL_GATE selects the exact insertion/fallback boundary; do not migrate every tab at once.
2. Existing origin/event/latest selection, Prev/Next, Refresh, last handoff and unavailable selected-event behavior preserve their semantics. Unknown/result endpoints remain explicit. Aggregation and inspection agree with the selected prefix, including repeated messages, reverse navigation and a changed source.
3. Pure projection/admission tests show valid frames, invalid input, no future-data leakage, stable identity, aggregate event ownership and atomic publication. Saved pointer, focus and viewport callbacks cannot affect a different source/revision or disposed/deactivated view. Characterize before refactoring; do not reconstruct historical TDD.
4. Provide an announced, bounded Compose Showcase with a discreet moving cursor, real focus/hover behavior and explicit reset/refresh/revision transitions. Compare the same synthetic recorded journal in old/new views at narrow/wide and light/dark states before the necessary isolated IDEA run. Use the existing UI workflow and one-variable refinement gates.
5. In private acceptance, inspect actual authorized missions001–004 with the shared Replay view at named representative revisions. Verify exact source/run/revision mapping, historical outcomes only where recorded and unchanged journal hashes. Inspect catalog/source availability at preflight; missing access or journals are an explicit blocked/open criterion, never silently replaced by synthetic success. Private journals, screenshots and provenance remain outside Git and the plugin ZIP.
6. Plan installed-ZIP acceptance up front: actually activate the new Replay comparison, inspect a node and aggregate transfer, change revision/source, switch away/back and remove/dispose it. Confirm legacy isolation and revoked callbacks. Include actual unavailable/stale/recovered display observations where the chosen contract exposes them. State keyboard-only selection and semantic-action checks precisely, rather than relabelling focus as a selection transition or text absence as a universal capability audit.
7. Complete affected local regressions and full exact-candidate Core/Lab CI, build, Plugin Verifier, package provenance and installed smoke. Preserve native Replay overflow-menu assertions and real cursor-motion requirements. New opt-in UI must not silently break navigation. No GUI-test rewrite unless a demonstrated dependency needs an approved bounded correction.

## Gates and economical execution

Separate owner start → read-only independent Reviewer planning → INITIAL_GATE. Owner approval then permits independent Implementor planning and dialogue to PLAN_GATE. Agree first-consumer boundary, prefix/admission rules, smallest implementation stage, observable failure cases, estimates and model/level/round ceilings there. No provider allowance or automatic extension is granted by preparation.

Use small Compose refinement gates with announced Showcases, then the necessary installed IDEA integration after visual acceptance; no IDE relaunch for each layout tweak. Run builds/tests serially with bounded memory. Make human visual acceptance, technical evidence, independent source review, authenticated delivery verification and final closure distinct. Final handover and review require the five committed evidence categories. A later source integration does not approve any parent mission gate or authorize main merge.

## Carried follow-ups and exclusions

UI004.e follow-ups remain separately scoped: stronger per-state semantic-action and keyboard-only selection evidence; simpler reflective lifecycle harness and explicit display ownership; defensive reprojection/state/measurement costs; native/accessibility/fractional-density/platform and historical recovery coverage; distribution/classpath/licensing analysis. Take only the checks necessary for this consumer into its acceptance plan. The Reload-feedback fix and its combined headless/CI integration are complete on `4887a5e`; stronger native ordinary Reload visibility remains unproven. Original Mission004 historical TDD gap remains. Private closure and integration records preserve earlier failures and the invalid Wayland launch incident; no new proof is inferred from them.

Defer graph editing, new creation/deletion/property tools, subgraphs, runtime configuration, approvals/interventions, multi-mission orchestration, bridges/role configuration, archive implementation, ToolKit research modules and marketplace/CD. No user-plugin installation or main merge is part of preparation.

## Mandatory policy and accounting

Apply [CSA policy](csa-policy.md), [human-readable evidence](human-readable-review.md), [usage accounting](usage-accounting.md), [onboarding](https://github.com/evoleq/breed/blob/8d06f515b25a8e5d82eddf59d6abfec723b348d0/docs/agent-onboarding.md), [operator shift](https://github.com/evoleq/breed/blob/8d06f515b25a8e5d82eddf59d6abfec723b348d0/docs/operator-shift.md), [interactive UI workflow](interactive-ui-mission.md) and the privately pinned CSA Coding Manifest. CSA, functional composition, explicit state/effect ownership, presumption of reuse and actual Evoleq/ToolKit structures are binding for planning, implementation and review. Compare each abstraction with the smallest adequate alternative; no speculative Store or copied lifetime framework. Missing functional structures must be reported for a separate decision.

Estimate before each bounded step and record actual elapsed/active time when measurable. Separate Operator, Implementor, verification, architecture review and human refinement. Record requested/configured/observed provider/model/level, input/cache/output, known credits and partial coverage. Unknown metrics remain unknown, cached/reasoning subsets are not added and overlapping wall intervals are not active labor. Preparation is Operator-only. Proposed first Reviewer: GPT-6.3-astra Medium, at most one 180-second call, only after a separate owner start and preflight; subsequent roles/budgets remain gate decisions. No runtime is initialized to inspect this preparation.
