# Breed Lab UI 001 · Follow a mission in the graph and its conversation

**Original preparation record** · 2026-12-22 · Product baseline `12061054d68b2963e7f8cab6d39485cf9dbb6204` · [PR #32](https://github.com/evoleq/breed/pull/32) · [Roadmap](breed-lab-roadmap.md)

Update 2026-12-23 · UI 001.1 closed the first slice as DONE. See the [roadmap](breed-lab-roadmap.md) for delivery and follow-ups. The brief below preserves the original scope.

Mission `breed-lab-ui-001` on `feature/breed-lab-ui-001` precedes 006. Preparation covers documentation and configuration only. No role dispatch, implementation, installation or merge. Start requires an explicit owner decision. This brief defines outcomes and open decisions for independent planning.

## Operator task

While writing in the IDE, find a mission, see which service has responsibility, read the question that led there, then inspect the preceding handoff without losing the source or position. The graph is the primary view. History is another view of the same evidence. Breed owns execution and permissions.

Suggested narrow Tool Window arrangement for discussion at INITIAL_GATE, using illustrative data only.

```text
[ Find mission …     ▾ ] [ Sources ]
Replay · Read only        QUESTION
[Prev]    r57 / 58   [Next] [Refresh]
┌─────────────────────────────────────┐
│ Reviewer ── question ──▶ Human      │
│                         current     │
│ Implementor    Verifier    Result   │
│                    [−] [+] [Fit]    │
└─────────────────────────────────────┘
[Conversation] [Inspector] [Timeline]
Reviewer · r57 · Question
  Which verification receipt applies?
  [Show details]      [Locate in graph]
```

This sketch illustrates hierarchy, not the topology of a real run. Derive edges exclusively from recorded or explicitly labelled possible transfers. On wider layouts compare a split inspector with the same selection and actions. Request an owner choice between two annotated layouts before implementation.

## Baseline to inspect

Source links refer to the product baseline. Verify exact lines again during planning.

| Surface | Evidence and consequence |
| --- | --- |
| [ReplayPanel](../breed-lab/src/main/kotlin/org/evoleq/breed/lab/ui/ReplayPanel.kt#L25-L89) | Participant rows, grouped transfer IDs, source, question, controls and scrolling details share the panel. A wrapped question moved navigation between r58 and r57. Long command text can bury inspector controls. |
| [DemoPanel](../breed-lab/src/main/kotlin/org/evoleq/breed/lab/ui/DemoPanel.kt#L45-L110) | Shared graph renderer and a composition-local synthetic fixture. The demo returned to r1 after a tab switch while Replay retained its frame. Preserve the existing approval boundary. |
| [Host](../breed-lab/src/main/kotlin/org/evoleq/breed/lab/host/BreedLabToolWindowFactory.kt#L49-L183) and [request ownership](../breed-lab/src/main/kotlin/org/evoleq/breed/lab/host/ReplayRequests.kt) | Local cards, one external choice, three manual fields and source-scoped selection. A new search result cannot authorize a load. |
| [LocalMissions](../breed-lab/src/main/kotlin/org/evoleq/breed/lab/LocalMissions.kt#L80-L145) and [MissionPanel](../breed-lab/src/main/kotlin/org/evoleq/breed/lab/ui/MissionPanel.kt#L17-L44) | Mission History currently shows a bounded list of ten notices truncated to 300 characters. Preserve that disclosure limit and gate rules. Do not recover sender or identity by parsing these strings. |
| [ReplayProjection](../breed-lab/src/main/kotlin/org/evoleq/breed/lab/ReplayProjection.kt#L29-L110) and [kernel events](../core/src/main/kotlin/org/evoleq/breed/core/Cooperation.kt#L115-L162) | A journal event carries participant, command and messages. Frame revision is the resulting state, distinct from the event's expected revision. Preserve r0 and the allowed prefix. |

## Ordered acceptance slices

1. **Graph and stable navigation.** Keep the source, mode, phase, actor or terminal state, revision and pending decision legible. Pin navigation above scrolling details. Compare 360 and 720 logical pixels at fixed height in both IDE themes. At the same width, changing r58 ↔ r57 or expanding text must leave Prev, Next and Refresh hit targets in place. Show a compact source label with an accessible full value. Keep graph and pending question reachable at narrow sizes.
   - Show each evidenced service or component as a labelled node with stable identity. Preserve participant and Result semantics. Represent additional functional components only when present in the model. Distinguish current, observed, possible, selected and unknown with text or shapes as well as color. Trace the latest evidenced path with directed, labelled edges. Distinguish repeated and reverse transfers, retain event counts and expose individual events. Never infer execution from a message.
   - Test renamed nodes, cycles, disconnected nodes, repeated labels and long names. Verify keyboard selection, accessible names, visible focus, contrast, zoom, pan, Fit and scrolling without overlap or losing the selected revision. Prefer theme tokens and shared host-independent Compose content.
2. **Mission selection.** Offer a searchable editable dropdown for known local and explicitly authorized external sources plus manual entry. Populate folder, project ID and mission ID together. Show project and origin to disambiguate duplicate names. Editing any field invalidates the previous authorization. Validate the entire selection at open. Reject blank, unavailable, linked, mismatched and colliding sources before rendering. Keep manual correction possible. No silent fallback, filesystem discovery outside the existing boundary, credential storage or implicit trust. Default to session-only external suggestions. Decide persistence and removal policy separately.
   - Switching source, refreshing the same source, clearing and disposal revoke stale callbacks, including error and preference writes. Test late results arriving out of order. Reset selection across sources even for equal mission or event IDs. Restore the same valid event on refresh. Surface invalidated selections explicitly.
3. **History as a conversation.** Render messages in journal order, grouped by sender with readable role, recipient when recorded, revision and type. Use distinct entries for questions, replies, decisions, handovers, verification and errors. Pair Ask and Resolve via the kernel's pending question and accepted transition. Preserve unanswered and ambiguous cases. Do not invent timestamps, recipients, replies or new journal records.
   - In Replay, select an entry to visit its frame and highlight the matching component or transfer when evidenced. Selecting a graph element filters or locates its entries. Keep a way back to all entries. Multiple messages in one event retain their order. Navigation to rN excludes later text, effects and counts from that frame, including a later answer. Test r0, duplicate text, missing metadata, very long code, multiple senders and empty history. Keep technical payloads expandable and copyable as inert text. No sending, editing or approval from Replay.
   - In Mission, reuse the conversation presentation where typed data is available. Label legacy notices without guessing missing facts. Preserve existing approval eligibility and review limits. Keep Timeline accessible independently of conversation filtering.
4. **Focus and lifetime.** Reproduce the reported collapse when the chat input gains focus. Test editor and chat separately, pinned and unpinned, same and separate anchors. Record IDE version, layout, actual tab visibility and selected event before and after. On an independently pinned layout, typing should leave the graph readable. If the host owns an exclusive slot, document supported placement and preserve state when reopened. Never force visibility, take keyboard focus back or rewrite user layout. Missing chat access remains unverified. Use no private chat content. Decide whether to retain the synthetic fixture per project session or make its reset explicit. Never persist a demo approval into a real run.

## Binding design constraints

Apply [Breed CSA policy](csa-policy.md) and CSA Coding Manifest draft 0.2 with Kotlin guidelines and agent brief from revision `a44abc4134d69a86c0252450cb11535fd3110f56` throughout planning, implementation and review. The operator supplies the pinned texts to both roles privately. Report missing references before relying on them.

- Trace the workflow from typed intent through source validation, effectful capture, pure frame projection and selection to rendering. Name the smallest sufficient context, effect owner, cancellation, failure and disposal at each boundary. Separate rules from their embedding in IDEA. Compare a simple pure mapping with a composed flow using actual Evoleq/ToolKit source, tests and semantics. Justify each abstraction or omission. Report missing functional structures before proposing substitutes.
- Use immutable snapshots and typed alternatives for meaningful distinctions. Avoid string flags and ambiguous nulls. Keep independent rules directly testable with ordinary Kotlin tests, normally internal. Avoid reflection and visibility plugins. Preserve lawfulness, observation equivalence and effect order. Navigation changes the view only. Retry observation without repeating a command. Keep IDE resources in the host and domain decisions out of listeners and composables.
- Demonstrate Noise Reduction on the operator task. Record clicks, scrolls, context changes and hidden assumptions. Compare the contracts a developer must inspect to add one event presentation. Check locality, setup burden, complexity and accessibility alongside performance. Avoid abstractions that move incidental work to callers.

## Verification and gates

1. **On separately authorized start**, recheck pins, clean isolated workspaces, overlapping work, toolchain, policy, budget and private evidence availability. Dispatch only the independent read-only reviewer. At **INITIAL_GATE** present the baseline audit, two layouts, failure paths, source ranges, alternatives, smallest useful slice and proposed splits. Ask about hierarchy, source retention and demo lifetime. Preserve 006–009 numbering.
2. After approval, obtain an independent implementor assessment and joint plan. At **PLAN_GATE** agree on included slices, typed contracts, theme and size matrix, accessibility, semantic test hooks, performance thresholds, TDD order, rollback, quota and per-role limits. Split excessive work into separately gated missions, preserving every deferred criterion. No implementation before approval.
3. Characterize before changing behavior. Record actual red, green and refactor evidence and distinguish passing characterizations. Exercise pure transitions, prefix and selection invariants, negative authorization, stale work and callback lifetime. Keep the existing approval exactly once even after publication failure. Use stable semantic assertions with deterministic synchronization where supported. Retain the [installed IDEA smoke](../breed-lab/ci/smoke.sh) with strict wrong-target and ambiguity checks.
4. Compare the same synthetic histories before and after at 64, 256, 1,024 and 2,048 events with valid kernel budgets. Measure edge membership, recapture allocation, retained memory, concurrent refresh, visible header and full rendering separately. Compare the existing list scan with an indexed alternative including index construction, order, duplicates and cost. Report sample sizes, variability, limits and negative results. Avoid inferring causality from one run.
5. Verify the exact candidate through Kotlin, Lean, Lab tests, ZIP inspection, Plugin Verifier and both GitHub workflows. With separate clearance, test the checksum-bound ZIP in isolated IDEA IU-263.7307.353 against copies of [001–004](breed-lab-roadmap.md#historical-examples-checked-in-the-private-gui-run). Compare 001 r19→1, 002 r58→57, 003 r13→9 and external 004 r49→48. Check refresh, tab switching, read-only replay and unchanged source hashes. Show private before/after views of the same mission, revision, size and theme. Never publish journals, personal paths, transcripts or private screenshots.
6. Require exact-SHA handover, independent review and [human-readable code evidence](human-readable-review.md) before **FINAL_GATE**. Separate observed results, inherited behavior and unverified claims. Keep [usage receipts](usage-accounting.md) for reviewer, implementor and operator separately, including retries, waiting, weekly readings, intervention counts and coverage. No automatic closure, merge or IDE update.

## Follow-ups outside this mission

Track an opt-in preview channel separately with visible revision, compatibility checks, digest, rollback and restart guidance. Keep archive retrieval, retrospective interviews, comparisons, active pilots, process editing, additional roles, Gradle DSL, orchestration, distribution and ToolKit changes separate. This mission changes neither journal format nor kernel authority.
