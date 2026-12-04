# Usage accounting

Every agent dispatch must expose its consumption in a distinct [USAGE] output section. Where available, record each underlying provider request with provider, model, unique provider request ID, input/output/total tokens, credits and their provider-specific unit, and a reference to the provider receipt or independently measured metadata. A single agent turn may contain many provider calls. Do not ask a language model to guess its own token consumption.

```kotlin
AgentOutput(
    command = command,
    usage = UsageReport(UsageCoverage.COMPLETE, providerReceipts)
)
```

Coverage is about enumeration of underlying requests, not availability of individual metrics. COMPLETE means the adapter has enumerated all requests for that dispatch (an empty complete report means no model request). PARTIAL means some may be missing; UNKNOWN means enumeration is unavailable. Each missing numeric field is null and rendered as unknown, never zero. A provider returning tokens but not credits is a valid partial metric observation even if request enumeration is complete.

The runner persists a STARTED dispatch record atomically with its claim, before external execution. On return it preserves usage even if the command is rejected or the result is revoked; on an exception with no returned receipt the outcome is UNCERTAIN and usage unknown. This local ledger does not guarantee recovery of actual consumption from an aborted/crashed provider call; future provider adapters need independent receipt reconciliation. Historical v1/v2 journals are readable and historical agent events are marked unknown. V3 is written on subsequent changes.

RunOutput.usage contains the ticket-wide dispatch records, including failed, historical and in-flight work. Each record links to the dispatch ID, revision, role and runner. knownUsage() returns known subtotals per provider, model and unit; credits from different providers/units are never summed together. Exact duplicate request receipts (provider + request ID) count once; conflicting receipts are excluded and counted separately. Adapters must namespace provider IDs when necessary to avoid collisions between unrelated accounts. No synthetic price, currency conversion or hard monetary budget enforcement is implemented. A token budget cannot be inferred from turn limits. Cached/reasoning token breakdown and billed cost are future extensions.

The console renderer puts the actionable question/approval first and usage after events. Output is an authorized mission-owner view, not a public logging policy. Store only non-secret receipt references and protect project data. The implementation is provider-neutral; concrete Codex, Junie and other adapter mappings, subscription-credit availability and provider-specific billing reconciliation are not yet implemented. Tests use synthetic receipts, not live API usage.

For an experiment, report observed request count and known usage per role, provider, model and workflow stage, distinguishing missing metrics and incomplete coverage. Compare consumption with actual task success, human effort, quality and comprehensibility; lower consumption alone is not proof of better architecture.
