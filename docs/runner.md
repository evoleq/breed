# Project-owned runners

Breed supplies the runner implementation; the adopting project supplies the herd, trust policy, configuration and execution environments. The runner module has no dependency on GitHub, Jira, an LLM SDK or a central service. Each mission has its own persisted history. The reference protocol currently schedules one agent turn per mission at a time; it does not yet compose independently concurrent missions.

Before running live roles, review the [portable execution requirements](portable-execution.md) for deployment configuration, isolation, offline checks and recovery.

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

`local(Agent { task -> ... })` is useful for deterministic tests or trusted in-process adapters. `ProcessEnvironment` launches a configured executable with fixed argv, working directory, explicit environment, bounded input/output and process timeout. The project implements `TaskCodec` to serialize the task and parse the executable's result into a typed command. The fixture in RunnerTest exercises a real subprocess. The optional `codex` module supplies a CLI adapter described below. Never interpolate untrusted model output into a shell command or give an untrusted executable access to the mission store. Neither adapter is a sandbox; isolate credentials, filesystem and process trees externally. Timeout termination is best effort, not a guarantee of undoing effects or killing detached descendants. stderr is bounded/drained, not persisted as evidence.

## Codex CLI adapter

Add the optional `org.evoleq.breed:codex` module through the Breed composite build. Create a `CodexEnvironment` per role with an absolute CLI path and managed workspace path, an explicit environment containing the project's chosen authentication configuration, a pinned model, and project-owned instructions. The adapter starts one ephemeral `codex exec` turn with approval prompts disabled. Planning and review use read-only mode. Only the implementor's implementation phase uses workspace-write. The deploying project supplies the surrounding execution isolation and trusted project configuration.

