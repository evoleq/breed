# CSA Academy

Use this practical track during [agent onboarding](../agent-onboarding.md). The goal is to demonstrate how a participant preserves behavior, composes a change and explains the cost to the next reader. The [Breed CSA policy](../csa-policy.md) governs the work.

## Prepare a role-specific assignment

The operator pins the role, provider, model, effort, exercise revision, evidence, budget and permitted actions in the [private onboarding record](../examples/agent-onboarding.md). Reuse equivalent evidence for the same scope. Refresh the affected skill when the tools, assignment or model change. An unknown skill stays unknown.

Start with the [manifest](https://github.com/doctor-smith/compositional-software-architecture/blob/b752ee752a8d490ef0e62189769cbe55298119f2/editorial-notes/csa-coding-manifest/README.md), especially composition, effect boundaries and the Presumption of Reuse. Explain one principle in your own words and predict a failure it would catch. Use authorized excerpts if a private source is unavailable. Record missing access.

| Role | Practical evidence |
| --- | --- |
| Implementor | Trace exercise 1, refactor exercise 2 and propose the local extension in 3. |
| Reviewer | Independently trace 1 and challenge a proposed change in 2 or 3 with a counterexample and smaller alternative. |
| Verifier | Derive the expected trace before inspecting the candidate. Bind checks to the exact source and distinguish executed from proposed evidence. |
| Operator | Prepare the evidence packet, identify the effect owner in 1 and handle the incomplete handoff in 3. |

During read-only onboarding, return reasoning or a proposed diff only. A hands-on implementation or run requires an authorized disposable workspace and budget. Never dispatch an extra role solely to fill this form. No live mission, credentials, production effects or research enrollment are needed.

## 1. Locate the effect

Read ToolKit [Flow.evolve](https://github.com/evoleq/toolkit/blob/7d3fd76be95196037e232e0add8650037bf57152/toolkit-evolution/src/commonMain/kotlin/evoleq/toolkit/evolution/Flow.kt) and [FlowTest](https://github.com/evoleq/toolkit/blob/7d3fd76be95196037e232e0add8650037bf57152/toolkit-evolution/src/commonTest/kotlin/evoleq/toolkit/evolution/FlowTest.kt). Trace one navigation event. Give the input, new state, ordered commands and what happens for an unmatched event without a fallback. Predict the result of two matching branches.

Contrast this with [Solawi Bid's action dispatcher](https://github.com/doctor-smith/solawi-bid/blob/06434d2a3dd07fdfcdf6a390699e6394df7a8834/evoleq/src/commonMain/kotlin/org/evoleq/optics/storage/flow.kt). Identify the exact operation that emits an envelope. Sketch the smallest adapter between a pure decision and a dispatcher. State who owns retries and which guarantees require further evidence. These sources use different contracts. Do not assume interoperability from similar names.

## 2. Refactor a reservation

Use [Reservation.kt](Reservation.kt). Preserve the public exercise entry point and the provided checks. Split the imperative routine into pure, typed decisions and a single effect interpreter. Reuse the supplied data types. Give invalid quantity priority over insufficient stock. On success describe the audit before the notification. A rejection must leave stock unchanged and emit nothing.

First characterize the supplied routine. Add a test for a new rule: a repeated request ID must return a typed duplicate rejection before quantity checks, including when quantity is zero. Only successful reservations consume an ID. Supply history as explicit immutable state. Keep the original entry point usable with empty history. Show that reevaluating the pure decision performs no IO. Preserve the actual first failure and subsequent result if execution is authorized.

In an isolated copy with Kotlin/JVM available, run the exercise without changing the product build.

```sh
kotlinc Reservation.kt -include-runtime -d reservation.jar
java -jar reservation.jar
```

Return the diff, a success and rejection trace and the invariant connecting them. Identify the corresponding real ToolKit abstraction and its dependency cost. Keep this standalone fixture dependency-free. Account for the cost of copying history and one alternative. No points for extra layers or replacing a loop by syntax alone.

## 3. Challenge a change and transfer control

A successor proposes a new queue and a second reservation implementation to suppress notifications for internal requests. They supply a green receipt for the predecessor and report an unresolved dispatch. Propose a smaller change at the command selection boundary. State which invariants and existing checks still apply. Add a distinguishing example where the audit survives and the notification disappears. Explain why the prior receipt cannot attest to the changed candidate.

Record the active writer, missing evidence and next authorized action. Leave the unresolved claim untouched. Use the [operator shift procedure](../operator-shift.md) before any transfer. State the evidence that would justify a different design.

## Assess the submission

An independent reviewer or owner checks the applicable rows below. Use **demonstrated**, **needs practice** or **unknown**, with one source or counterexample per judgement. Mark out-of-scope rows explicitly. A participant cannot independently attest to their own work.

| Criterion | Evidence required |
| --- | --- |
| Composition | Trace typed inputs, intermediate decisions and first applicable failure. |
| Effects and authority | Identify the interpreter, observable order, unavailable permissions and stop condition. |
| Reuse and locality | Map existing code to the required change and justify each departure with evidence. |
| Correctness | Give a falsifiable positive and negative check and distinguish execution from prediction. |
| Readability and cost | Explain the change from local contracts and name a complexity or dependency tradeoff. |

Record the narrowest demonstrated scope, remaining gap and one targeted retry if authorized. Preserve the first assessment. Apply the existing onboarding decision to the actual assignment. This is a private skills record. It creates no kernel phase, permission, universal certification or automatic provider call.
