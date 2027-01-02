# Breed Lab UI 007 · Edit arrow endpoints

**Design brief · proposed, not implemented.** Baseline:
[01933fe](https://github.com/evoleq/breed/commit/01933fe9782ff2e82af9f702afe8ce6db3b47c5c).
Preparation does not authorize implementation, execution, installation or merge.
UI 007 is distinct from process mission 007, the Gradle Kotlin DSL.

## Small outcome

Edit an existing editable local-editor arrow and change its source, target or
both. Preserve its identity, caption/label ownership and all unrelated graph
content and geometry. Keep the existing interaction vocabulary: right click
opens the applicable edit menu; left drag remains direct manipulation. Compare
an explicit source/target dialog first; endpoint dragging can be a later
refinement, not a prerequisite for the first useful result.

Mission, Replay and recorded execution evidence remain read-only. Distinguish
an editable local diagram from an observed graph; a visual edge never grants
runtime or approval authority.

## Actual starting point and reuse

- [GraphConnection.kt](../breed-lab/src/main/kotlin/org/evoleq/breed/lab/ui/GraphConnection.kt)
  already owns typed Node/Group endpoints, draft identity, caption variants and
  a ToolKit `Flow` returning `Evolution` for begin/move/release/cancel/caption.
  It has no reconnect action. Its eligibility rule rejects missing or foreign
  endpoints, self-links and duplicate ordered draft pairs.
- [GraphEditor.kt](../breed-lab/src/main/kotlin/org/evoleq/breed/lab/ui/GraphEditor.kt)
  owns the existing context menus, scene, connection session and effect wiring.
  Reuse production Compose content and its hit scene, not a second preview editor.
- [GraphEditorInterchange.kt](../breed-lab/src/main/kotlin/org/evoleq/breed/lab/ui/GraphEditorInterchange.kt)
  composes actual ToolKit graph/JSON validation, typed interpretation and external
  geometry. Its last-valid-publication and read-only edge reader are existing
  contracts, not permission to mutate observed facts.
- [GraphGroupTitleHostQueue.kt](../breed-lab/src/main/kotlin/org/evoleq/breed/lab/ui/GraphGroupTitleHostQueue.kt)
  shows existing queue, admission, cancellation and uncertain-write handling.
  Inspect and reuse applicable boundaries; do not pretend this title-specific
  implementation is already a generic transaction engine.
- The [editor guide](local-graph-editor.md) is authoritative about delivery limits:
  draft connections support nodes/groups and remain session-only. Layout and
  group-title persistence does not imply connection persistence.

## Decisions required before implementation

The first planning gate must classify session drafts, fixed/reference edges and
observed execution evidence. Propose the smallest useful editable first slice,
including whether a reference diagram needs an explicit local working copy.
Do not silently make every displayed edge editable, or advertise editing while
all existing local arrows remain ineligible. Explain that choice to the owner.

Reuse Node/Group endpoints for a first bounded slice if adequate. This is an
application boundary, not a universal restriction: the general graph model must
continue to permit more general element references. Labels/edges as endpoints
need an explicit interpretation and independently scoped extension. Do not
invent APIs or replace the accepted tuple model to implement a dialog.

The first slice may keep the documented session-only connection lifetime.
Persistent connection content requires a separately agreed storage contract,
reopen/recovery evidence and any necessary schema decision; do not silently
fold it into an endpoint edit or promise that it already exists.

## Required contracts

1. Menu opening is a query. Capture no mutation authority from menu rendering.
   Validate the current graph, edge identity, endpoints and edit intent on entry
   to the existing admitted/serialized edit boundary. Preserve the established
   human/system exclusion and host lifetime rules. Do not rebuild a universal
   actor framework as a prerequisite.
2. Represent change, cancellation and failure as typed decisions. Reuse real
   ToolKit composition and existing state ownership. Keep domain decisions pure,
   effects explicit and publication atomic. Preserve the last valid graph on
   rejection; no partial source-only/target-only update when both are submitted.
3. Keep the edited edge ID and its associated label/caption. Exclude that edge
   itself from duplicate-pair checks. Unchanged confirmation is a no-op, not a
   second connection. Preserve current self-link/duplicate policy unless the
   owner explicitly changes the interpretation.
4. A removed edge/endpoint, stale request, foreign scope, reload, cancellation or
   disposal must never update a different edge or resurrect an old callback.
   A rejected/cancelled edit performs no file write or mission action. An
   uncertain existing write must be reconciled before another mutation.
5. Keep geometry separate from graph content. Reroute through existing geometry
   and rendering composition; do not move unrelated nodes/groups or add a
   canonical grid. Preserve caption variants, including hidden labels.

Generic reusable graph structures belong in Evoleq/ToolKit's graph module under
separate scoped authorization. Breed retains editor interpretation, mission
semantics and IDE effects. Inspect the published 0.8.0 implementation, existing
examples and tests; report missing functional structures before inventing them.
A parallel graph store, new wrapper framework or speculative abstraction is not
an acceptable substitute for reuse. Explain any storage/lens decision locally.

## Verification and visual refinement

Characterize creation, captions and invalid-drop behavior first. Add actual
RED/GREEN coverage for source-only, target-only and combined reconnect; stable
identity/labels; no-op/cancel; missing/deleted/foreign endpoints; self-link,
parallel/duplicate policy; stale request, busy/reload and disposal. Test the
pure transition separately from the UI/effect adapter.

Use the existing Compose gallery with a small announced showcase: create or
select an editable arrow, open its edit menu, change one endpoint, preview,
confirm, inspect and cancel a second edit. Compare source/target selection and
error feedback before choosing a variant. Show narrow/wide and affected themes,
keyboard focus and the real cursor states. Use visible pauses at decisions;
headless routine checks need no owner mouse. Warn before any mouse takeover.

Keep identity and last-valid-state assertions independent of OCR screenshots.
Retain existing native GUI checks and the three genuine OCR regressions. Reuse
checked artifacts, serialize expensive work and check available RAM before any
build or isolated IDEA start. Native integration follows visual acceptance and
its own explicit authorization.

Track proposed versus actual effort, changed contracts/consumers, reader context,
complexity and relevant runtime cost. Record usage/model/level separately for
each role including Operator; preserve cache subsets and unknown metrics. No
causal CSA benefit is inferred from this one change.

## Kept outside this increment

Connection persistence and appearance profiles, arrowhead-mode editing, Bezier
anchors/tangents, generalized endpoint semantics, graph runtime approvals,
bridges, role performance controls, subgraphs/simulation and the deferred type
algebra/CoEvolution/interaction/compiler research remain separate. Existing
conversation and Mission/Replay views are not redesigned.

Apply the [CSA policy](csa-policy.md), [onboarding](agent-onboarding.md),
[human-readable review](human-readable-review.md) and
[interactive UI workflow](interactive-ui-mission.md). The next separately
authorized step is independent planning; the first slice, budgets and unresolved
choices still require the existing human gates.
