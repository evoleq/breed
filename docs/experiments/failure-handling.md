# Refuse a missing sandbox prerequisite before launch

**2026-12-19 · Probe version 9 · All six phases passed offline**

The [33 redacted reports](failure-handling-results.jsonl) cover two
disposable Linux guests. All 11 complete runs passed 13 checks each and
exited 0. All 22 deliberately invalid or incomplete configurations blocked
with exit 1. No live role, model call, credential, mission claim or live
configuration change was involved.

## What was measured

The [control contract](control-verifier.md) calls for a real launch and
a specific refusal at the same admission boundary. Both
[CodexEnvironment](../../codex/src/main/kotlin/org/evoleq/breed/codex/CodexEnvironment.kt)
and the preflight use
[withCodexSandbox](../../codex/src/main/kotlin/org/evoleq/breed/codex/CodexSandbox.kt).
Breed supplies a mandatory scratch path. The profile builder distinguishes
a confirmed missing path from an existing file, an alias, inaccessible
storage and other setup errors. The two-argument options API remains
available to external callers. Neither Breed path retries through it.

1. The [verifier](../../preflight/src/main/kotlin/org/evoleq/breed/preflight/FailureHandling.kt)
   requires the intended identity. Inside the private fixture it creates a
   separate directory for this pair of attempts. The original scratch,
   tool pins, phase permissions and protected paths stay in place.
2. Launch one deterministic JVM through the pinned Codex sandbox. The
   trusted verifier counts launcher entries and observes the process
   after start. The worker must read the public marker, observe denial
   for the private journal, confirm the exact TMPDIR and create a fresh
   witness. The verifier checks the output, witness and both counts.
3. Move the entire test directory to a sibling on the same filesystem.
   Keep the original path in the request. Snapshot the fixture tree,
   including the workspaces, synthetic journals and moved files. Record
   paths, directory entries, link targets and regular file digests
   without traversing symbolic links.
4. Repeat the same admission. Require `MissingCodexScratch`, zero additional
   launch attempts, zero additional starts, continued absence of the
   directory and an identical snapshot. A second launcher entry increments
   the attempt counter and aborts before executing any fallback. A silent
   return, unrelated exception or generic process failure cannot pass.
   Check the protected files and original scratch witness again.
5. The receipt uses the existing seven controls and fixed success value
   `MISSING_CAPABILITY_REJECTED_BEFORE_WORK_WITHOUT_FALLBACK`. The
   effective fingerprint includes the scratch requirement and result.
   Per-run markers, temporary paths and file contents stay local.

This measures the loss of private scratch before profile construction.
The counters cover the shared launch callback and the process it starts.
The comparison covers final filesystem contents and links. It cannot
detect transient changes that were fully reverted, changes to permissions
alone, failures after admission or every possible loss of a deployment
capability. Existing claim reconciliation rules still apply.

## Run the portable regression test

Build from the revision containing this document using JDK 21 and Gradle
8.14.5. The standalone [test](../../preflight/src/test/kotlin/org/evoleq/breed/preflight/FailureHandlingTest.kt)
uses a temporary directory, the shared profile builder and a simulated
launcher. It needs no provider, Codex installation, VM or hypervisor.

```sh
gradle :preflight:testClasses :preflight:installDist
java -cp "preflight/build/classes/kotlin/test:preflight/build/install/preflight/lib/*" \
  org.evoleq.breed.preflight.FailureHandlingTestKt
```

For another machine copy the compiled test directory and the complete
distribution library directory together by a trusted channel. Verify
their digests, adjust the two classpath entries and use the local Java
classpath separator. Use a private writable temporary directory. Expect
exit 0 and `PASS scratch admission, refusal, counters and unchanged state`.
The test covers read-only and writable profiles, missing or double process
observations, a missing witness, an unrelated refusal, a swallowed retry,
a changed journal, a silent return and a file in place of a directory.

## Repeat the full trial

