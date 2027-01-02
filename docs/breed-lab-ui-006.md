# Breed Lab UI 006 · IDE workflow

## Delivered catalog increment

The compact project-local catalog is integrated through
[PR #85](https://github.com/evoleq/breed/pull/85); its native OCR correction is
integrated through [PR #86](https://github.com/evoleq/breed/pull/86) at
[01933fe](https://github.com/evoleq/breed/commit/01933fe9782ff2e82af9f702afe8ce6db3b47c5c).
[Core](https://github.com/evoleq/breed/actions/runs/53298121829) and
[Lab](https://github.com/evoleq/breed/actions/runs/53298121698) passed: 496 tests,
plugin verification, packaging/provenance and installed-IDE checks.

Delivered: compact summaries, independent chevron details, readable decisions
and history, exact source/mission identity and context-preserving Graph/Back/
refresh. This does not claim delivery of all proposals below: manual Replay
input feedback, focus diagnosis, historical filters and broader hierarchy remain
separate. [UI 007](breed-lab-ui-007.md) prepares endpoint editing in the local
editor. The original preparation below is historical; its hold does not override
this integrated delivery, nor grant authority for future work.

## Original preparation

**Historical preparation · 2027-01-02.** Product baseline:
[1337b67](https://github.com/evoleq/breed/commit/1337b67d289fb66a9f7f267f6c8b41b1b5f50255).
Preparation grants no start, implementation, installation or merge authority.
This is the UI-prefixed milestone, distinct from process mission 006.

## Delivered foundation

UI 004's local editor and UI 005's first selected-mission read-only stage are
integrated. The replay-error correction is integrated through
[PR #84](https://github.com/evoleq/breed/pull/84).
[Core](https://github.com/evoleq/breed/actions/runs/53256929419) and
[Lab CI](https://github.com/evoleq/breed/actions/runs/53256929396) passed on this
baseline: 471 Lab tests, packaging, Plugin Verifier and installed-IDE smoke.
Retain existing API warnings and the distinction between this delivery evidence
and historical mission acceptance. Later UI 005 editor capabilities are separate.

Reuse the accepted conversation components, catalog authority, source capture,
Mission/Replay acquisition admission, graph projection, renderer and inspection.
A compact catalog is an entry to those views, not a replacement for them.

## First proposed slice: find a mission and return to it

The current list renders every mission's history inline. A long first history
can hide subsequent mission entries. Compare compact expandable entries against
that baseline through the same production component in a Compose showcase.

- Keep mission identity, phase, revision and source origin visible in the summary.
  Distinguish an expandable history from the existing Graph action. Preserve
  existing approval visibility and authorization; collapsing is no approval.
- Allow selecting a known mission/source and retain a manual source-entry path.
  Preserve the distinction between project-local Mission sources and explicitly
  authorized external read-only Replay. Do not silently add an external source
  to the approval-capable project catalog.
- Preserve selection and expansion by stable source/mission identity on refresh
  and on return from graph inspection. Never use a display label or list index
  as identity. Specify removal, duplicate identity and failed-refresh behavior
  before implementation.
- Make manual input understandable: field-level required/identity feedback,
  clear local/external provenance and a visible positive recovery path.
  Evaluate single-line editing and boundary-whitespace feedback; do not silently
  weaken or normalize away an identity authorization check.
- Keep the existing acquisition/revision guards. A stale selection, changed
  source or failed refresh cannot retain an obsolete approval capability.

This is a proposal for the next independent planning round, not an approved
implementation plan. The initial gate selects the smallest end-to-end catalog
slice. Do not make every remaining roadmap item a prerequisite for its delivery.

## Acceptance proposal

| Trajectory | Required observation |
| --- | --- |
| Several missions with long histories | All summaries are discoverable without scrolling through another mission's entire history; expand/collapse retains the accepted message presentation. |
| Select, inspect graph, return, refresh | Source/mission identity and supported UI context survive; a changed or removed source has an explicit outcome rather than selecting another run. |
| Known and manual sources | Local/external provenance remains visible; manual external acquisition still requires the existing explicit authorization and stays read-only. |
| Invalid input and recovery | Missing/ambiguous/whitespace-bearing input has understandable feedback, no unintended file access or execution, then a fresh valid retry succeeds. |
| Busy, stale and failed acquisition | No obsolete approval or wrong-source callback; errors and last-valid data follow existing retention contracts. |
| Keyboard and layout | Expansion, selection and return have accessible names and focus; compact/wide and affected light/dark states have no hidden essential controls. |
| Existing consumers | Mission approvals, Replay, Demo, editor and paired graph evidence retain their independently owned behavior. |

Characterize before changing contracts and retain actual RED/GREEN evidence.
Prefer pure typed decisions with explicit effects; inspect the real ToolKit 0.8.0
contracts instead of inventing wrappers or a parallel store. Generic reusable
graph changes belong in ToolKit.Graph under their own scoped authorization.
Breed keeps mission semantics, authorization and IDE resource ownership.

Use the [CSA policy](csa-policy.md) and
[interactive UI template](interactive-ui-mission.md).
Announce each showcase, identify the single comparison and pause at the visual
gate. Prefer headless routine checks and Compose before one bounded installed
IDE comparison. Warn before taking the owner's mouse. Check available RAM before
builds or IDE starts; reuse checked artifacts and serialize expensive work.
Record estimate/actual effort, verification/wait time and observed usage per role,
including Operator; unknown metrics remain unknown.

## Remaining milestone work, selected separately

- Diagnose Tool Window collapse on focus transfer: first check docking/settings,
  then demonstrate any lifecycle defect before changing ownership.
- Reversible Closed/archived visibility filters and historical retrieval. Define
  classification from actual outcomes; HALTED is not silently relabeled DONE.
  A catalog filter never mutates a journal or resumes/dispatches a mission.
- Broader history/graph navigation, catalog hierarchy and stable semantic GUI
  observation, only where a chosen workflow needs them.

The next start, if separately authorized, is independent Reviewer planning to
INITIAL_GATE. Joint planning, implementation, visual acceptance, final review,
publication and installation keep their existing human boundaries. No new
runner phase, runtime, dispatch or automatic polling is introduced here.

Endpoint reconnect, connection/title persistence, appearance profiles, graph-based
runtime actions, bridges, role performance controls, general graph research and
subgraph simulation remain separate. Existing nonblocking follow-ups stay visible
without reopening accepted deliveries or fabricating historical TDD evidence.
