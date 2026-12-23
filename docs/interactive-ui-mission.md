# Interactive UI development · Breed mission template v1.1

**PREPARED / HOLD** · Copy the brief below into the adopting project. Pin this template by commit. An operator can use the completed brief as the owner task. It is documentation and grants no execution authority. No new runner phase, Gradle task or automatic transition is assumed.

Based on [Breed Lab UI 002](breed-lab-ui-002.md). The transferable part is the dialogue around a working component. A browser, desktop window or native host can supply the frame.

## Copyable owner task

> Mission {id} tracked by {issue} in {repository}, product parent {SHA}, preparation {branch}, template {permalink}. Owner {decision maker}. Status PREPARED / HOLD.
>
> As {user}, I need to {task}. Compare {one visible difference} on {production component and call site}. Keep {behaviour, authorization and surrounding contracts} unchanged. Exclude {non-goals}.
>
> Use {isolated host} with {fixture identifiers, supported states, theme, widths, locale and scale}. Record {intent} without {real effects}. Fall back to {alternative and stop condition}. Verify using {component tests}, then {real host scenario and verification contract}. Keep evidence at {private location}. Budget {rounds, time and quota stop}. Roles {operator, reviewer, implementor and human}. First authorized step after separate start is reviewer planning only.

## Gates and responsibilities

| Boundary | Deliverable and human decision |
| --- | --- |
| Before start | Operator verifies source pins, clean isolated workspaces, task, trusted owner identity, participants, capability limits, usage capture and remaining budget. Report drift or missing data. Wait for explicit start. |
| INITIAL_GATE | Independent reviewer cites the actual renderer, authority, effects, tests and host dependencies. Offer the smallest slice, one alternative, known failure and recommendation. Owner selects scope and host. |
| PLAN_GATE | Implementor and reviewer agree on characterization before extraction, test matrix, rendering command, fallback, packaging boundary, time measurement, budget and permissions. Owner approves the plan and explicit implementation scope. |
| Visual checkpoints | Run the loop below within the approved slice. One decision per comparison. Use the existing human question and response mechanism. Operator records the exact answer before continuing. |
| Integration | After visual selection and authorization, test the selected revision in the actual application once per candidate. Reopen refinement on material divergence. Separate any permission for external side effects. |
| FINAL_GATE | Independent reviewer compares the exact candidate, working frames, regressions, integration evidence and remaining risks. Owner decides acceptance or correction. Publication, merge, installation and deployment require their own authorization. |

Follow [CSA](csa-policy.md) throughout planning, implementation and review. Apply the project's coding manifest. Trace state → projection → view → typed intent → effect owner. Keep domain decisions with their authority. Check real Evoleq/ToolKit structures and justify reuse or omission. Isolate adapters and capture infrastructure from shipped code. Name the task a reader should understand and what they need to inspect to change it.

## Contextual action design guideline

Place actions that affect a particular component in a dropdown directly on that component. Use direct right-click context menus and an equivalent keyboard path for graph components. A visible menu button is optional and requires a design choice. For example, “Detach from group” belongs to the affected node's menu. Reserve the graph toolbar for graph-wide operations such as zoom and fit.

Use direct primary-button dragging for movable components and canvas panning. This interaction requires no persistent tool mode. Opening the menu identifies its target. Dispatch typed intents with that target's stable identity, independently of any previous selection. Show pending and unavailable outcomes in context and preserve the existing domain validation and effect boundaries. Support keyboard activation and dismissal with Escape or an outside click. Apply this guideline during planning, implementation and visual review.

## One refinement loop

1. **Anchor.** Characterize current behaviour with executable checks. Capture the unedited component in its real styles using immutable synthetic inputs. Pin fonts, device, viewport, zoom, locale and theme. Record the source revision and fixture hash. Keep the last accepted frame until replaced.
2. **Change one thing.** Render A and B through the same production function. Compare one variable such as label placement. Inject a recorder in place of effects. Block network, persistence and live actions. If isolation fails, report the dependency and ask before expanding scope.
3. **Show it.** Deliver readable images or an accessible local comparison verified to open. Label each frame with the state and variant. Explain the difference, trade-off and recommendation in one sentence each. Ask a single concrete question such as “Keep A, choose B, or adjust the label?” A missing image blocks visual approval.
4. **Record and branch.** Keep A → restore the anchor. Choose B → promote the exact frame. Adjust → record the requested delta and repeat against the anchor. Pause → save a resumable checkpoint. Stop on exhausted budget, new dependencies or changed behaviour. Replan before extending scope. Silence never selects a variant.
5. **Verify.** Recheck accepted states and dependent dimensions. Repeat relevant tests after changes. Treat visual acceptance and behavioural verification separately. Keep the latest accepted source and fixture available for rollback.

## Evidence required for acceptance

- Show at least one matched comparison plus the selected view at compact and wide widths. Include supported themes, typical and stress content. Cover actionable, disabled, busy, empty, complete and error states where representable. Record inapplicable states. Identify speaker, role, time and pending action in communication views when known.
- Check keyboard focus, accessible name, contrast, clipping and cues beyond colour. Verify one enabled interaction emits exactly one expected intent and a disabled one emits none where applicable. Use stable semantics and observable readiness. Keep screenshots for visual judgment.
- Demonstrate a repeatable preview, safe close and reopen, fallback and exclusion of fixtures from production. Compare the selected state with the integrated host, including real styling, focus and effects. Record any difference and its disposition.
- Preserve actual characterization, red, green and refactor evidence separately. Mark unavailable measurements unknown. Never reconstruct historical ordering. Bind test reports and independent review to the same candidate. Follow [review guidance](human-readable-review.md).

## Copyable private records

One row per comparison. Use immutable references or a digest of a saved patch for uncommitted edits.

| Round | Parent and variant refs | Fixture and environment | Single change | Working frames | Decision, actor and UTC | Next anchor or stop |
| --- | --- | --- | --- | --- | --- | --- |
| 01 | | | | | | |

For each call record mission, round, role **including operator**, provider, model, effort, start/end UTC, input, cached subset, output, reasoning subset, source and coverage per [usage accounting](usage-accounting.md). Keep human interventions, retries, corrections and CI separate. Never count subsets twice. Store raw telemetry and private frames outside Git.

Measure cold start separately. For each edit capture actual save and first stable visible frame on one clock, with reload or restart indicated. Missing start means unknown latency. Separate host setup, component work and integration. Compare what changed, files read, time and corrections. A quicker frame alone does not establish lower total effort.

## Lessons from a second host

The web pilot needed a persistent frame because the test runner disposed its UI. An automatically wrapped label also looked like a deliberate vertical layout at one width. Use these checks when adapting the loop.

- Confirm the tracking issue, production entry point and real resources before dispatch. If the test host disappears, reuse the renderer in a disposable local host. Keep fixtures and entry points out of release artifacts. Preserve a stable captured frame for asynchronous decisions.
- Capture the untouched anchor first. If accessible naming or extraction is necessary, verify it separately, then compare the common anchor against the original. Record any semantic differences even when pixels match.
- Pin input mode, device profile, fonts and available content width. Check long content and adjacent controls. Record existing overlap separately. A matching button size establishes only local geometry.
- Observe delivered events at the boundary, including keyboard input and restricted users. A disabled control swallowing a click does not exercise the authorization guard.
- Retain the selected frame across revisions. Record setup, iteration and real integration separately. Check whether a push would deploy before requesting publication.
