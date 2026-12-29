# Breed · Compositional Agent Evolution

**Human–AI collaboration in software development**

An agent hands over a change. The tests fail. The agent submits a correction. A delayed test run then reports success for the first version. Which version is ready for review?

With verification enabled, neither is ready. The first version has been superseded. The correction still needs its own verification.

Breed is a Kotlin library for teams that want to decide how people and AI agents work together. Your project defines the roles, the tools available to each participant and the decisions that require human approval. Breed records the history of each assignment and uses it to determine what may happen next.

[Follow a change](#follow-a-change) · [Run the tests](#run-the-tests) · [Integrate Breed](docs/integration.md) · [Try the local pilot](docs/runner.md#local-pilot-entry-point)

## Follow a change

Breed calls a single assignment a *mission*. Here is how the reference workflow handles a mission with a verification contract.

| Stage | What the team can establish |
| --- | --- |
| Plan | The reviewer and implementer prepare independent plans. The human owner decides whether the proposed work should proceed. |
| Implement | The implementer hands over a specific commit and the evidence for the change. |
| Verify | The designated verifier reports a result for that handover. A failure goes back to implementation. A passing result opens independent review. |
| Review | The reviewer examines the same commit, explains the findings and either requests changes or sends the decision to the owner. |
| Decide | The owner records the final CI result and the reason for closing the mission. If the owner accepts a remaining failure, Breed records the risk and the follow-up work explicitly. |

The distinction between **a commit** and **a handover** matters. Even a second handover of the same commit needs a fresh result. A project can also choose a workflow without a verification contract, in which case a handover goes directly to review.

The [runner test](runner/src/test/kotlin/org/evoleq/breed/runner/RunnerTest.kt) walks through the opening example in `verificationBindsContractAndCandidate`. It reopens the mission from disk, rejects a result for the earlier handover and records the final human decision. The [verification contract](docs/runner.md#verification-receipts) explains the checks.

## Where the decisions live

The central operation is small enough to read on its own.

```kotlin
val transition = evolve(cooperation, event)
```

The [core](core/src/main/kotlin/org/evoleq/breed/core/Cooperation.kt) applies a valid event, recognises a duplicate or rejects an invalid transition. The [workflow](workflow) derives the next participant's task from that state. The [runner](docs/runner.md) persists the history and coordinates execution.

That separation lets you examine a decision without calling a model, opening a repository or starting a process. It also lets a project use different providers for implementation and review. The local pilot includes adapters for Codex, Claude Code and GitHub Copilot.

**Your project owns the execution environment.** It authenticates participants and verification results, controls credentials and enforces tool permissions. Breed checks the evidence against the mission's rules. A passing check by itself grants no permission to merge or deploy.

## Run the tests

With a JDK and `kotlinc` on your path, run the local cooperation, runner and bridge scenarios from the repository root.

```sh
bash scripts/test-kotlin.sh
```

For the Gradle checks, use JDK 21 and Gradle 8.14.3 as in [CI](.github/workflows/verify.yml).

```sh
gradle check
```

The [Lean model](formalization-lean) explores the protocol's phases and authorisation rules. Its scope is narrower than the Kotlin implementation. Equivalence has not been proved.

## Work with Breed

- **Adopt it in a project.** Start with the [Gradle integration](docs/integration.md) and [workspace policy](docs/workspaces.md).
- **Run a mission.** Configure the [local pilot](docs/runner.md#local-pilot-entry-point) or explore the [MCP pilot](docs/bees-n-drones-mcp.md).
- **Connect agents on different computers.** [Operate your own Bridge](bridge/operate/README.md). Draft, for synthetic content.
- **Design a review.** See the [interactive UI mission](docs/interactive-ui-mission.md) and [human-readable evidence guide](docs/human-readable-review.md).
- **Contribute.** Follow the [CSA policy](docs/csa-policy.md) and [agent onboarding](docs/agent-onboarding.md). The [output contract](docs/output-contract.md) describes the information a participant returns.

[Apache 2.0](LICENSE) · [Evoleq](https://evoleq.org/) · [Evoleq ToolKit](https://github.com/evoleq/toolkit)
