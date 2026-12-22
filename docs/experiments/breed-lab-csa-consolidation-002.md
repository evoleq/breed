# Breed Lab CSA Consolidation 002
## Typed composition, optics and Noise Reduction

**Prepared for owner authorization.** Mission `breed-lab-csa-consolidation-002` follows the accepted synthetic approval slice in [001](../breed-lab-approval-consolidation.md). The reference for the experiment is `29375b26f238a3cd278407f8d00956c469db353d`. The preparation commit adds this brief only. Its branch is `feature/breed-lab-csa-consolidation-002`.

[Verify Breed](https://github.com/evoleq/breed/actions/runs/50991743582/attempts/1) and [Verify Breed Lab](https://github.com/evoleq/breed/actions/runs/50991748972/attempts/1) passed on the reference. The reference distribution SHA-256 is `c7ed7cf3603b210192e82c7629199c85acb7a96faf3c8afdb7b0c41f174fc892`. The baseline has eight production Kotlin files in Lab and 16 Lab tests. Preserve the historical TDD evidence gap of 004. Keep the two earlier worktree packages and the CI package for 1561ca9 distinct from this baseline.

## Question

Can a developer follow the decision, commit, observation and recovery path with less incidental detail while adding a domain step locally? The owner's CSA hypothesis covers implementation effort and the operator's context, coordination and correction effort. Evaluate both. A shorter callback can still force a reader to navigate more files to understand a failed refresh.

Focus on one synchronous synthetic approval. Breed core remains the only authority for admission and evolution. Compose presents the projected state and collects input. Treat CSA and genuine Evoleq/ToolKit use as design and coding requirements. Use the pinned manuscript for definitions and justify the placement of every abstraction by the task it simplifies.

## Reviewer investigation

| Reference at 29375b2 | Question and alternative to compare |
| --- | --- |
| [Decision and dispatch](../../breed-lab/src/main/kotlin/org/evoleq/breed/lab/DemoApproval.kt#L18-L54) | Pending and Decided share a transition type. Compare current runtime checks with a typed inner sequence inside the existing ToolKit Flow. Demonstrate which invalid orders become unrepresentable and identify remaining guards. |
| [Commit boundary](../../breed-lab/src/main/kotlin/org/evoleq/breed/lab/MissionFixture.kt#L63-L88) | The fixture commits before checking the remaining commands. The current producer emits valid sequences. Compare validating a whole description before mutation with returning a narrower typed handoff that reuses the kernel decision. Preserve serialization. |
| [Publication](../../breed-lab/src/main/kotlin/org/evoleq/breed/lab/ui/DemoApprovalPublication.kt#L13-L67) and [Compose callback](../../breed-lab/src/main/kotlin/org/evoleq/breed/lab/ui/DemoPanel.kt#L43-L51) | Two iterators and an accumulator interpret a small protocol. Can a typed handoff remove that work? Keep publication outside the lock. Specify safe retry if a callback already changed the UI before throwing. |
| [Third transition](../../breed-lab/src/test/kotlin/org/evoleq/breed/lab/DemoApprovalTest.kt#L50-L101) | The test lifts two steps into a richer state. Compare direct observation of the decision, the existing lift and a lawful focused update. The test only orders observation after decision. It does not order observation relative to description or prove production extension cost. |

Inspect [ToolKit Flow](https://github.com/evoleq/toolkit/blob/9434e6c8a95b7d82c020ea1da5d63177f6454ed0/toolkit-evolution/src/commonMain/kotlin/evoleq/toolkit/evolution/Flow.kt#L80-L95) and [Optics](https://github.com/evoleq/toolkit/blob/9434e6c8a95b7d82c020ea1da5d63177f6454ed0/toolkit-core/src/commonMain/kotlin/evoleq/toolkit/core/optics/Optics.kt#L7-L33) and their tests. The published baseline uses toolkit-evolution 0.7.1. Sequential composition threads state, reuses the event and concatenates ordered descriptions. Verify actual APIs, module availability, dependency resolution, licenses and packaging before adopting more modules. A Lens needs Get-Put, Put-Get and Put-Put evidence. Selection alone makes no such guarantee. Prefer a simple local function when focusing adds no proven value. Introduce Storage only for a demonstrated ownership or sharing need with explicit IDE lifecycle and synchronization. Document rejected alternatives.

## Acceptance checks for a later implementation

1. Preserve the normal click path, preview, selected gate, disabled action, labels, stable graph identities and inspector history. Preview and selection never write. One accepted event advances revision once. Stale, wrong-target and duplicate deliveries leave the journal unchanged and retain distinct feedback.
2. Exercise invalid sequencing at the narrowest boundary. If commands remain extensible, cover malformed tails including a second commit and missing terminal feedback before mutation. If types exclude them, demonstrate the restriction and test any remaining conversion boundary. Keep commit before publication and feedback.
3. Exercise first success, partial publication failure, retry success, repeated failure, cancellation and IDEA control-flow exceptions. Retry the observation at most once without resubmitting. Preserve the committed outcome and distinguish a stale view. Specify which effects are idempotent.
4. Test composition with meaningful inputs and ordered commands, preservation of unrelated state and explicit identity fallback. Test any optics laws on representative data. Show the added navigation and adapter cost. Avoid a test-only solution to a claimed production guarantee.
5. Freeze baseline behavior before refactoring. Preserve real red, green and refactor evidence for changed contracts. Record already-green characterizations separately. Require Kotlin, Lean, Lab tests, verifier, ZIP provenance, archive inspection and installed IDEA smoke on the exact candidate. Keep executable examples and technical documentation in English.

## Measurement and gates

Keep held-out prompts and independent checks private. Before trials freeze task pairs, outcomes, fixtures, model and tool versions, cache conditions and budgets. Use fresh independent operator and agent sessions, isolated copies and counterbalanced order. Keep the 001 comparison distinct from 002. Measure acceptance within 30 minutes per task first. Compare explanation accuracy and time to locate authority, effect order and retry behavior. Record observed file and symbol navigation, irrelevant details encountered, changed components, new dependencies, regressions, failures, retries, human decisions and technical interventions. Unknown observations remain unknown. A smaller diff cannot establish less reading.

Follow [usage accounting](../usage-accounting.md) and track [operator coverage](https://github.com/evoleq/breed/issues/31) separately until integrated. Retain per-turn provenance and deduplicate by provider scope and request. Report gross input, cache subsets, generated output, unavailable data and coverage. Keep mixed work separate. Count failed attempts. Equal or higher effort at equivalent quality, or poorer comprehension, is evidence against the hypothesis for that task. Separate observations, measurements and interpretations. No general causal conclusion from a single pair.

- **Start decision** — recheck pins and clean isolated workspaces. Only after explicit authorization, dispatch reviewer planning and stop at INITIAL_GATE with concrete source references, tradeoffs, risks and falsification criteria.
- **PLAN_GATE** — require owner approval of the joint plan, smallest viable slice, test matrix and measurements before editing production code. Separate any larger follow-ups.
- **Verification and FINAL_GATE** — obtain publication approval, verify the exact commit, secure independent review and wait for owner closure. Separate authorization governs comparative trials and merge.

No changes to ToolKit, Breed kernel semantics, provider adapters, 005 or Replay, real mission data, IDE compatibility range, distribution channels or unrelated features. No publishing or merging under this preparation.