The adapter binds a fresh [private scratch directory](portable-execution.md#private-scratch-storage) to `TMPDIR` for every invocation. Use a Codex CLI supporting named permission profiles even when the project supplies no additional protected paths.

The adapter decodes JSONL, accepts a typed final reply after a completed turn, and records the available turn-level token counts as partial usage. Commands that grant human authority are excluded from the reply schema. The kernel still validates actor, phase, target and evidence. A failed or invalid reply retains the dispatch claim and records usage if present in the CLI output.

The Codex exec error event exposes a message string. A text error alone cannot establish that a failed turn produced no effects. The adapter therefore keeps these cases in reconciliation. Runner-level quota waiting is tested using typed effect-free deferrals. The local pilot checks ChatGPT account rate limits before launching an agent. If the Codex bucket is exhausted, it defers before dispatching and uses the latest reset time across exhausted windows. At a scheduled retry the pilot checks again. An unavailable account snapshot leaves ordinary agent execution available. Ambiguous failures reported after agent launch still require reconciliation. Host scheduling remains pending. The subprocess fixture exercises the normal JVM process boundary without an authenticated or billable Codex call.

## Claude Code CLI adapter

The optional `org.evoleq.breed:claude` module supplies `ClaudeEnvironment` with the same turn prompt, reply schema and decoding as the Codex adapter. Both take them from the `reply` module. Each turn is a fresh `claude -p` process without session persistence, user or repository settings, skills or configured MCP servers. Repository settings could otherwise grant permissions or start hooks. This also skips automatic loading of `AGENTS.md` and `CLAUDE.md`, so the prompt tells the agent to read them.

- Planning, review and `run-read-only` use `dontAsk` without allow rules. Claude Code then admits workspace reads and its read-only shell commands and denies the rest. A combined command is denied as a whole if one part is not read-only, so the prompt asks for separate commands. This is a permission check by the CLI, not an OS sandbox.
- The implementor's implementation phase may edit the workspace and run shell commands inside Claude Code's OS sandbox. The turn fails if the sandbox is unavailable. Outside the worktree, the sandbox may write only the Git data a commit needs. Shared Git configuration and hooks stay excluded. No network domains are allowed, so provide build dependencies in advance.

With separate execution settings, the pilot also denies role commands access to the mission journal and the saved sign-in.

To keep the pilot off the host system, use the [Claude container](bees-n-drones-mcp.md#use-claude-code-for-the-roles). The sandbox requires Linux, WSL2 or macOS. On Linux and WSL2 install `bubblewrap` and `socat`. Native Windows is not supported by the sandbox or by the pilot.

Sign in once with `claude auth login` under the account that runs the pilot, or supply `CLAUDE_CODE_OAUTH_TOKEN`. The pilot does not forward `ANTHROPIC_API_KEY`, which would otherwise replace the subscription. Usage is recorded as partial, with one receipt per model and turn. Input counts include cached tokens. The CLI's list-price estimate is not recorded as credits.

Claude Code has no documented quota query without a model turn. The pilot therefore cannot defer a Claude turn in advance. A turn that hits a usage limit stays `UNCERTAIN`. Inspect the worktree, then use `release-for-retry` after the limit resets. After a rejected handover, use `repeat-handover` instead.

## Claim and execution contract

1. Atomically claim the current mission revision in the store.
2. Execute outside the transaction using the selected environment.
3. Validate the returned command against the original claim and cooperation state.
4. Commit the accepted event and clear the claim in one transaction.
5. On uncertain outcome, retain the claim. A second runner cannot silently re-execute it. Human revocation prevents acceptance of a late result but does not undo or immediately cancel external effects.

FileMissionStore is a local-filesystem adapter: lock file, versioned binary journal, replay, fsync of the written file and atomic rename. It requires a private trusted directory and atomic-move support. Not a multi-host database, distributed consensus protocol, power-loss guarantee or protection against malicious same-user processes. UTF fields are limited by DataOutputStream.writeUTF (65,535 encoded bytes); large artifacts should be referenced, not embedded. Unknown/corrupt state fails closed. There is deliberately no auto-expiry of claims and no automatic recovery after an ambiguous effect; operator reconciliation and an authenticated recovery API are still needed.

## Planned boundaries

Docker, GitHub-hosted and self-hosted runners, and other CI systems can implement Environment or wrap a project-owned runner process. Remote dispatch needs a durable shared per-mission store and authenticated receipt protocol, not the local file lock. No central Breed service is required. A first optional Codex adapter is available. Use managedWorktree to attach the project’s workspace policy. Host scheduling remains pending. CLI entry points, Docker images and provider-specific CI receipt importers are future slices. Passing review currently means only that the reference protocol accepted a structurally valid evidence reference; it does not prove CI passed. No automatic merge/deploy. The current Lean model does not yet formalize claims, persistence or runtime effect semantics.

## Output contract

Use `runner.runWithOutput()` and render its structured result in the project's authorized output channel. See [explicit agent and runner output](output-contract.md) for questions, informational messages, approval targets, blockers, handovers and recovery after restart. Existing `untilGate()` remains the low-level execution API.

## Managed workspaces

Additional agent checkouts belong under a project-configured workspace root, grouped by project, mission and participant. See [workspace management](workspaces.md) for the Git worktree adapter and lifecycle limits.

## Human-readable code review

In addition to questions and status, require source-grounded code excerpts at handover and independent review, with an explicit `[CODE_REVIEW]` section before final approval. See [human-readable review evidence](human-readable-review.md). This is a normative contract; typed code-evidence enforcement and automatic extraction remain future implementation work.

## Usage accounting

The runner records consumption metadata separately from cooperation decisions, including unsuccessful dispatches. See [usage accounting](usage-accounting.md).

## Verification receipts

Pass an immutable `VerificationContract` to `Cooperation.start` to make handover wait for external verification. The project schedules its existing checks independently. Its authenticated verification boundary calls `runner.verified` with the verifier identity, stable delivery ID, repository, contract version, handover ID, full commit, outcome, execution environment and artifact reference. The caller establishes the receipt's authenticity. Breed checks scope and replay identity.

A failed receipt returns to implementation with the failure available in the agent task. A passing receipt enables independent review. A new handover requires its own receipt, even if it uses the same commit. Final approval still belongs to the human. Missions started without a verification contract retain their existing flow.

At the final gate of a mission with a verification contract, closure uses `Command.Close` rather than a bare approval. The command persists a `CloseDecision` containing the candidate commit, CI run/job, outcome, environment, artifact and human rationale. A passed receipt exposes `DONE`; a failed receipt requires at least one follow-up ID and exposes `DONE_WITH_ACCEPTED_RISK`. The local pilot accepts `close EVENT_ID RUN_ID JOB_ID passed|failed ENVIRONMENT ARTIFACT RATIONALE [FOLLOW_UPS]`. A risk-accepted closure is explicit evidence of deferral, not a green verification result.

## Local pilot entry point

Run `gradle :pilot:installDist` and invoke `pilot/build/install/pilot/bin/pilot CONFIG status` on the pilot host. Supply a local Java properties file with `mission`, `project`, `repository`, `workspaceRoot`, `runtimeDirectory`, `model`, `codexExecutable`, `claudeExecutable` or `copilotExecutable`, `verificationContract`, `baseCommit`, `implementationBranch`, `reviewerInstructions` and `implementorInstructions`. Paths are relative to the config file, or absolute. Select the agent with `provider=codex` (default), `provider=claude` or `provider=copilot`. A role can differ through `reviewerProvider` and `reviewerModel`, or `implementorProvider` and `implementorModel`. A role with its own provider must name its own model. A missing or empty role setting is an error. An unknown setting is an error too, so a typo cannot remove a limit. The model settings combine as follows:

| Settings | Reviewer | Implementor |
| --- | --- | --- |
| `model=A` | A | A |
| `reviewerModel=A`, `implementorModel=B` | A | B |
| `model=A`, `implementorModel=B` | A | B |
| `reviewerModel=A` only | Error: `implementorModel` or `model` is missing | |
| `model=A`, `reviewerModel=` (empty) | Error | |
| `model=A`, `reviewer.model=B` or another misspelling | Error | |

Breed checks only the settings. The provider decides whether a model exists.

#### Effort and limits

Set the reasoning effort with `effort` for both roles, or with `reviewerEffort` and `implementorEffort`. A role with its own provider does not inherit `effort`. Without a setting the provider chooses. Levels from lowest to highest:

| Provider | Levels |
| --- | --- |
| Codex | `none`, `minimal`, `low`, `medium`, `high`, `xhigh`, `max`, `ultra` |
| Claude | `low`, `medium`, `high`, `xhigh`, `max` |
| Copilot | `none`, `minimal`, `low`, `medium`, `high`, `xhigh`, `max` |

A model or an older CLI may support fewer levels. The provider then decides what happens.

The owner can limit each role in the mission file:

```properties
# From cheapest to most expensive. Breed does not know prices.
claudeModels=haiku,sonnet,opus
codexModels=small-model,large-model
# provider:model:effort, one entry per permitted provider
reviewerLimit=claude:opus:high,codex:large-model:medium
implementorLimit=claude:sonnet:medium

model=sonnet
provider=claude
effort=low
changeReason=Small documentation change
```

- Below the limit, model and effort can change freely between invocations, also back up to the limit. Both must be within the limit.
- With a limit, an unlisted model, a provider without an entry or a missing effort is an error. No agent starts and the mission does not change.
- Names must match exactly. An alias and a full model name are different entries.
- The execution file named by `BREED_PILOT_EXECUTION_CONFIG` cannot set or change limits. Keep the mission file outside every workspace and writable only by the owner.
- `status` shows the choice and the limit of both roles, or why they are refused. `status`, `stop` and the other commands that start no agent keep working in that case.
- A role without a limit is not restricted.
- To exceed a limit once, the owner runs `run-once-above-limit ROLE REVISION PROVIDER:MODEL:EFFORT REASON`, for example `run-once-above-limit implementor 4 claude:opus:high "Difficult migration"`. It starts exactly one turn, only if that role is next at that revision. The model must be listed. No approval is stored, so the next `run` uses the configured choice again. The command is not available with signed decisions. Like the other operator commands it must be out of reach for agents.
- `role-settings.log` in `runtimeDirectory` records time, role, mission revision, old and new choice and `changeReason` when a turn starts with a different choice than the role's previous turn. If the log cannot be written, no agent starts and the turn waits for `release-for-retry`, or for `repeat-handover` after a rejected handover. It shows what Breed requested. A provider or a wrapper around its CLI can still use something else.

The host supplies the saved CLI authentication. The implementation branch must already exist and be available for a worktree.

Run `pilot CONFIG inventory` to list registered worktrees under the configured `workspaceRoot/project`. This command requires only `repository`, `workspaceRoot` and `project`. It lists entries by mission and participant and shows the registered path, HEAD, full branch ref and detached, locked and prunable flags. Paths are quoted and escaped on one line. A missing workspace root or a project with no matching registrations prints `No managed worktrees.` Inventory does not initialize mission state, provision checkouts or prune stale registrations.

- `run` advances the mission to a gate, an external dependency, a quota wait or a blocked claim and exits.
- `run-read-only` uses the normal mission transitions but asks the agent CLI to use read-only mode for the invocation.
- `repeat-handover DISPATCH_ID COMMIT` asks the implementor once more for the handover of a finished commit, without write access. See [Repeat a rejected handover](#repeat-a-rejected-handover).
- `status` reads the persisted handoff and reports the exact next action without invoking an agent.
- `wake-at` prints only the UTC time of a pending quota retry, if any. A host scheduler can call `resume-due` periodically. It exits without invoking an agent unless a saved quota wait is due. Competing invocations can consume that wait only once. The pilot command does not install a host scheduler.
- `approve EVENT_ID TARGET_ID` and `answer EVENT_ID TEXT` enter human decisions. Use `feedback EVENT_ID KIND RECIPIENT GATE TEXT [SOURCE] [REPEATS]` to record a human input and `disposition EVENT_ID FEEDBACK_ID STATUS EXPLANATION [EVIDENCE]` to record its resolution or explicit deferral. `stop EVENT_ID REASON` stops the mission.
- `close EVENT_ID RUN_ID JOB_ID passed|failed ENVIRONMENT ARTIFACT RATIONALE [FOLLOW_UPS]` records a bound CI receipt and closes at `DONE` or `DONE_WITH_ACCEPTED_RISK` (comma-separated follow-up IDs for a failed receipt).
- `verification EVENT_ID HANDOVER_ID COMMIT passed|failed ENVIRONMENT CONTRACT_ID ARTIFACT` is a local operator import after authenticating the external verifier and checking the artifact. Use a private mission directory and restrict the command to the designated operator.

### Signed approvals and verification

The optional [SignedAuthority](../runner/src/main/kotlin/org/evoleq/breed/runner/SignedAuthority.kt)
adapter checks detached Ed25519 signatures for `approve`, `close` and `verification`.
To require it, provision three settings in the protected mission file.
Use distinct public keys in standard Base64-encoded X.509 SubjectPublicKeyInfo
format. Keep the corresponding private keys with separate external signers.

```properties
authorityMode=ED25519_V1
authorityHumanKey=REPLACE_WITH_HUMAN_PUBLIC_KEY
authorityVerifierKey=REPLACE_WITH_VERIFIER_PUBLIC_KEY
```

Execution overrides cannot change these settings. Partial or invalid
settings, unknown authority options and assigning the same key to both
signers block initialization. When all authority settings are absent,
the existing trusted local operator flow remains available. Protect configuration selection
and the private mission directory. Anyone able to replace the entire
configuration or write the store directly is outside this boundary.

In signed mode append the original revision, phase and standard Base64
signature to the following commands. Unsigned forms are rejected.

```text
approve EVENT_ID TARGET_ID REVISION PHASE SIGNATURE
close EVENT_ID RUN_ID JOB_ID passed|failed ENVIRONMENT ARTIFACT RATIONALE [FOLLOW_UPS] REVISION FINAL_GATE SIGNATURE
verification EVENT_ID HANDOVER_ID COMMIT passed|failed ENVIRONMENT CONTRACT_ID ARTIFACT REVISION VERIFICATION SIGNATURE
```

Use a stable event ID. The human independently confirms the exact target
in `INITIAL_GATE` or `PLAN_GATE` and signs the reviewed candidate and CI decision at `FINAL_GATE`. The external verifier
checks the artifact and signs its own result for `VERIFICATION`. Pilot
uses participants `owner` and `verifier` respectively. The immutable
contract uses the project identifier as repository, the configured
contract ID and required code review. Use unique mission IDs within that
trust domain. Reusing the same signed event after a restart is idempotent.
A different command under an existing event ID is rejected. The journal
retains the typed event. Archive detached signature evidence separately
if the project needs later independent signature validation.

For interoperable signers use `SignedAuthority.signingBytes(contract, phase, event)`.
The v1 payload uses big-endian integers. Each string is a four-byte
byte count followed by strict UTF-8 bytes, without normalization.
Booleans are one byte (0 or 1). The ordered fields are

1. `breed.signed-decision.ED25519_V1`, contract repository, contract ID,
   verifier ID and the boolean requiring code review.
2. Mission, event ID, signed 64-bit revision, phase name, participant role
   name and participant ID.
3. `APPROVE` followed by the target ID, `CLOSE` followed by the review ID,
   receipt repository, contract ID, commit, run ID, job ID, boolean outcome,
   environment, artifact, rationale, four-byte follow-up count and ordered
   follow-up strings (comma-separated in the CLI), or `VERIFY` followed by
   receipt repository, contract ID, handover ID, full commit, boolean
   outcome, environment and artifact reference.

Only these three typed commands with empty message lists are supported.
Other operator actions and the low-level `Runner.human` and `Runner.verified`
interfaces remain trusted local operations. Keep them inaccessible to
workers. This mode supplies no login, key provisioning, key rotation
or artifact validation service. See the [synthetic test](experiments/authority.md).

### Agent onboarding

Before assigning work, use the [onboarding procedure](agent-onboarding.md)
and [private template](examples/agent-onboarding.md). Check access and scope
without invoking a provider. Preserve role separation.

### Operator changes

Follow the [mandatory operator shift procedure](operator-shift.md) before
assuming control of a mission, its branch or its worktree. Use a private
[handoff record](examples/operator-shift.md). Supply the approved decisions
and existing implementation inventory to both roles before the next authorized
planning step. Preserve the active gate and original journal.

### Host layout for a pilot mission

Copy [pilot.properties](examples/pilot.properties) into a private directory on the pilot host. Keep `source`, `workspaces` and `runtime` on persistent storage. The worktree root must be separate from the source checkout. The host account that runs the pilot uses its own agent CLI authentication. The config file references project-owned role instruction files and contains no credentials.

Use `status` for the first check. It should report the initial reviewer turn without creating any agent worktree or contacting the provider. Run the existing verification independently on the exact candidate commit. The operator imports the result with `verification` after checking the artifact and its provenance.

Run `resume-due` periodically under the same account and with the same config path. A host-local timer can invoke it while normal GitHub CI remains separate. It exits without starting a model turn when there is no due quota wait. Use a private deployment repository or a dedicated isolated environment if GitHub Actions will dispatch work to a self-hosted host.

### Planning and review instructions for Breed itself

For missions changing Breed, include the [mandatory CSA policy](csa-policy.md) in both role instructions or give both roles access to the pinned revision. Check the reviewer baseline as well as the implementation branch. Local setup preserves existing role files, so reconcile older instructions explicitly before the next dispatch. Adopting projects supply their own policies.

### Recover a rejected reply

Check `pilot CONFIG status` after a blocked run, even when the CLI exits successfully.
Match the current event ID to its usage record. What you can do depends on whether the
turn was allowed to change something:

| Outcome | Meaning | Recovery |
| --- | --- | --- |
| `REJECTED` in a planning phase | The read-only turn ended, but its reply breaks a rule | Release it, then `run-read-only` |
| `REJECTED` in `REVIEW` | As above, or the source evidence is invalid | Release it, then `run` |
| `REJECTED` in `IMPLEMENT` | The work may be done, but the handover breaks a rule or its source evidence is invalid | [Repeat only the handover](#repeat-a-rejected-handover) |
| `UNCERTAIN` | The agent crashed, timed out or sent an undecodable reply | First establish that execution has ended and inspect any external effects, then release it. In `IMPLEMENT`, repeat only the handover if the work is finished and committed |
| `STARTED` | The turn is still running, or Breed itself ended during it | Wait. If Breed ended, [mark the turn as ended](#recover-a-turn-after-breed-itself-ended) |

To release a turn, find the cause and correct the role instructions if needed. After human
authorization, run `pilot CONFIG release-for-retry DISPATCH_ID` once, then continue with the
command for the phase. The rejection, usage, revision and earlier plans are
preserved. The next turn is a new model call with a fresh ID. Every repetition needs its own
authorization. An active call cannot be released.

Do not use `run-read-only` after releasing a review. If the new review requests changes, the
same call continues with `IMPLEMENT`, where the implementor then has no write access. A
handover it returns without valid evidence is rejected and has to be repeated.

In `REVIEWER_DIALOGUE` and `IMPLEMENTOR_DIALOGUE`, the first joint plan requires `PROPOSE`.
An `AGREE` must reference the other participant's current joint proposal. An accepting
`REVIEW` must cover all five aspects if the contract requires a code review.

### Recover a turn after Breed itself ended

If the Breed process is killed or the host restarts during a turn, the turn stays `STARTED`:

1. Check that no agent process of this turn is left, on the host and in every container. An agent
   can outlive Breed, and Breed cannot see that.
2. Run `pilot CONFIG mark-ended DISPATCH_ID`. The outcome becomes `UNCERTAIN`. Nothing starts.
3. Continue as for `UNCERTAIN`: inspect any effects, then use `release-for-retry`, or
   `repeat-handover` for finished and committed work.

While a turn runs, Breed holds a lock on `turn-DISPATCH_ID.lock` in `runtimeDirectory`. The operating
system drops it when the process ends. `mark-ended` refuses while the lock is held, also from another
container on the same host that shares the directory. Do not rely on it across hosts or on network
file systems. Breed cannot check turns started by a version without this lock. `mark-ended` then prints a
warning and accepts your statement, so update Breed only when no turn is running. Usage of an ended turn stays unknown.

### Repeat a rejected handover

Breed never repeats implementation work after a rejected handover, because it may already be
done. The owner asks only for the handover:

1. Read the rejected reply and inspect the implementation branch and worktree. The finished
   work must be committed, and the worktree must be clean.
2. Correct the implementor instructions if the agent would repeat the mistake.
3. Run `pilot CONFIG repeat-handover DISPATCH_ID COMMIT` with the full commit ID.

Breed first checks that the commit is the head of the implementation branch and that the
worktree has no uncommitted or untracked files. Otherwise nothing starts and the mission stays
unchanged. Then exactly one turn runs without write access. Breed
accepts only a handover of that commit and checks the worktree again afterwards. The check does not
find ignored or hidden files, changes that were undone, or other branches and Git settings. The
source shown for review is not affected, because Breed reads it from the commit. Verification,
independent review and human approval follow as usual, so continue with `run`.

Breed does not judge whether the commit contains finished work. If work is missing, hand it over
anyway. The review can then request changes, and a normal implementation turn follows. The handover
and the review each use one turn of the turn limit. A mission that reaches the limit stops for good.

A question is accepted even with superfluous source selections. After the answer, the implementation
continues normally. In a repeated handover, a question is rejected like any other reply.

The owner can also only ask for a handover if Breed rejected another implementation reply, for example a new proposal.
Breed cannot tell whether that turn already did some work.

A repetition can fail as well. After a rejected reply, a crash or a timeout, use `repeat-handover`
again with the new dispatch ID. If Codex reports missing quota, the earlier dispatch stays in place
and can be repeated later. No scheduler continues it, and `status` does not show the time. Other
providers end such a turn as `UNCERTAIN`. Once an implementation reply was
rejected, `release-for-retry` refuses every further attempt in the same implementation phase.

### Read a rejected reply

Breed keeps every decoded but rejected reply in
`rejected-replies/ROLE-REVISION-DISPATCH_ID.txt` in `runtimeDirectory`, and the blocked output
names the file. It contains the reason, verdict, text, selected ranges and messages. The
mission does not change. `status` shows neither the reason nor the file name, but the event ID
of its blocked entry is the dispatch ID in the file name.

The file is for reading only. It is not a review result and cannot be imported. Treat its text
as untrusted agent output, and keep it private like the journal. Breed never deletes it. A reply
that Breed cannot decode is not kept. The text is also missing if the owner stopped the mission
during the turn, if writing the file failed, or if Breed ended after it stored the outcome and
before it wrote the file. An interrupted write can leave an `incomplete-*.tmp` file.

### Size limits

The journal holds at most 65,535 bytes per text. A reply can have at most 100 messages of 10,000
characters each, and a handover or review at most 10,000 references. A larger reply is `REJECTED`. Breed records its usage and keeps the reply for reading. A human decision that is too
long is refused and changes nothing.

### Source evidence limits

An excerpt shows at most 40 lines. Breed splits a selected range of 41 to 80 lines into
two excerpts and marks both notes with the original range, for example
`[Breed split lines 81-123, part 1 of 2]`. No agent runs again. Split ranges count towards
the limit of 10 excerpts. A range is not split if its note would exceed 2048 characters with
the mark. The mark is a reading aid and no proof, because an agent can write the same text into
a note. The shown line numbers and source always come from the commit.

Other invalid evidence rejects the reply, for example a wrong path, a line after the end of the
file or a file that is not valid UTF-8 text.

### GitHub Actions pilot dispatcher

The manual **Breed Pilot** workflow targets the `solyton-breed` label and checks that the assigned runner is named `solyton`. The job runs from the default branch and uses the host-installed entry point at `~/.local/bin/breed-pilot` with `~/.config/breed/pilot.properties`. The runner account supplies the existing Codex authentication and persistent worktrees. The public job log reports only the invocation result. Mission output stays in `~/.local/state/breed/dispatch-reports` on the host.

To check the wiring, dispatch `status` first. Use `run` for an explicitly authorized agent invocation. Use `resume-due` for a due wait or from the previously described host scheduler. Enable only trusted workflow revisions on the runner group. The dispatcher has no pull-request trigger and does not check out arbitrary workflow input as code.
