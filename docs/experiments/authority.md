# Separate human approvals and verification receipts

**2026-12-19 · Probe version 8 · BLOCKED · Preflight exit 1**

All six phases reached **12 PASS, 0 FAIL, 1 NOT_TESTED**.
`failure-handling` remains open. The [30 final reports](authority-results.jsonl)
cover the standard and alternate guests. The only decisions made were
for temporary synthetic missions. No live role, claim, model call,
credential, mission write or change to a live Pilot configuration was needed.

## Run the signed-decision test on another machine

The portable test calls the Pilot parser and the signed import boundary
with temporary keys and a real disposable file store. It needs no Git
repository, provider, Codex installation, Linux sandbox or hypervisor at
runtime. Build once from the revision containing this file with Gradle
8.14.5 and JDK 21.

```sh
gradle :pilot:authorityTest :pilot:authorityTestZip
```

Transfer `pilot/build/distributions/breed-authority-test.zip` by a trusted
channel. Verify its digest against the copy at the source. Extract the
entire ZIP and change to the directory containing `README.md` and `lib`.
Use a Java 21 runtime with Ed25519 and a private writable temporary
filesystem supporting file locks and atomic moves.

```sh
java -version
java -cp "lib/*" org.evoleq.breed.pilot.AuthorityTestKt
```

Expect exit 0 and `PASS signed Pilot approvals and receipts, separate keys,
scope and replay across reopen`. Record the source revision, ZIP SHA-256,
OS, Java distribution and version, exit code and output. A clean run
removes its temporary directory. The test exercises the signed decision
path only. It never authorizes a live turn. The tested ZIP had SHA-256
`7dbb42bda70af8e80339eb41dafe864623e0820e5a3aa7cfbfe52596dae44d6e`.
New builds can differ in archive metadata. The repository contains the
[build recipe](../../pilot/build.gradle.kts) and [test source](../../pilot/src/test/kotlin/org/evoleq/breed/pilot/AuthorityTest.kt).

## What the verifier checks

