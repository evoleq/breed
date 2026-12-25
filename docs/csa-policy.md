# Breed CSA policy

This policy binds humans and agents planning, implementing and reviewing changes to Breed. It applies to every provider. Projects using Breed choose their own policy. Apply the relevant rules to the change in front of you. For a documentation change, for example, check the claims and their sources. Keep evidence in the existing plan, handover and review.

## Design obligations

**Composition.** Make the domain operation readable at its entry point. Name steps, inputs, outputs, prerequisites and failure outcomes. Compose small workflows into larger ones through contracts. Make explicit what passes between steps, what may be regrouped and where order matters. Model state, events, transitions, invariants and observations separately. Test the laws a design relies on, including effect order when observable.

**Locality.** A domain component must be understandable without reconstructing the enclosing application. The integrating layer knows how to embed it. Name the affected contracts and the observations that must remain unchanged elsewhere. Pass the smallest required capabilities across each boundary. Keep authorization with its designated authority. A projection must never become a second source of execution decisions.

**Noise Reduction.** State the reader and task. Show the business decision without incidental plumbing. A reader must still be able to locate authority, effect order, failure policy, cost and resource lifetime. Compare the reasoning needed for the same change before and after. Count hidden assumptions and adapters as work. Fewer lines alone do not establish an improvement.

## How to apply the principles

- Use functional composition and real Evoleq/ToolKit structures where they express the required semantics. Inspect the pinned implementation, examples and tests first. Explain use or non-use relative to the simplest adequate alternative. Avoid duplicate abstractions and speculative wrappers. Verify resolution, compatibility, licensing and packaging for dependency changes. Preserve module boundaries. Changes to ToolKit require their own authorization.
- Keep domain decisions pure where possible. Give effects an explicit owner. Define validation before mutation, transaction boundaries, retries, cancellation, concurrency and cleanup where applicable. Encapsulated mutable objects can own resources. Choose a paradigm by the responsibility it clarifies. A recursive rewrite alone establishes no architectural benefit.
- When a process has multiple interpretations, identify shared step IDs, roles, preconditions, outcomes and observations. Separate execution from projections, tests and guidance. Specify what each interpreter can observe or do and check agreement on shared facts. For runtime composition, cover dependency compatibility, capability grants, version changes, activation, disposal and revoked callbacks when affected.
- Use executable workflows as living documentation. Separate test setup from the business trajectory. Distinguish the attempted action, observed result and unverified claims. Preserve the difference between local correctness, integration and delivery evidence.

## Inherited decisions and reuse

### Presumption of Reuse

An accepted implementation is the default wherever its verified contract applies. This rule binds planning, implementation and independent review, including changes of operator or model. The proposer of a replacement bears the burden of proof. A change of agent, module or source set alone does not justify a rewrite.

- **Plan.** Pin the code and tests. Compare replacement with the smallest safe extraction or local adaptation. Show a concrete incompatibility or a material advantage and name the observation that could disprove it. Agree on the comparison at the existing gate.
- **Implement.** Preserve functional composition and executable evidence. Check the same success and failure paths, including failure precedence and observable effects. Document changed guarantees, resource costs and migration work. Obtain the decision owner's approval before replacing an accepted implementation outside the agreed plan.
- **Review.** Independently compare the diff to that baseline. Reject regressions in required invariants. With inconclusive evidence, prefer the smallest adequate adaptation. If safety or compatibility is unresolved, stop at the current gate and identify the missing evidence.

Use the inventory below for this decision. A test prototype can establish behavior without establishing public API or platform compatibility.

### Decision inventory

Before planning a successor mission, the operator supplies both roles with a
short, source-pinned inventory. Use the same factual baseline while preserving
independent judgement. Check the previous owner decisions, implementation,
executable contracts, accepted deviations and pending questions. Distinguish:

- **Decided** — cite the authority, revision, rationale and applicable scope.
  Within that scope the decision stands. Proposals and provisional preferences
  retain their original status.
- **Implemented** — cite the actual symbols and tests, including their source
  set, visibility and verification limits. Separate experiments from public APIs.
- **Open** — identify the unresolved choice, alternatives and decision owner.
- **Required change** — describe only the gap between the baseline and the goal.

At INITIAL_GATE and PLAN_GATE, map each relevant component to reuse unchanged,
extract or move, refactor locally, retain as evidence, replace, or defer. Compare
against the existing implementation before estimating incremental work. Explain
any replacement or parallel implementation with a concrete incompatibility,
the smallest alternative, protected observations and regression checks.
Preserve existing behavior evidence while migrating code. Identify which copy
owns future changes and how temporary duplication ends.

Reopen a settled decision only for new evidence, changed constraints or an
explicit owner request. Cite the prior decision, counterexample, impact and
proposed replacement. Keep the prior decision in force until the designated
authority records a change. Escalate unresolved conflicts at the current gate.

At handover reconcile the inventory with the actual diff. At independent review
check each departure and its evidence. Carry forward only applicable decisions
and unresolved obligations. Record explicit supersessions. Reuse the
[shift record](examples/operator-shift.md) when control changes. Do not duplicate
the record or invent a predecessor for a first mission.

## Responsibilities at existing gates

| Phase | Required evidence |
| --- | --- |
| Independent planning and INITIAL_GATE | Each role plans independently when dispatched. Identify a representative change, the domain decision, state owner, affected contracts and protected observations. Give source references, a failure example and a smaller alternative. The reviewer identifies risks and what a human must decide. |
| Joint planning and PLAN_GATE | Agree on the smallest slice, dependencies, effect owners, invariants, positive and negative checks and verification scope. Explain what a reader must understand and which evidence could disprove the expected benefit. Record tradeoffs and unresolved decisions before implementation. |
| Implementation and HANDOVER | Characterize existing behavior first. Capture real failures and passing checks for changed contracts and label green characterizations accurately. Keep changes local. Trace one normal path and one relevant failure through the actual code and tests. Supply the exact candidate and identify residual complexity. |
| Independent REVIEW and FINAL_GATE | Reconstruct the path from the candidate and verify the evidence independently. Challenge unnecessary abstraction, implicit knowledge and missing failure cases. Explain what became easier or harder for the reader, cite exact lines and give a simpler alternative where justified. Distinguish blocking findings from follow-ups. The human decides acceptance. |

Use the [review evidence contract](human-readable-review.md) and existing protocol commands. A violated invariant, unsupported material claim or missing required evidence requires a correction before acceptance. Document exceptions with their scope, rationale, risk and owner decision. Keep open research questions distinct from defects. Green CI alone cannot close a mission.

## Evidence and operator effort

For comparisons, record reasoning scope separately from the changed files. Track what the implementor, reviewer and operator needed to inspect, coordinate and correct. Record human interventions separately. Compare matched outcomes, include failures and explain unknowns. Follow [usage accounting](usage-accounting.md) for role and operator receipts. Count an overlapping receipt once. Keep cache subsets, costs and partial coverage distinct. Keep private logs out of public evidence. Treat claims of reduced effort as hypotheses until measured.

## Mission setup

The operator identifies the policy revision and supplies it to both roles before planning. If a baseline predates the policy, supply the pinned text or an accessible immutable copy alongside the mission brief. Preserve existing project instructions and independence. Recheck the policy and evidence against the candidate at handover. This is a project rule evaluated through the existing gates. It grants no permissions and adds no kernel transition.