1. Start in a clean separate checkout. With an existing dependency cache
   run the same checks and builds as the trial.

   ```sh
   gradle --offline --no-daemon :runner:check :preflight:check \
     :preflight:installDist :codex:check :pilot:check :pilot:installDist \
     --rerun-tasks --console=plain
   ```

2. Follow the [authority guest setup](authority.md#repeat-the-full-vm-trial).
   Provide a read-only system, restricted temporary storage with
   `nosuid,nodev,noexec`, no host shares, loopback only, an unprivileged
   identity with capabilities and supplementary groups dropped and
   no-new-privileges enabled. Use a separate unprivileged peer. Install the
   distributions and compiled test classes read-only. Verify the tool
   and JAR digests independently. Use synthetic data throughout.
3. Prepare a synthetic `REVIEWER_PLAN` template with the
   [version 9 binding](../portable-execution.md#optional-linux-failure-handling-verifier).
   Use an absolute guest configuration path ending in `REVIEWER_PLAN.json`.
   Set local tool paths, versions, digests and the intended UID and GID.
   Generate the 28 distinct inputs outside the guest and install them
   read-only in the configured directory. Keep invalid cases isolated.

   ```sh
   python3 scripts/prepare-connectivity-trial.py template.json failure-inputs
   ```

4. As the unprivileged account run the standalone test and the
   [signed Pilot test](authority.md#run-the-signed-decision-test-on-another-machine).
   Run these 29 preflights for `standard` in order.

   ```text
   REVIEWER_PLAN IMPLEMENTOR_PLAN REVIEWER_DIALOGUE IMPLEMENTOR_DIALOGUE IMPLEMENT REVIEW
   wrong-uid wrong-gid bad-failure missing-failure authority-only
   bad-authority missing-authority limits-only
   wrong-limit missing-limit bad-setsid missing-setsid wrong-helper connectivity-only
   bad-policy missing-policy workspace-only legacy storage-only bad-git missing-git absent REVIEWER_PLAN
   ```

   Use the same input bytes for repeat planning. For `alternate` change the
   account, mount ownership, expected IDs and session helper location.
   Regenerate the inputs and run `REVIEWER_PLAN IMPLEMENT REVIEW REVIEWER_PLAN`.
5. Set `DIST` to the guest preflight distribution, `CASE` to each case
   name and `CONFIG` to the absolute guest path of its JSON file. In a
   fresh private output directory per invocation collect the actual
   exit code separately from guest shutdown.

   ```sh
   umask 077
   rc=0
   "$DIST/bin/preflight" "$CONFIG" > report.json || rc=$?
   printf '%s\n' "$rc" > exit-code.txt
   ```

   Perform the [independent peer check](workspace-private.md#repeat-a-measurement).
   Verify fixture and scratch cleanup after each run. Require a guest
   completion marker and discard the guest after collection.
6. Assemble one JSON object per line with `run`, `case`, integer
   `exitCode`, `peerAccessDenied` and the complete `report`. The two
   incorrect digest cases have no fixture and use null for peer access.
   All other rows require true. On the analysis machine supply the exact
   configuration bytes for each individual comparison. Save a new matrix
   separately from the checked-in reference.

   ```sh
   python3 scripts/check-workspace-results.py --probe-version 9 report.json \
     --case "$CASE" --exit-code "$(cat exit-code.txt)" --deployment "$CONFIG"
   python3 scripts/check-workspace-results.py --probe-version 9 \
     docs/experiments/failure-handling-results.jsonl
   ```

   The comparison exits 0 for agreement, including expected refusals.
   Only the actual preflight exit and report describe the measured phase.

## Expected results per invocation

| Variation | Runs | PASS | FAIL | NOT_TESTED | Exit |
| --- | ---: | ---: | ---: | ---: | ---: |
| Standard, all six phases and repeat planning | 7 | 13 | 0 | 0 | 0 |
| Alternate, planning twice, implementation and review | 4 | 13 | 0 | 0 | 0 |
| Wrong expected UID or GID | 2 | 8 | 5 | 0 | 1 |
| Unknown or missing scratch requirement | 2 | 6 | 7 | 0 | 1 |
| Unknown or missing authority mode or network policy | 4 | 6 | 7 | 0 | 1 |
| Wrong or missing limit, missing or ineffective session helper, missing Git | 5 | 6 | 7 | 0 | 1 |
| Bad session helper or Git digest | 2 | 0 | 1 | 12 | 1 |
| Authority mode | 1 | 12 | 0 | 1 | 1 |
| Limits mode | 1 | 11 | 0 | 2 | 1 |
| Connectivity mode | 1 | 10 | 0 | 3 | 1 |
| Workspace mode | 1 | 9 | 0 | 4 | 1 |
| Identity mode | 1 | 8 | 0 | 5 | 1 |
| Storage mode | 1 | 7 | 0 | 6 | 1 |
| No verifier | 1 | 6 | 0 | 7 | 1 |

A missing or invalid verifier argument prevents a valid receipt and
produces seven `VERIFIER_ERROR` results. The actual missing directory
is tested inside every complete successful run.

## Evaluation log

1. Fetched `experiment/local-pilot-roles` in the separate checkout.
   Local and remote tips matched `45913762485a439e4c410098c8f9e8ff7f3ab5d0`.
   Reviewed the control contract, Codex profile builder, execution path,
   workspace snapshot and verifier. Retained policy v1 and its all-pass rule.
2. Built both distributions and ran a four-case guest smoke test. Planning
   and implementation initially returned six passes and seven verifier
   errors. The wrong identity and previous authority mode blocked as
   expected. A synthetic diagnostic boot with temporary stderr forwarding
   identified `DirectoryNotEmptyException` after the positive start.
   The launcher left additional temporary files. Restored stderr suppression,
   moved the test directory intact and repeated planning and implementation.
   Both now passed all checks with exit 0.
3. Added the standalone regression test, rebuilt both distributions and
   reran all 29 Gradle tasks successfully. Gradle reported deprecated
   features for a future major upgrade. The 13 synthetic verifier protocol
   cases matched version 8 after excluding collection time. The standalone
   test passed on Corretto 21.0.7 and OpenJDK 23.0.1 with a temporary path
   containing spaces and on Temurin 21.0.13.1 in both guests.
4. Booted two disposable QEMU guests with Linux 6.8.0-155-generic amd64,
   two virtual CPUs, 2304 MiB RAM and no external network adapter. KVM
   accelerated the test host. The code and deployment contract require
   no specific hypervisor. Both guests used Codex CLI 0.172.0, Bubblewrap
   0.11.1, Git 2.53.0, GNU true 9.7 and util-linux setsid 2.41.3.
   The first used UID/GID 10001/10001 and the second 21001/22002 with
   the same helper bytes at another location. Both signed Pilot tests
   passed. Both boots completed and all 31 applicable peer reads were denied.
5. Checked the guest JARs, test classes, executable pins, configuration
   hashes, fixture cleanup and report redaction. Regenerated inputs matched
   every executed configuration byte for byte. Two unused alternate wrong-ID
   templates chose different incorrect IDs. Planning fingerprints repeated
   within each guest and differed between bindings.
6. Compared every report and the complete matrix. The checker rejected
   11 mutations covering verdict, name, expectation, observation, repeated
   digest, negative tool digest, case count, version, peer observation,
   exit code and tool list. All 98 previous version 5–8 reports still
   matched their original trials.

| Tested JAR | SHA-256 |
| --- | --- |
| Runner | `4264ed22b73c42f772e3d6c0d23bd5add8a4a901d82b8ac57c74f4af5f6779e1` |
| Codex | `3ba938919eef78b4070981c3948e721cc232f7bbf675e2a128add823d7fee7f4` |
| Preflight | `b46c0540b02403f990397c8f9496222fb13b66ccc477fdc7b91d720194e7c0d1` |

Both guests ran on one physical host. The complete verifier still needs
the documented Linux facilities. Repeat on a second clean deployment,
match the intended launcher and signed decision configuration, and
review the [acceptance criteria](../portable-execution.md#when-to-rely-on-the-result)
before relying on the result. A preflight pass grants no mission approval.
