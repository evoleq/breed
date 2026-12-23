# Breed Lab UI 003 · Visual foundations

Mission `breed-lab-ui-003` · [Product #14](https://github.com/evoleq/breed/issues/14) · Branch `feature/breed-lab-ui-003` · Human decision maker is the mission owner.

[Product parent](https://github.com/evoleq/breed/commit/64d607e964ac10694752e0284fd676726231b248) includes UI 002 via #34. The [original template](https://github.com/evoleq/breed/commit/c0d4095e2caba792e3be389403a894cf13a2844c) and this preparation change documentation only. Pin the [adapted template](interactive-ui-mission.md) and this brief at the same dispatch SHA in the private receipt. Completed with DONE at Breed revision 37 on candidate 6208c69. Independent review and both CI workflows passed, including installed-IDE automation. Merge awaits owner authorization.

## Owner task

As a mission owner, I want to distinguish a request addressed to me from a conversation I am observing. I should be able to identify the speaker and the next action at a glance, including at the narrowest supported width. Establish provisional rules for type, spacing, contrast, roles and interaction. [UI 004 and UI 005](breed-lab-roadmap.md) will test and revise them in conversations and graphs.

Use the existing [Compose gallery](../breed-lab/mission-preview.md) and [status card](../breed-lab/src/main/kotlin/org/evoleq/breed/lab/ui/MissionStatusCard.kt). No new host, live mission data, new reply action, runtime change, installed card rollout or graph redesign. Keep the shared Refresh header and stale approval protection intact.

## Proposed first decision

Compare the existing QUESTION card with a version that changes only the gap between its major sections from 12 to 8 dp. The speaker prefix is already bold. Keep wording, colors, typography, inner padding and fixture fixed. Ask the owner which makes the speaker easier to find without losing the request. Offer keep, adopt, another variant or stop. Freeze the chosen frame before another edit.

- Preserve role and available name immediately before the message. Keep recipient, time and revision distinct where evidenced. Never infer authorship, permission or a timestamp from layout.
- Use short text cues such as “Antwort offen” in German examples. Keep blue for information, orange for an action addressed to the viewer, red for caution and subdued green for completion. Retain readable text without color. No localization expansion.
- Compare Owner and Observer with identical synthetic data at 250 × 480 and 720 × 480 dp, light and dark. Record actual content width. Check long text, missing attribution, stale data and replay. Confirm actionable and passive states remain distinct with no clipping of critical cues. Check normal text contrast ≥ 4.5:1 and essential non-text cues ≥ 3:1 against rendered backgrounds.
- Exercise all 14 phases and four extra examples with existing checks before acceptance. Use representative frames for human choices. Record keyboard focus, delivered intents and forbidden effects independently. Keep fixtures outside the plugin ZIP.

## Gates and verification

1. **INITIAL_GATE**. Reviewer traces the actual component, test coverage, theme, effects and packaging with source lines. Identify the smallest comparison, an alternative, gaps and proposed cost. Stop for owner selection.
2. **PLAN_GATE**. Agree commands, characterization, timing, matrix, change boundary and budget. Proposed ceiling after approval is three visual decisions, one edit per decision, 15 minutes per comparison excluding owner wait. Pause for budget, quota, missing evidence or scope drift. Technical checks within approval need no extra design decision.
3. **Refinement**. Characterize before extraction or edits. Capture the untouched anchor, then the paired frames using the same offline preview command. Use the existing human question mechanism for each decision. On host failure preserve diagnostics and pause before any IDE fallback.
4. **Integration and FINAL_GATE**. Separately authorize the selected candidate for isolated IDEA/Jewel comparison of shipped surfaces. Verify gallery-only changes in the gallery. Require relevant tests, ZIP inspection, Core and Lab verification and independent review of the exact candidate. Keep installation, publication and merge separate.

[CSA policy](csa-policy.md) and the CSA Coding Manifest draft 0.2 including Kotlin guidance bind planning, implementation and review. Trace projection, typed intent and effect ownership. Assess actual Evoleq/ToolKit reuse and justify omissions. Keep local rules local until another use warrants composition. Breed retains all authority.

## Experiment record

Start a fresh series. [B1 and B2](breed-lab-ui-002.md) remain historical exceptions. Record each comparison privately with revision, diff hash, fixture and environment, paired frame hashes, one variable, expected observation, actual decision and reason. Record save and first stable frame on one clock, restart mode, corrections and touched components. Report missing intervals as unknown. Separate setup, iteration, human wait, integration and review. Record provider, model, effort, input, cache, output and coverage per role including operator. Distinguish shared quota from attributable usage. Compare change locality and readability in UI 004/005 without inferring causation from a single trial.

## Completion

Owner retained 12 dp and accepted viewer-specific question and approval labels, a pinned narrow PLAN_GATE badge, and the two-tone focus outline. All 77 Lab tests passed. Follow-ups include duplicate badge accessibility, manual resize, QUESTION scrolling, OCR sensitivity, Demo lifetime, preview shutdown diagnosis and package reproducibility. These foundations remain provisional for UI 004 and UI 005.
