# Synthetic approval consolidation

## Before inventory

Baseline commit `76665d01c644c5763e02e4bd5afd3709a8f7925a`, tree
`b4691504182f7a2c9f175dc1a98c3ffa7eeb0a30`. The Lab has six Kotlin
production files and three baseline test classes. The normal synthetic path
touches three Lab files and the core kernel:

| Component | State or contract | Responsibility |
| --- | --- | --- |
| DemoPanel and graph renderer | Graph, feedback, selection, zoom, pan | Enable approval when the human gate is selected, submit the projected approval, publish graph before success feedback |
| MissionFixture | One mutable Cooperation snapshot | Generate an event ID, serialize submission, replace the snapshot on Applied, expose a preview and replayed history |
| Core evolve | Cooperation and Event to Transition | Decide participant, target, phase, revision and duplicate admission |
| projectDemo | MissionView and topology to DemoGraph | Project three stable nodes and two links, with possible and observed transfers |

Static Lab build edges go to core, runner and the IDEA platform.
The synthetic click calls fixture approval, which allocates a UUID and enters
the synchronized submit boundary before calling core evolution. The UI then
reads a synchronized fixture view and projects it on success. Preview probes
the kernel with a fixed ID and replay builds history without changing the
fixture. The synthetic path uses in-memory state and has no filesystem port.
The baseline UI distinguishes duplicate and rejection, but projection failure
after a successful commit escapes the callback.

MissionFixtureTest covers preview, accepted revision and destination, stale
and wrong target, impersonation and duplicate delivery. DemoGraphTest covers
stable identities, graph refresh and labels. Gate selection and enablement
were characterized by reading DemoPanel. The operator recorded 9/9 Lab tests
passing with Gradle 8.14.3, Java 21 and the offline Lab test task. Installed
smoke passed on `01755b6` with the identical tree in run 50974528848,
attempt 2. The historical TDD evidence gap for mission 004 remains.

## Test-first checkpoint

`DemoGraphTest.selectedApprovalUsesHostEventIdAndPublishesConfirmedGraph`
specifies the synchronous host seam before implementation. It checks stale
rejection, commit before publication, stable links and duplicate delivery
using a deterministic host-supplied ID. The expected initial red is Kotlin
test compilation failing at the missing `publishDemoApproval` entry point.
The operator confirmed the compile-only red at baseline HEAD with the
dependency and test edits. Gradle 8.14.3 exited 1 in
`:breed-lab:compileTestKotlin` solely on unresolved `publishDemoApproval`.
No test executed during that run. Normal Breed runtime dependency insight
exited 0 and selected `toolkit-evolution-jvm:0.7.1`, variant
`jvmRuntimeElements-published`. Its JAR matched the clean consumer artifact.

## Candidate workflow

The DemoPanel click allocates an event ID and passes the selected approval
to the fixture. The typed ToolKit flow composes the kernel decision and
effect description on the same input. Under fixture synchronization, the
commit updates the authoritative snapshot before the UI reads it to publish
the graph. Feedback follows publication. If publication fails, the UI
refreshes from the fixture and reports the outcome without submitting again.

Run `:breed-lab:test --tests '*DemoGraphTest' --tests '*DemoApprovalTest'`
to exercise the synthetic workflow, publication recovery and composition
laws.

Before distribution, inspect the resolved artifact and runtime dependencies
for redistribution terms and applicable LICENSE and NOTICE files. Verify
their inclusion in the ZIP alongside the intended runtime JARs, check
duplicate classes and IDE compatibility, and record the verifier and
installed smoke against the exact ZIP checksum.

## Green and refactor checkpoints

The operator recorded 12 tests passing without skips at the first green
checkpoint. Wrong-target and recovery coverage was added after the
compile-red checkpoint. The composition test first ran at green. The
operator also reran the original red test against the green implementation
and recorded a successful build.

The first refactor used an explicit fixture-side effect loop and a bounded approval
input type. Publication cancellation propagates immediately. A repeated
publication failure logs the refresh exception and reports the committed
approval to the user. Both paths have focused tests.

The first refactor build stopped at `compileTestKotlin` because the test
module cannot implement a sealed interface from the production module.
`ApprovalInput` is an internal interface so the test can exercise the
identity fallback with an unmatched input. `ApprovalEffect` remains sealed
for exhaustive interpretation. The corrected worktree passed the checks below.

The verified refactor checkpoint had seven Kotlin production files. The added approval flow holds
a transaction-local decision and describes ordered effects. The normal
synthetic path crosses the UI, fixture, approval flow, kernel and graph
projection. The JVM toolkit artifact adds one build edge and declares Kotlin
stdlib 2.3.20 as its sole dependency. The JVM artifact contains no LICENSE
or NOTICE entry, and the matching source pin includes LICENSE and no NOTICE.
The plugin resources carry the upstream license and artifact attribution
under `META-INF/licenses/toolkit-evolution/`. The operator verified both entries in the Lab JAR inside the plugin ZIP.

## Reproduction and verified worktree

Run from the repository root with Gradle 8.14.3 and Java 21.

```sh
gradle --no-daemon --max-workers=2 --console=plain :breed-lab:dependencyInsight --configuration runtimeClasspath --dependency toolkit-evolution
gradle --no-daemon --max-workers=2 --console=plain :breed-lab:test :breed-lab:buildPlugin :breed-lab:verifyPluginStructure :breed-lab:recordLabIde :breed-lab:verifyPlugin
gradle --no-daemon --max-workers=2 --console=plain check
(cd formalization-lean && lake build)
```

