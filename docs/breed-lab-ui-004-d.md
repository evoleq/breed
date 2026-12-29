# Breed Lab UI 004.d — Contextual group editing

**DONE** · Accepted candidate `96fa5b13a8e9e2125d3f21a354829e0c3ae1e664` · Runtime revision64 · Branch `feature/breed-lab-ui-004-d` · Integrated by fast-forward into `feature/breed-lab-ui-004` · [Breed #37](https://github.com/evoleq/breed/issues/37).

Accepted outcome: custom synthetic layout-group title editing through the own-group/shared title dialog, pure ToolKit-backed transition, locked atomic title-only JSON write, correlated receipt and explicit uncertainty recovery. Ordinary title-enabled Reload works without connection presentation while protected connection-fixture rules remain.358green headless tests, accepted independent whole-slice final review and exact candidate packaging/Plugin Verifier/IDEA Tool Window smoke. Parent CI: [Core SUCCESS](https://github.com/evoleq/breed/actions/runs/52491207408) and [Lab SUCCESS](https://github.com/evoleq/breed/actions/runs/52491207421), exact `96fa5b1`.

Thirteen historical feedback observations were individually reconciled at their original evidence scope. Nonblocking follow-ups: title-only ordinary Reload failure feedback, receipt/context noise, nullable/obsolete helper maintenance and targeted native evidence. Earlier52native8+2 and historical Mission004 TDD gap remain scoped; no full current-candidate matrix/lifecycle/accessibility claim. No source change or main merge was part of closure.

## Historical preparation proposal

The remaining sections record the original preparation and proposed boundaries, not current runtime state or a new execution authorization.

Preparation only. No runtime, role dispatch, implementation, installation or merge is authorized. This is a proposed successor slice, not a previously approved implementation plan. A separate start first permits independent Reviewer planning to INITIAL_GATE.

## Proposed small next slice

Continue the inherited [contextual editing contract](breed-lab-ui-004.md#ui-004c--contextual-editing) by editing an existing synthetic group's display title from its own right-click menu, with a keyboard equivalent. UI 004.c implemented session-only node titles; it did not complete editing for every graph target. Existing draft-edge caption editing already exists and must not be reimplemented.

Inventory built-in versus user-created groups and current persistence ownership before selecting the first supported target. Prefer one already supported editable group kind and one existing dialog composition. If correct group-title behavior requires a broader persistence or identity redesign, report the conflict at INITIAL_GATE and propose a smaller slice. Do not silently add an overlay that competes with the current group definition authority.

The first comparison should show the existing menu and the smallest proposed title editor on a frozen fixture. Preserve accepted conversation UI, group membership/placement, connection gestures, inline labels and node-title editing. Groups remain graph elements, not subgraphs. No conversation or graph-renderer rewrite.

## Decisions required before implementation

- Identify the actual group ID, title source, definition owner, projection and serialized representation. Distinguish built-in and custom groups. Decide whether title changes are session-only or explicitly saved through the existing definition/layout contract. Do not infer this decision from UI 004.c's node-title lifetime.
- Specify validation, duplicate names, Unicode limits, unchanged-title behavior, cancel, dismissal, stale target/source and late callbacks. Reuse existing title normalization only where its contract genuinely applies.
- Specify transaction admission before source observation or effects. Preserve current generation/token correlation, ownership, queued saves, pending reload guards, Reset, Reload, disposal and last-good publication.
- Leave deletion, cascading edges, arbitrary node creation, semantic save, undo and editing other element properties for separately approved slices. No runtime component, mission journal or historical event may be edited.

## Mandatory CSA and reuse

Apply [CSA policy](csa-policy.md), [human-readable evidence](human-readable-review.md), [usage accounting](usage-accounting.md), the privately pinned Coding Manifest and [interactive UI workflow](interactive-ui-mission.md). The operator supplies onboarding and shift policies pinned separately from the product baseline before any future start.

Inspect these baseline symbols before proposing replacement: `GraphTitleEdit.kt` for immutable title decisions and the shared callback admission guard; `PreviewPublication.kt` for last-good source/generation ownership; `GraphDesignPreview.kt` for actual menus, group-name editor and disposal; `GraphReload.kt` for matching emitted Install authority; group definition/JSON code for persistence. Confirm exact lines at planning, do not assume a generic group-edit API already exists.

Reuse actual ToolKit 0.8.0 Flow/Evolution and graph abstractions where their semantics fit. Keep pure validation/state evolution separate from Compose input and file effects. Reusable generic additions belong in ToolKit under a separate authorized task; Breed-specific interpretation remains here. No new Store, wrapper, dependency or replacement framework without a concrete counterexample and smaller-alternative comparison.

## Verification and visual refinement

Characterize the unchanged group behavior first. Execute real failing regression tests before each behavioral change, distinguishing assertion failure from compilation/environment failure. Test success, invalid input, no-op, cancel, stale callbacks, target removal/source replacement, busy/reload/closing, and failure recovery. Preserve IDs, memberships, bounds, positions, incident edges, label association and unrelated titles. Assert zero writes for rejected/cancelled edits and explicitly decide expected writes for acceptance.

Use both synthetic process and irrigation consumers where the chosen group kind exists. Announce an A/B Compose Showcase, reuse discreet cursor and actual cursor changes, explicit reset/reload and pauses. Compare affected light/dark and narrow/wide views. Human visual acceptance is separate from functional and host evidence. Prefer headless regression checks and Compose first; isolated IDEA comparison is a final integration check only when the changed boundary requires it.

INITIAL_GATE selects target, lifetime, first comparison and economical budget. PLAN_GATE approves the joint plan, red-before-code checks and refinement limits. Later formal handover and independent review bind the exact SHA and five source categories before FINAL_GATE. No automatic retries or budget extensions.

## Accepted baseline and retained follow-ups

UI 004.c is DONE at revision 25 on `a31b976`. Parent UI 004 was fast-forwarded to the same SHA. Parent [Core CI](https://github.com/evoleq/breed/actions/runs/52396148034) and [Lab CI](https://github.com/evoleq/breed/actions/runs/52396147898) passed, including installed-ZIP IDEA and delivery checks. The independent final review accepted the unchanged candidate without blocking findings. Operator evidence records 292 passing Lab tests; this is inherited evidence, not a new execution by this preparation.

Retain long-title/status clipping in fixed cards and stronger stale-versus-completed callback invocation assertions. Preserve historical TDD deviations and the exact native/accessibility/pixel evidence limits. The full eight-case matrix and delayed-save closure checks belong to earlier candidates; do not relabel them as rerun on this baseline. Current interactions and title editor remain gallery/test-source features. Production Tool Window adoption is separate and still required.

Private recovery commit `e69a4c8` remains outside the product. Reconcile current runner capabilities before start; never silently merge the old patch or change the global runner. Follow applicable onboarding and operator-shift instructions.

Separate infrastructure follow-up [#72](https://github.com/evoleq/breed/issues/72) prepares a pinned reusable GUI-test environment. The previous Lab job took 36m15s, including a 26m7s package download. Do not implement that task inside this UI slice.

## Accounting and future start

Record prospective estimates separately from ceilings, actual elapsed time and measured active time where available. Attribute operator coordination, implementation, verification, architecture review and human refinement separately. Include actual provider/model/level, input/cache/output, known credits and partial coverage. Unknown metrics remain unknown; overlapping wall intervals are not additive active labor.

Preparation grants no provider budget. For a later independent Reviewer start, propose one GPT-6.3-astra Medium call up to 180 seconds, or a separately selected cheaper model within approved ceilings. Verify configured versus actual model/effort capabilities and role limits before dispatch. Planning must propose subsequent budgets for separate owner decisions. No mission is started by this document.
