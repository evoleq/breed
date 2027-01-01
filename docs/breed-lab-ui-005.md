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
