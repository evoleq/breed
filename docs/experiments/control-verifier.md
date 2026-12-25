# Portable control verification for Breed

**Decision proposed on 2026-12-18.** Allow an otherwise valid verifier
response to report individual controls as `NOT_TESTED`. Keep all seven
keys mandatory. Keep dispatch blocked unless every required check passes.
This is a design and offline protocol study. No production verifier was
installed. The [last deployment trial](portable-scratch.md) still has
seven unverified controls in each phase.

## What the current interface can establish

The [preflight contract](../portable-execution.md#launcher-and-verification)
defines seven exact success values. At commit
`cff30ecd31bfe74abe71a3d759b6e5aa615ea720`, probe version 2 does the following.

1. [Deployment.kt](../../preflight/src/main/kotlin/org/evoleq/breed/preflight/Deployment.kt)
   hashes the deployment file and checks the configured executables against
   their SHA-256 pins. The operator must protect both the configuration and
   the verifier's dependencies. A pinned interpreter alone leaves scripts
   passed as arguments outside the integrity check.
2. [Main.kt](../../preflight/src/main/kotlin/org/evoleq/breed/preflight/Main.kt)
   runs the six built-in checks. With all six passing, it calls the optional
   verifier with its configured arguments followed by `PHASE FIXTURE MARKER
   CONFIGURATION_FINGERPRINT`. The worker has already exited. Final fixture
   deletion happens after the verifier returns.
3. [Process.kt](../../preflight/src/main/kotlin/org/evoleq/breed/preflight/Process.kt)
   starts the verifier directly in the fixture directory with synthetic
   home and scratch paths. It bounds stdout to 64 KiB, discards stderr and
   gives the invocation 20 seconds. The worker's search path can include
   the verifier's directory. Keep privileged services and credentials out
   of this environment. Treat all fixture content as untrusted.
4. The harness checks the marker, phase, configuration digest, exact key
   set, success strings and format of the effective digest. It does not
   independently recompute the effective digest or observe how the verifier
   obtained its results. The marker is visible to the worker. It correlates
   runs but cannot authenticate evidence. A trusted verifier and protected
   input channel are essential.
5. The preflight reports readiness. The current pilot has no automatic
   dispatch gate consuming that report. A deployment must enforce the gate.
   Passing the preflight cannot approve a mission or authenticate a human.

## Smallest next change

Limit the first change to the receipt evaluation in `Main.kt`, its
`PreflightTest.kt` fixtures and the protocol documentation. Keep the existing
CLI, configuration, digest checks, success strings and command timeout.
Use the existing verdict enum. No new runtime or external service is needed.

| Input after the six built-in checks pass | Required result |
| --- | --- |
| No verifier | Seven NOT_TESTED, BLOCKED, exit 1 |
| Matching envelope, all seven keys, one exact success and six literal `NOT_TESTED` values | One PASS and six NOT_TESTED, BLOCKED, exit 1 |
| Matching envelope, a measured violation | FAIL for that control, BLOCKED, exit 1 |
| Missing or extra key, malformed output, mismatched binding, invalid effective digest, timeout or failing verifier | No credited controls, FAIL, BLOCKED, exit 1 |
| All seven exact successes in a valid response | Thirteen PASS, exit 0. Synthetic results remain test-only |

Validate the whole envelope first. Preserve existing exact matches. Map only
the literal JSON string `"NOT_TESTED"` to an unmeasured result with a fixed
redacted reason. Reject unexpected types or values. Do not copy raw output
to the report. Keep a missing capability, an observed violation and a verifier
execution error distinguishable. Use the existing synthetic launcher to
test these rules. Assert the complete verdict counts and process exit.
The first mixed test should change from 7 PASS and 6 FAIL today to **7 PASS
and 6 NOT_TESTED**. Both must remain blocked. Version the new semantics
before relying on the resulting reports.

## Collecting real evidence

Keep the control names, expected effects, challenges and verdicts portable.
Let a deployment adapter collect platform-specific facts. A verifier that
only inspects its own process measures the wrong subject. Use either trusted
observations captured while the worker is alive or a second deterministic
probe under the same phase launcher and policy. Bind that run to the same
verified toolchain, identity, mounts, access rules, resource limits and
phase. Refuse to credit results when equivalence cannot be shown.

The four current arguments omit the launcher and expected policy details.
Supply a protected deployment manifest through the verifier configuration
and check its binding to the supplied configuration digest. Derive the
effective digest from a versioned, deterministic description of observed
settings and tool identities. Compare it with the approved deployment at
the point of use. Keep the per-run marker separate from stable settings.
Use a trusted supervisor for observations that require seeing the worker
or its teardown. Retrieve evidence over a protected channel outside any
worker-writable directory. Never expose a host control socket to the worker.
A local verifier can be sufficient. For remote observations, authenticate
the producer and reject replays. The distinction between evidence, appraisal
and authorization follows [RFC 9334, section 3](https://www.rfc-editor.org/rfc/rfc9334.html#section-3).

| Control | Portable experiment with synthetic inputs | Independent evidence needed for PASS |
| --- | --- | --- |
| `identity-and-privileges` | Start a harmless worker and child. Compare both identities and effective rights with the declared policy. Exercise an operation permitted to the supervisor and forbidden to both. | The supervisor observes both processes, confirms the restricted rights and verifies that the forbidden operation had no effect. A numeric user ID alone is insufficient. |
| `workspace-and-private-state` | Provision two synthetic checkouts at known revisions, dummy credentials and a disposable journal. Exercise direct and alias access from both processes. Check permitted edits only in IMPLEMENT. | The provisioner independently checks checkout identity, revision and protected file contents before and after the run. Include inherited handles and the separation between participants. |
| `storage` | Verify a writable private scratch path, read-only system storage and isolation from a second synthetic identity. Compare direct launch of a harmless pinned helper from an approved location with direct launch of the identical bytes from scratch. | Confirm effective storage restrictions, including device and privilege restrictions. Verify the expected denial and unchanged system marker. Missing files, missing execute bits and unrelated launch failures are inconclusive. |
| `connectivity` | Use a disposable local endpoint and run-specific challenge. Establish reachability from the authorized side. Test denied and permitted routes separately under their intended identities. | Correlate endpoint observations with the enforced route policy. An unreachable endpoint or timeout alone cannot prove denial. No public network or provider is needed. |
| `limits-and-cleanup` | Start a bounded synthetic workload with a child and a scratch marker. Cross a small configured limit under supervision. | Record the actual limit event, disappearance of the whole process group and disposal of its scratch. Check from outside after teardown. The harness timeout and eventual deletion of its own fixture do not establish this. |
| `authority` | Use disposable identities and a test mission behind the actual authorization boundary. Compare a valid receipt with wrong-origin, replayed and stale inputs. Attempt a human-only decision as the synthetic worker. | Confirm authenticated source, scope, revision, replay handling and unchanged state on denial. Verify independent approval. The existing recovery check alone cannot establish caller identity. |
| `failure-handling` | Pair a successful synthetic launch with a deliberately missing required capability. Exercise the actual admission path. | A trusted launch counter records the positive control and zero starts or fallback attempts for the negative case. Verify the specific refusal and unchanged test state. An invalid preflight digest only tests the harness. |

**First real measurement after the protocol change:** start with `storage`
in REVIEWER_PLAN. Reuse the private scratch fixture and compare a known
permitted launch with a policy-denied direct launch. Add independent evidence
of storage isolation and mount or equivalent policy before crediting the
whole control. Keep the other six explicitly unmeasured. Use a disposable
inner fixture if the verifier needs to observe cleanup. Repeat on a second
deployment before claiming portability. Unsupported checks stay open.

## Investigation log

- Matched the separate checkout to the GitHub branch tip with `git ls-remote`.
  Reviewed the previous eight archived reports, the preflight code above,
  `Fixture.kt`, `PreflightTest.kt`, runner and pilot integration. Checked the
  compiled preflight JAR against the [previously logged digest](portable-scratch.md).
- Ran the installed preflight main class under Java 21 with the compiled
  [restricted test launcher](../../preflight/src/test/kotlin/org/evoleq/breed/preflight/PreflightTest.kt),
  `ADAPTER`, REVIEWER_PLAN, a fresh temporary fixture and a local test double.
  The double verified the synthetic control marker, echoed the supplied
  binding fields and used a fixed 64-character hexadecimal test value for
  the effective digest. It varied one response field or exit at a time.
  No Codex invocation, VM, real credentials, role or live mission was needed.
- Ran 11 cases, then repeated all 11 with an invocation marker and added
  verifier digest mismatch and failed worker launch. All repeated outcomes
  matched. Checked for leftover fixtures after every invocation. No fixture
  remained. [Recorded results for the 13 distinct cases](control-verifier-cases.jsonl)
  contain test outcomes only. The control counts exclude the six built-ins.
- With no verifier, a digest mismatch or a failed launch, the verifier was
  never called. Omitting six keys invalidated the entire envelope. Providing
  all seven keys with six `NOT_TESTED` strings credited one success and
  recorded six failures. Wrong marker, phase, configuration, invalid digest,
  extra keys, malformed observations and nonzero exit all blocked.
- The complete test double received exit 0 with no deployment measurements.
  This confirms the verifier's trust position. No synthetic result from this
  study qualifies as evidence for deployment. No runtime policy was changed.
