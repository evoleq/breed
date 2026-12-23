# Breed Lab UI 002 · Iterate on a real component

**Accepted through UI 002.1 · DONE** · 23 December 2026 · [Roadmap](breed-lab-roadmap.md)

Mission `breed-lab-ui-002` · Branch `feature/breed-lab-ui-002` · Product parent `b26c172d36b25ac05d61022905a4df05a1884cc8` from [#33](https://github.com/evoleq/breed/pull/33). The original UI 002 journal remains at revision 57. The separate verification cooperation UI 002.1 closed at revision 15 on [ad36963](https://github.com/evoleq/breed/commit/ad36963cf595c435f855a1ac26d01d1e4f005e9c).


## Outcome and evidence

The [developer gallery](../breed-lab/mission-preview.md) exercises the shared Mission panel without installing the plugin between edits. Compact viewer-relative badges and conversation cards are preview features. The installed panel shares the adaptive header and protects against approval on stale cards. [Core CI](https://github.com/evoleq/breed/actions/runs/51289902768) and [Lab CI](https://github.com/evoleq/breed/actions/runs/51289902749) passed for the accepted candidate. The earlier negative review remains in the record. A renewed independent review accepted the candidate after the owner recorded two historical exceptions.

- **B1.** A pre-extraction [installed baseline](https://github.com/evoleq/breed/actions/runs/51175321033) exists. Dedicated characterization before extraction is incomplete.
- **B2.** Surviving captures show the original layout, the inline edit and the adaptive edit. Original save-to-visible intervals are unavailable. Launch timings cannot establish faster iteration.

## Follow-up work

1. Check whether Mission callbacks survive content disposal. Exercise queued approval and delayed publication in an isolated IDE.
2. Keep mission identity in approval feedback when several missions share a revision or a later read fails.
3. Bind smoke evidence to the intended project, mission, revision and section. Reject unrelated text and conflicting receipts.
4. Keep startup and close diagnostics separate. The original intermittent shutdown cause remains unresolved.
5. For UI 003, characterize the baseline before extraction. Collect paired images, synchronized save and visible-frame times, restart mode, feedback and per-role consumption from the first edit.

The sections below retain the original planning brief.

## Owner task

Open one actual Breed Lab component, choose a synthetic state, discuss a visible change, see it rendered and try another change without reinstalling the plugin. Supply a repeatable command or IDE action and accessible local render artifacts. A broken image link cannot serve as visual evidence.

## Questions for independent planning

Inspect the module build and the following files under [the Lab package](../breed-lab/src/main/kotlin/org/evoleq/breed/lab) at the product parent. Cite exact lines and installed versions.

- Start with a visible part of `ui/MissionPanel.kt`. Trace state and callbacks to `LocalMissions.kt`. Compare a smaller existing control in `ui/ReplayPanel.kt` if isolation is expensive. Identify the minimum state and a callback the owner can exercise.
- Compare IDE `@Preview`, a small developer-only Compose gallery and an isolated IDE host. Evaluate Hot Reload separately as an optional acceleration. Verify compiler, classpath, Jewel theme, IntelliJ application services and disposal in the chosen environment. A composable alone does not demonstrate preview support. Reproduce the earlier standalone Jewel initialization risk safely.
- Prefer the smallest working route using the same rendering function as production. If a standalone host needs IDE services, show the limitation and propose an isolated host at the gate. If every route requires installation per edit, return with evidence for a scope decision.

## Boundaries and checks

Apply [CSA](csa-policy.md), the supplied coding manifest, [review evidence](human-readable-review.md) and [usage accounting](usage-accounting.md). Evaluate existing ToolKit structures against an actual need. Report missing structures before adding abstractions. Keep synthetic inputs immutable, projection deterministic and effects behind injected callbacks. The host owns theme, windows, resources and cleanup. No journal discovery, network, real approvals, persistence or personal IDE changes. Keep preview dependencies and fixtures out of the shipped ZIP.

1. From a clean checkout reproduce the chosen host. Show normal, busy and missing or long content at narrow and wide widths in light and dark. Use only supported states. Name any unrepresentable state at planning.
2. Exercise an enabled action once against a recorder and prove a disabled action emits nothing. Show no live dispatch and a clean close and reopen. Characterize existing behavior first. Record genuine failures, green runs and refactoring separately.
3. Render two successive small edits to the same component. Record the initial render time and each edit-to-visible time, restart or reload, files read and changed, owner feedback and reversibility. Keep before and after examples comparable. Provide a usable fallback when reload fails.
4. Compare the same state inside isolated IDEA with the packaged candidate. Check text, clipping, focus, contrast and action semantics. Explain differences. Check module tests, ZIP contents, existing CI and GUI smoke coverage against the candidate. Keep private evidence outside Git.
5. Report component changes separately from host and adapter work. Record human decisions, rounds, corrections, elapsed time and observed tokens per role including operator, cached input and coverage gaps. A faster refresh alone cannot establish lower development effort.

UI 003 owns provisional visual foundations. UI 004 and 005 will challenge them with conversations and graphs. Defer redesign, mission discovery, schema changes, publishing and broader IDE support. Do not copy production UI into a parallel mock implementation.

## Decisions

After explicit start, reviewer planning only through INITIAL_GATE. Present alternatives, failure case, evidence and recommended component. At PLAN_GATE agree the smallest slice, timing method, reproducible matrix, dependency policy and round budget. Propose two implementation rounds and one correction before reassessment. Escalate new dependencies or missing permissions. Obtain explicit authorization for implementation, isolated GUI execution, candidate publication and final acceptance at the applicable gates. At FINAL_GATE show working renders, independent source review, regressions, limits and remaining design questions. No merge or installation is implied.
