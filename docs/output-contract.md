# Explicit agent and runner output

Every integration must distinguish informational communication from action required. Do not bury questions or blockers in free-text summaries. Present the next action first, with a mission, revision, sender, intended recipient, and (where applicable) an exact approval target or event identifier.

- QUESTION: use the typed Command.Ask for an unresolved question requiring a human answer. Include the concrete question, sources already checked, options and implications where relevant. No silent decision. The cooperation waits for the human's Command.Resolve.
- MESSAGE: an informational note with a recipient. Use AgentOutput.messages alongside the normal typed command; no implicit approval, question, or transition. Agent-addressed messages enter the recipient's task context after independent planning, with their origin and event ID. This is not a separate delivery/acknowledgment protocol.
- APPROVAL_REQUIRED: generated from the current human gate, not inferred from free text. Exact target ID required for a decision.
- BLOCKED / PENDING: distinguish an unavailable adapter or uncertain execution from an active or unresolved claim. No automatic retry of an uncertain external effect.
- WAITING_FOR_QUOTA: a confirmed quota rejection with no task effects, original dispatch ID and earliest retry time. The runner exits and an external scheduler can invoke it again.
- VERIFICATION: the pending handover and contract, or the result and artifact from the verifier.
- HANDOVER / REVIEW: identify the revision/commit and evidence references. A review claim does not prove CI passed.
- STATUS / DONE / HALTED: show current cooperation status without inventing success.

## Actual library API

```kotlin
val env = reporting { task ->
    AgentOutput(
        Command.Ask("Which rule applies to this case?"),
        listOf(Message(Role.HUMAN, "The existing sources disagree."))
    )
}
val report = runner.runWithOutput()
println(report.render()) // only in the project's trusted output channel
```

The example shows the adapter contract and the separate runner output call. Existing Environment and TaskCodec implementations remain source-compatible via default report/decodeReport methods. Model adapters must decode structured commands and messages; Breed does not infer a blocking question from arbitrary prose. A future CLI must present the next action and preserve these typed records, not just echo a model's raw text.

RunOutput.next is the current action and indicates requiresResponse; notices lists all accepted events during the run, including intermediate handoffs and messages. runner.output(afterRevision) reconstructs committed history and the current gate after restart; the latest unpersisted execution error is only available in runWithOutput's result. The report is a full mission-owner view, not an authorization filter: never forward it wholesale to an agent or public CI log. Project adapters must enforce recipient visibility and protect sensitive output. The renderer is not a machine protocol. No message is allowed to bypass a human approval or modify the phase. The file store reads v1–v6 journals and writes v7 when changed. The optional Codex CLI adapter is covered by a subprocess fixture. Authenticated pilot execution is pending.

Example console output:

```text
Mission: example-42 | Revision: 5 | Phase: QUESTION
NEXT ACTION
[QUESTION] from=IMPLEMENTOR to=HUMAN event=... response-required=true
  | Which rule applies to this case?
EVENTS
[MESSAGE] from=IMPLEMENTOR to=HUMAN event=... response-required=false
  | The existing sources disagree.
```

## Human-readable code review

In addition to questions and status, require source-grounded code excerpts at handover and independent review, with an explicit `[CODE_REVIEW]` section before final approval. See [human-readable review evidence](human-readable-review.md). This is a normative contract; typed code-evidence enforcement and automatic extraction remain future implementation work.

## Consumption

Every runner report includes `[USAGE]` with request-level provider measurements when available, explicit unknown values, and known ticket subtotals. See [usage accounting](usage-accounting.md).
