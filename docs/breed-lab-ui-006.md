# Breed Lab UI 006 · IDE workflow

Roadmap allocation, 2027-01-01. **Not started.** This is the UI-prefixed milestone,
not process mission 006 (shared process model).

Reuse UI 004's delivered editor and UI 005's selected-mission projection. Preserve
the accepted conversation components and Breed's execution authority.

## Assigned work

- Offer known missions/sources in a selector with manual entry; retain source
  provenance, useful validation and the current selection on refresh.
- Investigate the reported Tool Window collapse on focus transfer. Check docking
  and user settings before changing lifecycle ownership. Preserve working editor
  close/reopen and project disposal behavior.
- Make selection, graph inspection, conversation/history navigation and return
  predictable in narrow/wide layouts, with keyboard focus and accessible names.
- Add a Closed/archived catalog view as a reversible visibility filter. Preserve
  real outcomes and revisions; retrieval opens read-only history and never
  resumes or dispatches work. Historical mission/experiment hierarchy is a later
  optional catalog extension, not a prerequisite for this milestone.
- Improve stable semantic GUI observation and synchronization where this workflow
  needs it, keeping installed-IDE tests. Broader IDEA compatibility, touch/device
  matrices and reflective harness replacement need separately bounded work.

## Acceptance and boundaries

A person can choose a known mission or enter a source, move between graph and
history and return without losing context. Focus changes do not unexpectedly
hide the view under the supported settings. Closed/archived retrieval preserves
journal/provenance and offers no execution action. Verify positive and invalid
source paths in Compose first, then the actual installed IDEA boundary.

Follow the [CSA policy](csa-policy.md), reuse ToolKit where semantically suitable,
and show new UI behavior through announced showcases. No mission is started by
this document. Bridges, role performance configuration, orchestration, bulk
exchange, generic geometry algorithms and research studies remain separate work.
