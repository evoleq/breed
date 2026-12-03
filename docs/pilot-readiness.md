# Pilot readiness: human input and concurrent evolution

Status: the feedback journal and scoped gate are in development. The remaining items describe pilot requirements. Keep the first live pilot small and project-owned. No central service, no automatic production changes.

## P0: human feedback must not disappear

A human observation, a diagnostic hypothesis and a binding decision are different inputs. Introduce a revision-aware human feedback record with identity, recipient, affected scope, evidence reference and status. A receipt acknowledges understanding, not resolution. The assigned participant must investigate or respond with a reasoned disagreement/question, rather than silently favoring an unsupported alternative hypothesis. Preserve unresolved feedback across handovers and restarts. Affected approval gates require an evidence-backed disposition or explicit human acceptance of deferral. Independent paths may continue. Repeated feedback should be linked and made visible, not silently deduplicated. A human observation does not automatically prove a cause or authorize code changes.

The current feedback slice uses `SubmitFeedback` and `AddressFeedback`. Each record names the human approval phase it can block. `[HUMAN_FEEDBACK]` exposes the recorded action and the IDs blocking the current gate. A human can submit feedback during a dispatch. That dispatch may finish from its original context, while the journal carries the new feedback into subsequent tasks and checks the affected gate. Journal format 4 preserves existing events and usage records from earlier formats.

## P0: reliable first live execution

Use one real provider adapter with authenticated execution, scoped permissions and structured questions/messages, source-grounded code review, usage receipts when exposed, and explicit handling of uncertain effects. Bind workspace allocation to runner configuration and isolate runtime state. Couple independent verification receipts to exact candidate revision and verification policy. Protect human decisions and avoid automatic merge/deploy. Retain the existing green deterministic tests and Lean checks; extend formal models as the protocol grows. The usage ledger and workspace adapter exist, but real provider mapping, safe recovery, code-review gate enforcement, verification coupling and automatic workspace assignment remain open.

### Provider quota and scheduled resumption

The Runner accepts a typed quota deferral only when its adapter can establish that no task effects occurred. It persists the original dispatch ID and earliest retry time, records the dispatch outcome and available usage, then returns `WaitingForQuota`. If no future reset timestamp is available, the current fallback waits five minutes before allowing another attempt. The file store retains the wait across restarts. An external scheduler can read the deadline and invoke the mission again. Codex rejection classification and the scheduler are still pending. Billing limits, exhausted context, and uncertain effects need separate handling.

## P1: concurrent project evolution

A change from another authorized mission (including an urgent fix) may arrive during a cooperation. Represent it as an external revision event with source and target identity. Each affected mission assesses contract impact, integrates only with appropriate authorization, and revalidates the changed candidate. Evidence that depends on the previous revision must not be presented as evidence of the new one. Preserve independent review and resource ownership. Unaffected missions need not stop. Model resource leases across missions for shared build/test services; no unapproved reset, merge or deployment. Test the transition on a synthetic concurrent-change scenario before relying on it in live projects.

## Adoption sequence

1. First bounded self-hosted task with one live adapter, a human gate, independent review, one verification contract and isolated managed workspaces.
2. Thin pilot integration in a library project with fast local tests; use a pinned reviewed revision or versioned artifact. No need to migrate its existing build/test infrastructure.
3. Thin pilot integration in an application project: one non-critical task, existing tracker, existing CI, explicit shared-resource lease and no automatic deployment.
4. Evaluate code comprehension, human feedback repetitions/time to disposition, unnecessary work, coordination time, actual provider usage coverage and verification results before broadening adoption.

These are proposed readiness criteria, not claims that integration, publication or live pilot execution has already occurred.