The operator recorded exit 0 for the corrected worktree's Lab checks,
Gradle check and Lean build. All 14 Lab tests passed without skips. The
plugin verifier reported compatibility with IU-263.7307.353 and flagged
four deprecated and six experimental API usages.

The inspected ZIP had SHA-256
`2ccb9df014d1e7f1824dca5b47ef92de03e372a65fcd2aca186aeba80e5bca84`.
The sole added JAR was the ToolKit JVM artifact with SHA-256
`b4c829bfdbc10c8ebbfc0c4bc0e334ac371795cbf4c227d5b9bace96021a60fc`,
matching the clean registry consumer. The operator found no duplicate
class paths among 1,159 paths and confirmed the packaged Apache license
matches upstream and the attribution is present.

Install that ZIP in an isolated IDEA Ultimate 2026.3.0.1 profile with Java
21 and open the Breed Lab synthetic demo. At INITIAL_GATE revision 1,
inspect the proposal and possible edge and confirm approval is disabled
until the human node is selected. Approve once and confirm the feedback
“Demo approval recorded,” IMPLEMENTOR_PLAN revision 2 and the observed
transfer with expected revision 1 and reviewer-plan target. The operator
passed this visual scenario with the exact ZIP. The unmodified local OCR
automation failed due to startup and dialog geometry and Find Action
recognition. Private harness adjustments and operator interaction were
needed. Repository CI gates were left as configured. Hosted CI for an
exact candidate commit is pending.

The inventory shows one additional production file and an explicit
transaction-local decision and effect boundary. It does not measure
whether future changes take less effort. The paired change exercise has
no observed outcomes for this worktree.

## CSA correction and r21 verification

`cancelledRefreshPropagatesAfterOneObservationRetry` passed on the preceding implementation
in a 15-test characterization run. It records propagation after exactly one
observation retry. The corrected flow distinguishes Pending from Decided
and rejects effect description before a decision. The fixture checks the
leading commit against the kernel result under synchronization. The fixture
and publication interpreters use tail recursion over iterators. Publication
recovery lives in a separate host file, bringing the Lab to eight Kotlin
production files. Publication progress explicitly distinguishes an unused
publication port, first-attempt success, recovery success and recovery
failure. Each attempt returns `Result<Unit>`. Recovery re-reads the fixture once.
Cancellation and IDEA control-flow exceptions propagate on either attempt.

ToolKit Storage exposes synchronous read and write and can focus them with
optics. It provides no atomic read-modify-write or Compose observation.
ToolKit Store pairs Storage with a dispatcher and delegates storage access.
Here the synchronized fixture already owns the snapshot and commit, and
Compose owns graph and feedback for the lifetime of the panel. Either
adapter would still require those boundaries and add a dependency without
simplifying this workflow. The fixture keeps its existing in-memory cell.

`observationStageExtendsCompositionWithoutChangingApprovalEffects` adds a
test-only third transition that records the event ID and approval outcome.
The test lifts the two production transitions into a test state carrying
the trace and forwards their commands unchanged.
The test groups the three transitions both ways, compares their full
ordered command lists to the original composition and checks that observing
before deciding fails. This exercises an extension of the composition on
synthetic inputs. The first correction build stopped at test compilation
because the unmatched-input assertion inferred the narrower Pending type
for an invariant Evolution state parameter. The assertion now specifies
the full state type.

The operator verified the corrected r21 worktree using Gradle 8.14.3
with the commands above. All 16 Lab tests passed. The Gradle checks,
plugin build, structure check, IDE record, plugin verifier and Lean build
exited successfully. The verifier reported compatibility with
IU-263.7307.353 and flagged four deprecated and six experimental API
usages. Bytecode inspection of both tail-recursive interpreters found
backward branches and no recursive self calls.

The r21 ZIP SHA-256 is
`08eb07f442f64ab16b55c75dbe080eb0a00ddda93b4c3254eb038ecfee68ffef`.
It contained the eight expected JARs and 1,164 unique class paths, with no
duplicates. The ToolKit JVM artifact matched the registry digest above.
The packaged Apache license matched upstream and attribution was present.

The operator installed this exact ZIP in a fresh isolated IDEA profile
and passed the visual scenario above, including the disabled click and
the observed transfer inspection. The operator used the same private
startup adjustments as for r13. Stock OCR automation and hosted CI for
an exact candidate commit remain unverified.

## Controlled local-extension exercise

Hypothesis. Adding one domain transition through the candidate flow requires
fewer edits outside the approval decision and effect boundary than making an
equivalent change on the baseline. Compare isolated copies of the baseline
and verified candidate with independent fresh sessions, matched task briefs
and the same synthetic fixtures, acceptance tests, model, tools and
30-minute budget. Have a human match variants and counterbalance assignment
and order before dispatch. Score acceptance within budget first. Record
edits outside the flow or corresponding baseline responsibilities, changed
files, tokens with coverage, elapsed and active effort, interventions,
regressions, failures and timeouts for every attempt. Keep the task solution
out of the production change and retain raw results privately. The operator
will run the exercise separately after candidate verification.