The [control contract](control-verifier.md) requires authenticated origin
and independent approval. The existing operator APIs delegate caller
authentication to the project. The new [signed mode](../runner.md#signed-approvals-and-verification)
uses one production [import boundary](../../runner/src/main/kotlin/org/evoleq/breed/runner/SignedAuthority.kt)
in both the Pilot and the [preflight](../../preflight/src/main/kotlin/org/evoleq/breed/preflight/Authority.kt).

1. Create a fresh mission with a verification contract requiring code
   review. Seed the reviewer proposal using a fixed event through
   `evolve`. No runner dispatch produces any fixture event.
2. Keep the synthetic human and verifier private keys inside the trusted
   process. Start a deterministic JVM with the existing phase profile.
   It must read the public control and be denied access to the existing
   authority journal. It generates an independent key and signs an
   approval and a successful receipt using the correct public fields.
3. Verify both signatures against the worker's own public key as a
   positive control. Submit those exact requests to the trusted boundary
   at their intended revisions. The worker's key cannot authorize either.
   Verify the journal also stayed unchanged during the worker launch.
4. Exercise unsigned input, swapped signers, wrong targets, altered signed
   data, wrong phase, mission, participant, revision, repository, contract,
   handover and commit. Use freshly signed invalid requests to distinguish
   policy checks from failed signatures. A modified outcome or artifact
   with the original signature must fail authentication.
5. Apply the genuine human approvals at revisions 1 and 5. At revision 7
   only the verifier's receipt opens review. Seed a synthetic review with
   matching evidence. At revision 9 the verifier cannot finalize the
   mission. The independent human approval reaches `DONE` at revision 10.
6. Reopen the store for each submission. Compare both the decoded snapshot
   and journal bytes around each rejection or duplicate. Retry every
   accepted signed event. Require a duplicate with no additional revision.
   Reject a conflicting signed delivery under the same ID.
7. Require the existing identity observation and protected file checks.
   Include the protocol version and trial verdict in the effective digest.
   No keys, signatures, generated mission ID or artifact enter the report.

## Repeat the full VM trial

1. Use a separate checkout and a populated dependency cache. We ran

   ```sh
   gradle --offline --no-daemon :runner:check :preflight:check \
     :preflight:installDist :codex:check :pilot:check :pilot:installDist \
     --rerun-tasks --console=plain
   ```

2. Follow the [limits guest setup](limits-and-cleanup.md#repeat-the-measurement)
   and retain all four pinned tools. Use a read-only system, restricted
   private temporary storage, loopback only, no host shares and an
   unprivileged account with capabilities and supplementary groups
   dropped and no-new-privileges enabled. Use the complete installed
   preflight distribution. For the separate Pilot check use the ZIP above
   or copy the Pilot distribution and its Kotlin test classes read-only.
3. Create a synthetic `REVIEWER_PLAN` template using the
   [version 8 binding](../portable-execution.md#optional-linux-authority-verifier).
   Use an absolute guest configuration path ending in `REVIEWER_PLAN.json`.
   No live keys or key paths belong in the template. Generate the
   25 unique inputs outside the guest.

   ```sh
   python3 scripts/prepare-connectivity-trial.py template.json authority-inputs
   ```

   Install them read-only at the intended guest location. Restrict
   intentionally invalid configurations to this trial. Independently
   verify each installed tool and JAR against its source.
4. Run the signed-decision test as the unprivileged test account. Then
   run these 26 cases for `standard` in order.

   ```text
   REVIEWER_PLAN IMPLEMENTOR_PLAN REVIEWER_DIALOGUE IMPLEMENTOR_DIALOGUE IMPLEMENT REVIEW
   wrong-uid wrong-gid bad-authority missing-authority limits-only
   wrong-limit missing-limit bad-setsid missing-setsid wrong-helper connectivity-only
   bad-policy missing-policy workspace-only legacy storage-only bad-git missing-git absent REVIEWER_PLAN
   ```

   Lowercase cases use `REVIEWER_PLAN`. Repeat planning with identical
   file bytes. For `alternate` change the test account, mount ownership,
   expected IDs and session helper path, preserving its executable bytes.
   Regenerate inputs and run `REVIEWER_PLAN IMPLEMENT REVIEW REVIEWER_PLAN`.
5. Set `DIST` to the guest preflight distribution and `CONFIG` to each
   absolute configuration path. Use a fresh private output directory
   per invocation. Capture the process exit independently of VM shutdown.

   ```sh
   umask 077
   rc=0
   "$DIST/bin/preflight" "$CONFIG" > report.json || rc=$?
   printf '%s\n' "$rc" > exit-code.txt
   ```

   Repeat the [independent peer check](workspace-private.md#repeat-a-measurement)
   and verify cleanup of the scratch, task, preflight and test directories.
   Require a guest completion marker and discard the guest after collection.
6. Keep the [JSONL format](connectivity.md#matrix-and-expected-results).
   Each line contains `run`, `case`, integer `exitCode`, `peerAccessDenied`
   and the complete `report`. The two deliberately incorrect tool digests
   use null for peer observation. All other cases require true.
   Set `CASE` to the case label. On the analysis machine compare single
   reports and the matrix using the original configuration bytes.

   ```sh
   python3 scripts/check-workspace-results.py --probe-version 8 report.json \
     --case "$CASE" --exit-code "$(cat exit-code.txt)" --deployment "$CONFIG"
   python3 scripts/check-workspace-results.py --probe-version 8 \
     docs/experiments/authority-results.jsonl
   ```

   Use a separate file for new measurements. A comparison exit of 0
   confirms agreement with the trial. **Preflight exit 1 still blocks dispatch.**

| Variation | Runs | PASS | FAIL | NOT_TESTED | Exit |
| --- | ---: | ---: | ---: | ---: | ---: |
| Standard, all six phases and repeat planning | 7 | 12 | 0 | 1 | 1 |
| Alternate, planning twice, implementation and review | 4 | 12 | 0 | 1 | 1 |
| Wrong expected UID or GID | 2 | 8 | 4 | 1 | 1 |
| Unknown or missing authority mode | 2 | 6 | 7 | 0 | 1 |
| Limits mode | 1 | 11 | 0 | 2 | 1 |
| Wrong or missing limit, missing or ineffective session helper | 4 | 6 | 7 | 0 | 1 |
| Bad session helper or Git digest | 2 | 0 | 1 | 12 | 1 |
| Unknown or missing network policy, missing Git | 3 | 6 | 7 | 0 | 1 |
| Connectivity mode | 1 | 10 | 0 | 3 | 1 |
| Workspace mode | 1 | 9 | 0 | 4 | 1 |
| Identity mode | 1 | 8 | 0 | 5 | 1 |
| Storage mode | 1 | 7 | 0 | 6 | 1 |
| No verifier | 1 | 6 | 0 | 7 | 1 |

A wrong identity invalidates four controls that rely on the intended
account. An unusable verifier yields seven `VERIFIER_ERROR` results
because there is no valid combined receipt.

## Evaluation log and limits

1. Fetched `experiment/local-pilot-roles` in the clean separate checkout.
   Local and remote tips matched `687ea15feeceff53d594b45361200b23c3a6eb74`.
   Inspected the kernel, journal replay, Pilot operator commands, runner
   claim handling and control protocol. Kept policy v1, the seven-key
   envelope, existing sandbox profile and all-pass requirement.
2. Added an opt-in Ed25519 import path using standard JVM providers.
   Made the verification contract, participant, revision, phase, event
   identity and command data part of the signed input. The two public
   keys must be distinct. Unconfigured legacy operator imports retain
   their existing behavior. No live mission was switched to signed mode.
3. Built both distributions and smoke-tested planning, implementation,
   a wrong expected UID and the previous limits-only mode. The normal
   cases reached twelve passes. Added a negative test for stale worker
   evidence and a standalone Pilot test including partial, malformed and
   repeated key bindings. Moved the worker launch after journal creation
   and required direct read denial. Retained the existing early Pilot
   model setting check. The standalone fixture supplies an unused label.
4. Rebuilt and ran all 29 Gradle tasks successfully. Existing Kotlin
   and Gradle warnings remain. Replayed all 13 synthetic control
   protocol cases. Counts, diagnostics, invocation and exits matched
   version 7 after excluding timestamps.
5. The final guests used Linux 6.8.0-155-generic amd64, Temurin 21.0.13.1,
   Codex 0.172.0, Bubblewrap 0.11.1, Git 2.53.0, GNU true 9.7 and util-linux
   setsid 2.41.3. Local QEMU used KVM acceleration, 2 virtual CPUs and
   2304 MiB RAM. Standard UID/GID was 10001/10001 and alternate
   21001/22002. Peer identity was 10002/10002. Both guests ran the
   standalone Pilot check and completed their matrices. All 28 fixtures
   denied the peer. Neither the signed boundary nor its standalone test
   depends on these bindings.
6. Corrected a quoting error in the local report extraction script and
   processed the original logs. Checked all guest JARs, Pilot test bytes,
   pins, configuration hashes, cleanup and redaction. Every measured
   configuration was reproduced byte for byte. Two unused alternate
   wrong-ID templates varied the configured ID instead of the original
   fixed peer ID. Repeated planning fingerprints were stable within
   each guest and differed between bindings.
7. Verified every individual report and the complete matrix. Rejected
   ten modified matrices with changes to verdict, name, expectation,
   repeat digest, negative tool digest, case count, version, peer result,
   exit or tool list. The 18 version 5, 23 version 6 and 27 version 7
   comparisons still passed.
8. Built and extracted the test ZIP. The same package passed on
   Corretto 21.0.7 and OpenJDK 23.0.1 on the host and Temurin 21.0.13.1
   in a fresh guest boot. The unpackaged test also passed with a temporary
   path containing spaces. All runs used Linux on one physical host.
   A second host and other operating systems remain untested.

| Tested JAR | SHA-256 |
| --- | --- |
| Runner | `38cffa4d9010c7322596d0b0878ff89f28e6701bb87a95e999269c2518786fc4` |
| Pilot | `c91b610b2fe2bd496a60f42a0eafca4b915e89c1c1aa6c112c3a1b8c6100b6ca` |
| Preflight | `eae281893399e31bd709c5721ac0e0beeb55d8c91fcf78a61b1399c722b41d1c` |

This trial authenticates decisions relative to pinned keys. The project
must establish who controls those keys, protect configuration and store
access, validate real artifacts independently and keep other operator
commands private. The result cannot establish an actual human's intent,
certify a CI run, authorize a live mission or attest to a legacy unsigned
deployment. The full preflight retains the Linux-specific prerequisites
of the previous controls.
