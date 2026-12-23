# Breed Lab UI 004 · Mission and conversation

Mission `breed-lab-ui-004` · Branch `feature/breed-lab-ui-004` · [Mission #37](https://github.com/evoleq/breed/issues/37) · Product [#14](https://github.com/evoleq/breed/issues/14).
Product baseline [87bc7e0](https://github.com/evoleq/breed/commit/87bc7e02320d8c23915896522c602b87e93e24ae) includes UI 003 through PR #36. Status is prepared. Starting the cooperation requires a separate owner decision.

## Outcome

Make the Mission tab readable as a conversation with distinct event cards, inspired by issue comments and messenger histories. The owner can identify who asked whom, who answered and when, and which request still needs their attention. Show role/name immediately before each message, using the name when available. Derive time, recipients, revision and question/answer linkage from evidence. Show missing or ambiguous attribution explicitly.

UI 003 established 12 dp spacing, short role-specific labels, semantic colors and visible focus. Treat those choices as the starting point for refinement. Keep blue informational, orange for an action addressed to this viewer, red for caution and subdued completed styling. Readability must survive without color.

## Scope and first proposed comparison

The reviewer first traces the actual journal-to-history projection, MissionPanel, status cards, host callbacks and tests with exact source lines. Identify which facts are available and which cannot yet be rendered truthfully. Cover completed, outstanding, blocked, failed, stale, busy and historical states with representative examples. Distinguish current responsibility from the author of an older event.

Propose the smallest first slice: compare the existing history with a vertically grouped event card showing role/name, evidence-backed time, message and question/answer relationship. Keep fixture and viewport fixed. The owner chooses the first visual variable at INITIAL_GATE. A reply affordance must communicate whether an answer can actually be submitted through an existing authorized endpoint. Decide any reply integration at PLAN_GATE after inspecting actual capabilities. Do not invent a competing execution path.

Reuse the shared Compose components and preview host. Render synthetic immutable fixtures initially, then validate authorized read-only mission 001–004 projections. Keep real journals private. Process graph design belongs to UI 005, which has its own visual refinement gates.

## Human gates

1. INITIAL_GATE presents the independent reviewer inventory, exact source references, smallest comparison, alternative, missing evidence and proposed cost. Stop for owner choice.
2. PLAN_GATE agrees an implementation slice, state/effect ownership, characterization, test matrix, measurement and round budget. Proposed initial ceiling is three visual decisions, one variable each, with up to two technical correction rounds. Human wait is measured separately. Extend scope or budget through a human decision.
3. Visual refinement repeats the existing [interactive UI loop](interactive-ui-mission.md). Freeze A, render B through the same component, show readable matched images and ask one concrete question. Keep, adopt, adjust and pause remain possible. Selection promotes the exact source and fixture. Technical checks within the approved slice can run autonomously.
4. Integration follows visual acceptance. Use one isolated IDEA/Jewel comparison of the selected candidate, and reopen refinement if host rendering diverges materially. Keep repeated layout development in Compose.
5. FINAL_GATE requires independent review of the exact candidate, a source walkthrough, behavior and visual evidence, deviations and follow-ups. Publication, merge and installation follow separate owner authorization.

## Acceptance and evidence

- Show speaker role/name, recipient, time and revision when supported, and distinguish missing facts. Preserve journal order and stable identity when refreshing. Never infer a causal answer link from adjacency alone.
- Show a short question/answer exchange and a longer mixed-role conversation. Compare owner and observer, actionable and completed states, narrow preset and manually resized windows, wide layout, both themes, long messages and missing metadata.
- Keep critical responsibility and pending-action cues visible on first paint. Decide explicitly how much message body requires scrolling. Avoid duplicate screen-reader announcements from pinned and scrolling labels.
- Exercise keyboard focus, accessible names, copy/selection where supported, normal text contrast ≥4.5:1 and essential non-text contrast ≥3:1. Measure rendered pixels as well as palette values. UI 003 demonstrated that green palette tests can miss border drawing order.
- Pure projection tests establish attribution, ordering, missing metadata and question/answer mapping. Check stale callbacks, read-only replay and forbidden writes. An enabled authorized action emits exactly one intended command, and a disabled one emits none.
- Preserve real characterization and red/green evidence. Keep historical UI 003 and UI 004 predecessor exceptions intact. Verify fixtures stay outside the plugin ZIP, normal checks and installable packaging remain functional.
- Independently review the shared component, projection contract, effect boundary, representative test and remaining complexity. Cite exact committed source ranges and distinguish preview from installed behavior.

## Architecture and experiment

The [CSA policy](csa-policy.md), CSA Coding Manifest draft 0.2 with Kotlin guidance, [review contract](human-readable-review.md) and [usage accounting](usage-accounting.md) bind planning, implementation and review. Supply accessible pinned manifest text before dispatch. Use real Evoleq/ToolKit structures where their semantics fit. Explain reuse and deliberate omissions. Prefer immutable projections and typed intents with effects at existing authoritative boundaries.

Record setup, implementation, visual refinement, human waiting, integration, review and delivery separately. Per role record provider, actual model and level, observed requests, input, cache subset, output, reasoning, costs when available and coverage. Include operator coordination, technical tests, corrections and source inspection. Unknown remains unknown. Preserve private receipts and hashes. Track shared weekly quota separately from attributable use.

Measure change locality, components inspected, dependencies, correction rounds, human choices, time to stable preview and cognitive effort using explicit observations. Compare with UI 003 cautiously. A single mission does not establish a causal reduction in development cost.

## Carried observations

Preserve the local OCR sensitivity, composition-local demo reset and historical preview-close timeout evidence as follow-ups. This mission may clarify conversation accessibility and viewport behavior. Runtime lifecycle repair and broader IDE compatibility need explicit scope decisions.
