# Breed Lab UI 005 · Mission graph and editor completion

Roadmap allocation, 2027-01-01. **Not started.** No runtime, role dispatch,
implementation budget or gate approval is created by this document.

## Foundation and bounded slices

Reuse delivered [UI 004](local-graph-editor.md) at `2bddb67`, the accepted UI 003
conversation components, shared renderer/hit scene, typed projection and ToolKit
0.8.0. Follow the [CSA policy](csa-policy.md): pure decisions, explicit effect
owners, existing abstractions and source-pinned reuse before replacement.

1. **Selected mission, read-only first.** Transfer the unfinished Mission-tab
   adoption from UI 004.g. Render the selected run through the existing shared
   projection. Keep graph and cards on the same source/revision; selection opens
   existing inspection with a return path. Distinguish current, historical,
   missing, stale and failed acquisition states. Refresh/recovery must retain
   the last valid view under the existing admission rules. Do not redesign the
   conversation or authorize execution from geometry.
2. **Local editor completion.** Reconnect an existing local draft's source or
   target, with validation, cancel and atomic acceptance. Persist new local
   connections and node titles across reopening, separating content from layout
   and defining compatibility/recovery before writing. These capabilities are
   currently absent; they are not required to relabel UI 004 as delivered.
3. **Visual profiles.** Make accepted graph/label appearance configurable through
   profiles, preserving the current defaults. Broader shapes, tangent handles,
   edge-to-edge or label endpoint editing need a separately chosen slice.

Each slice needs its own bounded plan, characterization/regression tests and
human acceptance. Use Compose showcases before the final installed-IDE check;
headless checks remain the routine path. No replacement graph renderer or
parallel graph store is proposed.

## Completion and exclusions

Accept read-only selected-mission adoption only with consistent graph/card
provenance, selection/return, stale/reload checks and authorized real-history
coverage. Accept local editor completion only after reopen/round-trip and
invalid-endpoint/cancel checks. Do not infer persistence from in-session success.
Plan remaining profile work explicitly rather than adding an indefinite series
of delivery prerequisites.

Actual approval, reply and intervention through the graph remain a separate
owner-authorized runtime-action slice: first compare actionable, stale,
unauthorized and replay states. Breed alone decides authority and transitions.
No runtime write is authorized by this roadmap. Process definition editing,
resource management and role configuration retain the separate 006–009 process
sequence. ToolKit research, subgraph simulation, CoEvolution and general
interaction-framework development are not UI 005 completion requirements.

## Prepared baseline and first acceptance gate · 2027-01-01

Preparation is based on [`64f498f`](https://github.com/evoleq/breed/commit/64f498fe8de947585f23203b20ede600a278db70).
Its [Core CI](https://github.com/evoleq/breed/actions/runs/53126973234) passed;
product-code verification remains the delivered `2bddb67` Lab baseline. Neither
preparation nor earlier Replay acceptance establishes this new Mission-tab view.

The first bounded stage is the selected-Mission-tab read-only graph inherited
from UI 004.g. It keeps existing conversation cards and manual refresh. The next
start decision would permit independent planning only; implementation needs its
later plan gate. Reconnect, content persistence and profiles follow through
explicit stage decisions and are not part of this first implementation budget.

| First-stage contract | Acceptance observation |
| --- | --- |
| Source identity | Selected mission, source, acquisition and captured revision agree; mismatches are visible. |
| Projection and inspection | Existing shared graph and paired evidence; known prefix only; inspect a node, aggregate edge or label and return to existing cards. |
| Refresh and failure | Source/revision changes revoke stale callbacks; unavailable/stale/recovered states are explicit and a fresh positive recovery is demonstrated. |
| Authority | Read-only graph cannot enable approvals or dispatch work; existing Mission approval behavior remains unchanged. |
| Delivery | Announced Compose comparison, then one bounded installed-plugin check, affected regressions, exact-candidate CI/ZIP provenance and independent review. |

Reuse [MissionPanel](../breed-lab/src/main/kotlin/org/evoleq/breed/lab/ui/MissionPanel.kt),
[MissionCatalog](../breed-lab/src/main/kotlin/org/evoleq/breed/lab/host/MissionCatalog.kt),
[ReplayGraphSlot](../breed-lab/src/main/kotlin/org/evoleq/breed/lab/ui/ReplayGraphSlot.kt),
[ReplayRequests](../breed-lab/src/main/kotlin/org/evoleq/breed/lab/host/ReplayRequests.kt)
and [failure publication](../breed-lab/src/main/kotlin/org/evoleq/breed/lab/ui/ReplayPublication.kt).
Compare direct reuse with only the narrow extraction the new consumer actually
requires. Preserve domain/geometry separation, actual ToolKit composition and
one authority for each effect. Broader lifecycle/platform work is selected only
when needed to satisfy this consumer's contract.

## First-stage delivery update · 2027-01-01

The preparation statements above describe the original baseline. The first
selected-mission read-only stage is now accepted on
[`7a2c746`](https://github.com/evoleq/breed/commit/7a2c746a96efe4e0264f123c01558ea33bcd7da9).
[Core CI](https://github.com/evoleq/breed/actions/runs/53180258990) and
[Lab CI](https://github.com/evoleq/breed/actions/runs/53180259160) passed, including
465 Lab tests, packaging, Plugin Verifier and the installed-IDE smoke check.
The authorized real-history check additionally covered selected-mission graph
inspection, refresh, stale input and recovery. These checks do not establish
all platform disposal timings or every native label/keyboard/theme combination.

The Mission view reuses the shared graph renderer and ToolKit 0.8.0. Graph and
conversation cards retain their captured source/revision, and inspection returns
to the existing conversation. Obsolete callbacks are revoked on source changes
and content removal. The graph remains read-only; existing approval controls
remain separate and Breed retains execution authority.

UI 004 is integrated through [PR #82](https://github.com/evoleq/breed/pull/82).
UI 005 publication and current-main integration verification are the next delivery
steps. Local endpoint reconnect/persistence, appearance profiles and execution
through the graph remain separately authorized follow-up work. This update does
not imply that those later capabilities have been implemented.


## Delivery update · 2027-01-02

The first read-only selected-mission stage is integrated through
[PR #83](https://github.com/evoleq/breed/pull/83). Subsequent bounded Replay
diagnostics are integrated through [PR #84](https://github.com/evoleq/breed/pull/84)
at [1337b67](https://github.com/evoleq/breed/commit/1337b67d289fb66a9f7f267f6c8b41b1b5f50255).
Exact-main [Core](https://github.com/evoleq/breed/actions/runs/53256929419) and
[Lab](https://github.com/evoleq/breed/actions/runs/53256929396) passed, including
471 tests, packaging, Plugin Verifier and installed-IDE smoke. Earlier
preparation/integration-pending statements above are historical snapshots.
Local reconnect/persistence, profiles and runtime actions are still separately
authorized work; [UI 006](breed-lab-ui-006.md) owns the prepared catalog/IDE workflow.

## Successor allocation · 2027-01-02

[UI 007](breed-lab-ui-007.md) now prepares the existing-arrow source/target edit
that was previously listed here. This transfers planning ownership only; it is
not an implementation or start. Connection persistence, appearance profiles and
other editor proposals remain independently scoped. The original requirements
above retain their historical status.
