# Project-owned runners

Breed supplies the runner implementation; the adopting project supplies the herd, trust policy, configuration and execution environments. The runner module has no dependency on GitHub, Jira, an LLM SDK or a central service. Each mission has its own persisted history. The reference protocol currently schedules one agent turn per mission at a time; it does not yet compose independently concurrent missions.

## Embed the library

In a Gradle composite build (see [integration](integration.md)), add `implementation("org.evoleq.breed:runner:0.1.0-SNAPSHOT")`. The library is not published yet. A project can wire its own agents as follows (the passed environments are implemented by the adopting project):

```kotlin
import org.evoleq.breed.core.*
import org.evoleq.breed.runner.*
import java.nio.file.Path

fun missionRunner(
    reviewerEnvironment: Environment,
    implementorEnvironment: Environment
): Runner {
    val human = Participant("owner", Role.HUMAN)
    val reviewer = Participant("reviewer", Role.REVIEWER)
    val implementor = Participant("implementor", Role.IMPLEMENTOR)
    val initial = Cooperation.start("example-42", listOf(human, reviewer, implementor))
    val herd = Herd(
        RunnerSpec("review", reviewer, reviewerEnvironment),
        RunnerSpec("implement", implementor, implementorEnvironment)
    )
    return Runner(FileMissionStore(Path.of(".breed/runtime/example-42"), initial), herd)
}
```

Call `runner.next()` to execute one turn, or `runner.untilGate()` to execute ordinary handoffs until a human gate, terminal phase or blocked/uncertain effect. `runner.status()` exposes the current state and claim. A trusted, separately authenticated human boundary submits the exact revision-bound decision using `runner.human(event)`. Reopen the runner with the same genesis and private runtime directory to continue. Protect the runtime directory from agent modifications and keep it out of version control.

`local(Agent { task -> ... })` is useful for deterministic tests or trusted in-process adapters. `ProcessEnvironment` launches a configured executable with fixed argv, working directory, explicit environment, bounded input/output and process timeout. The project implements `TaskCodec` to serialize the task and parse the executable's result into a typed command. The fixture in RunnerTest exercises a real subprocess. No model-specific adapter is bundled yet. Never interpolate untrusted model output into a shell command or give an untrusted executable access to the mission store. Neither adapter is a sandbox; isolate credentials, filesystem and process trees externally. Timeout termination is best effort, not a guarantee of undoing effects or killing detached descendants. stderr is bounded/drained, not persisted as evidence.

## Claim and execution contract

1. Atomically claim the current mission revision in the store.
2. Execute outside the transaction using the selected environment.
3. Validate the returned command against the original claim and cooperation state.
4. Commit the accepted event and clear the claim in one transaction.
5. On uncertain outcome, retain the claim. A second runner cannot silently re-execute it. Human revocation prevents acceptance of a late result but does not undo or immediately cancel external effects.

FileMissionStore is a local-filesystem adapter: lock file, versioned binary journal, replay, fsync of the written file and atomic rename. It requires a private trusted directory and atomic-move support. Not a multi-host database, distributed consensus protocol, power-loss guarantee or protection against malicious same-user processes. UTF fields are limited by DataOutputStream.writeUTF (65,535 encoded bytes); large artifacts should be referenced, not embedded. Unknown/corrupt state fails closed. There is deliberately no auto-expiry of claims and no automatic recovery after an ambiguous effect; operator reconciliation and an authenticated recovery API are still needed.

## Planned boundaries

Docker, GitHub-hosted and self-hosted runners, and other CI systems can implement Environment or wrap a project-owned runner process. Remote dispatch needs a durable shared per-mission store and authenticated receipt protocol, not the local file lock. No central Breed service is required. CLI, Docker images, provider adapters and separate CI-verification events are future slices. Passing review currently means only that the reference protocol accepted a structurally valid evidence reference; it does not prove CI passed. No automatic merge/deploy. The current Lean model does not yet formalize claims, persistence or runtime effect semantics.

## Output contract

Use `runner.runWithOutput()` and render its structured result in the project's authorized output channel. See [explicit agent and runner output](output-contract.md) for questions, informational messages, approval targets, blockers, handovers and recovery after restart. Existing `untilGate()` remains the low-level execution API.

## Managed workspaces

Additional agent checkouts belong under a project-configured workspace root, grouped by project, mission and participant. See [workspace management](workspaces.md) for the Git worktree adapter and lifecycle limits.

## Human-readable code review

In addition to questions and status, require source-grounded code excerpts at handover and independent review, with an explicit `[CODE_REVIEW]` section before final approval. See [human-readable review evidence](human-readable-review.md). This is a normative contract; typed code-evidence enforcement and automatic extraction remain future implementation work.

## Usage accounting

The runner records consumption metadata separately from cooperation decisions, including unsuccessful dispatches. See [usage accounting](usage-accounting.md).
