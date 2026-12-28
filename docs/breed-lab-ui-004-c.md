# Breed Lab UI 004.c — Contextual editing

**PREPARED / HOLD** · Product baseline `23199a4eca54fdac19a88ed82826ccb39937a60d` · Branch `feature/breed-lab-ui-004-c` · Parent `feature/breed-lab-ui-004` · [Breed #37](https://github.com/evoleq/breed/issues/37).

This preparation grants no mission start, model dispatch, implementation, installation or merge.

## Intended workflow

In the existing synthetic Compose gallery, right-click a graph element and edit it through its own contextual menu. Keep the accepted UI 003 foundation and UI 004.a membership and UI 004.b connection behavior. Use primary drag for action and secondary click for editing, without a persistent tool mode. Keep a keyboard equivalent.

The inherited UI 004 contract offers an edit dialog for every target, including background, and deletion options for targets other than background. Background offers creation of a new node. A group menu adds existing nodes as members. Node menus assign membership. These are distinct operations. A group remains a graph element, not a subgraph.

The Reviewer must inventory actual `GraphTarget` and hit capabilities before promising targets. Preserve label ownership by edges and distinguish observed topology from transient drafts. Never treat a missing target as an observed edge. Explicitly classify graph/background, node, group, edge and label support. If a target is absent, propose a bounded refinement rather than inventing runtime semantics.

## Planning decisions before implementation

- Choose the first small comparison and its exact editable properties. Prefer one existing component menu and a small edit dialog over a broad editor rewrite.
- Decide which fixture elements may be edited and how draft identities remain stable. Observed mission events and real runtime components remain read-only.
- Decide deletion, incident-edge and label behavior, group membership effects, confirmation, cancellation and undo expectations. Preview impact before destructive draft operations. No cascade rule is assumed.
- Decide transient lifetime versus explicit save. The proposed economical first slice is session-only synthetic edits. This is a proposal requiring owner approval. Do not mix semantic content into layout JSON schema 4.
- Decide validation, transaction admission, cancellation, stale target handling, reload and close behavior, error presentation and accessibility.
- Keep color profiles, general projected edge endpoints, subgraphs, cable bundling, execution interventions and new ToolKit research as separate follow-ups.

## Architecture and reuse

Follow [mandatory CSA policy](csa-policy.md), [human-readable evidence](human-readable-review.md), [usage accounting](usage-accounting.md), [onboarding](https://github.com/evoleq/breed/blob/3cbc56b4c142a3e0abf069bcbc3dfc79899c9bbf/docs/agent-onboarding.md), [operator shift](https://github.com/evoleq/breed/blob/3cbc56b4c142a3e0abf069bcbc3dfc79899c9bbf/docs/operator-shift.md) and the privately pinned CSA Coding Manifest. Review the existing implementation before proposing replacement.

Reuse the ToolKit 0.8.0 graph model and actual Flow/Evolution APIs. Use typed intents and errors, immutable domain state and pure decisions. Preserve explicit effect owners. Keep topology, interpretation, geometry and persistence distinct. No new Store, lens, effect wrapper or type algebra without a concrete benefit and compatibility check. Generic reusable graph functionality belongs in ToolKit through separately authorized work. Breed-specific semantics remain in Breed.

Trace hit → menu target → typed edit proposal → validation → atomic accepted draft → projection. Opening a menu is a query. Mutation begins at explicit editing intent, with validation at transaction entry. Preserve graph ownership, existing queued saves and pending reload guards. Cancellation and rejected edits must preserve state and produce no writes.

## Gates and acceptance proposal

1. INITIAL_GATE selects the first comparison, target support, deletion/storage questions, role budgets and read-only inventory.
2. PLAN_GATE approves the shared plan, characterization, actual red-before-code tests, first implementation slice and refinement budget.
3. Visual refinement gates compare announced Compose Showcases on frozen fixtures. Reuse guided/unattended workflows, discreet cursor and actual cursor changes, explicit reset/reload and pauses at decisions. Compare both themes and narrow/wide views only where affected. No repeated IDEA starts for ordinary layout refinement.
4. Integration verification follows visual acceptance. A real host test is required when the change affects actual composition or disposal. Installed-ZIP CI alone does not establish a specific delayed-save shutdown path.
5. Formal handover uses the exact candidate SHA and five required source categories, each selection at most 40 lines and at most ten selections overall. Candidate-specific verification and independent review precede FINAL_GATE. The owner decides closure.

Proposed acceptance includes edit/cancel/invalid/stale paths, safe missing targets, explicit deletion impact, stable identities, retained prior layout and connection behavior, zero runtime execution and zero unintended storage. Preserve both synthetic process and irrigation consumers. The Reviewer must turn these into testable criteria for the selected slice before implementation.

## Inherited evidence and open work

UI 004.b is DONE at revision 48 on `23199a4`. Its independent final review accepted the gallery scope. Parent integration is a fast-forward to the same SHA. Parent CI [Verify Breed](https://github.com/evoleq/breed/actions/runs/52285505887) and [Verify Breed Lab](https://github.com/evoleq/breed/actions/runs/52285505736) passed, including ZIP and installed-IDE checks.

The operator reported 219 UI tests across 40 suites green. Historical TDD gaps remain. In particular R4 tests were added and attempted first but the initial execution failed before tests. Actual delayed ordinary-write disposal with an open menu or caption remains a nonblocking follow-up. Characterize that path before modifying lifecycle code.

The separate local recovery commit `e69a4c8` is outside this baseline. A private patched pilot was used for mission closure. Global runner and main must be reconciled independently before a future start. Never silently merge the old recovery patch into a newer runner.

All UI 004.a/b interactions currently live in gallery/test source. Production Tool Window adoption is separate. This preparation changes documentation only.

## Accounting and limits

Keep operator coordination, implementation, technical verification, architecture review and human refinement effort separate. Record actual provider/model/level, input/cache/output, known credits, elapsed time and coverage. Unknown metrics remain unknown. Lower-cost choices may be used within approved role ceilings. No upward change or additional dispatch without owner authorization.

A later start should propose an economical Reviewer planning budget, followed by separately approved planning and implementation calls. No call budget is granted by this preparation. Do not start a runtime to check readiness.
