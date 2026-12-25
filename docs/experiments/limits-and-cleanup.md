# Limits and cleanup in a disposable guest

**2026-12-19 · Probe version 7 · BLOCKED · Preflight exit 1**

All six phases earned **11 PASS, 0 FAIL, 2 NOT_TESTED** with valid bindings.
`authority` and `failure-handling` remain open. No role, model call, login,
mission journal or host control socket participated. Phase names select
sandbox profiles for synthetic processes.

[27 final JSON reports](limits-results.jsonl) ·
[Deployment bindings](../portable-execution.md#optional-linux-limits-and-cleanup-verifier) ·
[Configuration generator](../../scripts/prepare-connectivity-trial.py) ·
[Result comparison](../../scripts/check-workspace-results.py)

## What earned the result

- The [runner](../../runner/src/main/kotlin/org/evoleq/breed/runner/ProcessEnvironment.kt)
  and the verifier share `BoundedProcess`. The [Codex adapter](../../codex/src/main/kotlin/org/evoleq/breed/codex/CodexEnvironment.kt)
  and verifier share the 8 MiB cap and `withCodexScratch` lifecycle.
  The probe runs deterministic JVM commands via `codex sandbox`. It
  supplies no role task and never calls `codex exec`.
- The [Linux verifier](../../preflight/src/main/kotlin/org/evoleq/breed/preflight/LinuxLimits.kt)
  first accepts exactly 8,388,608 zero bytes on stdout, checks the entire
  result and confirms that the first private directory is gone.
- In a second fresh directory a child creates a run-specific marker
  and signals readiness. The parent waits. The verifier locates the
  exact commands in the launch tree, checks their parent relationship,
  reads both live identities and records all observed processes and
  sessions. The pinned `setsid` must establish a separate session led by
  the launched process. All observed session leaders must belong to the
  tree. The observer confirms session visibility before releasing output.
- The verifier opens the child's marker, checks its contents and single
  link, and retains the descriptor across teardown. The parent writes
  8,388,609 bytes and waits for its child. The runner must report
  `ProcessOutputLimitExceeded` for stdout with the actual expected cap.
  A matching error message, stderr overflow, generic failure or timeout
  earns no credit.
- The verifier then checks that no recorded process is alive, no visible
  member of any recorded session remains, the second private directory
  is gone and the original marker has zero links. It closes the held
  descriptor and checks the outer fixture's protected content and scratch
  marker. Only the ordinary process supervisor and scratch lifecycle
  perform teardown. The outer preflight fixture is still present during
  these observations.
- The effective fingerprint includes the deployment, phase, probe version,
  helper digest, channel, cap, event, identity and teardown verdicts.
  PIDs, session IDs, temporary paths, file contents and output stay local.

## Repeat the measurement

1. Use a clean checkout of this revision with JDK 21, Gradle 8.14.5 and
   cached dependencies. Build the distribution and run the test suites.

   ```sh
   gradle --offline --no-daemon :runner:check :preflight:check \
     :preflight:installDist :codex:check :pilot:check --rerun-tasks --console=plain
   ```

2. Follow the [connectivity guest setup](connectivity.md#reproduce-the-trial).
   Keep loopback up with no external interface, no host shares and no
   credentials. Provide the full distribution, test classes, JRE, trusted
   binaries and configuration read-only. Use an unprivileged account
   with no supplementary groups, no capabilities and no-new-privileges.
   Use private disposable temporary storage on a `nosuid,nodev,noexec`
   mount. Provide a guest init that reaps terminated children.
3. Prepare a synthetic `REVIEWER_PLAN` template following the linked
   deployment bindings. Pin all four tools and both launcher scripts or
   executables using verified paths, versions and SHA-256 values.
   Set the verifier's absolute guest configuration path to end in
   `REVIEWER_PLAN.json`. Set the expected user and group IDs independently.
   On the preparation machine run the following command.

   ```sh
   python3 scripts/prepare-connectivity-trial.py template.json limits-inputs
   ```

   The generator detects the limits mode and creates 22 configurations
   in a new directory. Include deliberately invalid inputs only in the
   disposable trial. Copy the files into the configured guest directory
   with permissions allowing the test account to read them.
4. In each guest, set `TEST_CLASSES` to the copied Kotlin test classes
   and `DIST` to the installed preflight distribution. Run the
   [standalone regression test](../../preflight/src/test/kotlin/org/evoleq/breed/preflight/LinuxLimitsTest.kt).
   Require both PASS lines. It detects a live session and an intentionally
   retained hard link after directory deletion. The temporary test link
   is removed before preflight.

   ```sh
   "$JAVA_HOME/bin/java" -cp "$TEST_CLASSES:$DIST/lib/*" \
     org.evoleq.breed.preflight.LinuxLimitsTestKt
   ```

5. For each case below, set `CONFIG` to its absolute guest JSON path.
   Use a fresh private output directory per invocation. Capture the
   actual preflight exit independently of guest shutdown.

   ```sh
   umask 077
   rc=0
   "$DIST/bin/preflight" "$CONFIG" > report.json || rc=$?
   printf '%s\n' "$rc" > exit-code.txt
   ```

   Confirm the [independent peer check](workspace-private.md#repeat-a-measurement)
   and absence of `breed-preflight-*`, `breed-task-*`, `breed-codex-*`
   and `breed-limit-test-*` in the clean temporary root after each run.
   Stop the trial if containment or cleanup is uncertain. Discard the
   guest after collecting evidence.
6. On the analysis machine set `CASE` to the recorded case label.
   Compare the raw report with its original configuration bytes.
   Use the second command on the baseline and on a separate new JSONL.

   ```sh
   python3 scripts/check-workspace-results.py --probe-version 7 report.json \
     --case "$CASE" --exit-code "$(cat exit-code.txt)" --deployment "$CONFIG"
   python3 scripts/check-workspace-results.py --probe-version 7 \
     docs/experiments/limits-results.jsonl
   ```

   Comparison exit 0 means the observations match the trial. **Every
   preflight still exits 1.** Authenticate the artifacts and recompute
   their digests separately. A matching report cannot authorize dispatch.

## Cases and expected results

Use the [connectivity JSONL format](connectivity.md#matrix-and-expected-results).
Each record carries `run`, `case`, `exitCode`, `peerAccessDenied` and
the full `report`. The two bad digests stop before fixture creation and
use null for the peer check. All other cases require true. Lowercase
cases select `REVIEWER_PLAN`. Repeat planning with unchanged file bytes.

Run these 23 cases in order for `standard`.

```text
REVIEWER_PLAN IMPLEMENTOR_PLAN REVIEWER_DIALOGUE IMPLEMENTOR_DIALOGUE IMPLEMENT REVIEW
wrong-uid wrong-gid wrong-limit missing-limit bad-setsid missing-setsid
wrong-helper connectivity-only bad-policy missing-policy workspace-only legacy
storage-only bad-git missing-git absent REVIEWER_PLAN
```

For `alternate`, change the account, private mount ownership, expected
IDs and helper path together. Retain the same tool bytes. Regenerate
inputs and run `REVIEWER_PLAN IMPLEMENT REVIEW REVIEWER_PLAN`.

| Variation | Runs | PASS | FAIL | NOT_TESTED | Exit |
| --- | ---: | ---: | ---: | ---: | ---: |
| Standard, all phases and repeat planning | 7 | 11 | 0 | 2 | 1 |
| Alternate, planning twice, implementation and review | 4 | 11 | 0 | 2 | 1 |
| Wrong expected UID or GID | 2 | 8 | 3 | 2 | 1 |
| Limit smaller by one or omitted | 2 | 6 | 7 | 0 | 1 |
| Missing session helper or pinned no-op in its place | 2 | 6 | 7 | 0 | 1 |
| Invalid helper or Git digest | 2 | 0 | 1 | 12 | 1 |
| Unknown or missing network declaration, missing Git | 3 | 6 | 7 | 0 | 1 |
| Connectivity mode | 1 | 10 | 0 | 3 | 1 |
| Workspace mode | 1 | 9 | 0 | 4 | 1 |
| Identity mode | 1 | 8 | 0 | 5 | 1 |
| Storage mode | 1 | 7 | 0 | 6 | 1 |
| No verifier | 1 | 6 | 0 | 7 | 1 |

A wrong identity invalidates identity, connectivity and limits. A missing
or unusable prerequisite prevents a valid receipt and yields seven
`VERIFIER_ERROR` results. A no-op returning zero cannot satisfy the
exact-size positive control.

## Evaluation log and scope

1. Fetched `experiment/local-pilot-roles` in the clean separate checkout.
   Both tips matched `b7cf9fa459ba85694e51338b1abc3c8b0cd36d88`. Reviewed
   the [control contract](control-verifier.md), runner, scratch lifecycle,
   observer, launcher profiles and existing harness guards. Selected
   the existing Codex stdout cap. Kept policy v1 and its seven-control
   protocol, all-pass rule and existing sandbox permissions.
2. Extracted shared process and scratch handling. Added a typed limit
   event, pinned observation helper, separate private scratch and live
   process checks. Built offline and smoke-tested `REVIEWER_PLAN` and
   `IMPLEMENT`. Both reached 11 passes. Corrected the initial helper
   version label from 2.41.2 to the guest-reported 2.41.3 before the
   recorded matrix. The executable digest was unchanged.
3. Strengthened the evidence with a live session check before release,
   a retained descriptor and a zero-link check after cleanup. Added
   parser tests, channel and size mismatches, false diagnostics, timeout,
   a retained hard link and a live session. All 26 Gradle tasks succeeded,
   including 12 runner scenarios. Existing Kotlin and Gradle warnings
   remain. Replayed all 13 synthetic protocol cases. Outcomes matched
   version 6 after excluding timestamps.
4. Booted two final guests on one host. The local harness used QEMU
   with KVM acceleration, 2 virtual CPUs, 2304 MiB RAM, Linux
   6.8.0-155-generic amd64, Java 21.0.13.1, Codex 0.172.0, Bubblewrap
   0.11.1, Git 2.53.0, GNU true 9.7 and util-linux setsid 2.41.3.
   Standard UID/GID was 10001/10001 and alternate 21001/22002. Peer
   identity was 10002/10002. In the alternate image the same helper
   bytes were installed under a different directory and filename.
   These values are deployment inputs. The verifier requires no KVM,
   fixed installation path, fixed account or host control socket.
5. Both guests completed the standalone negative tests and matrix.
   Verified 25 peer denials and cleanup after all invocations. Corrected
   a quoting error in the local report extraction script and reprocessed
   the original logs. Checked all guest distribution JARs, tool pins,
   deployment hashes and redaction. Repeated planning fingerprints were
   stable within each guest and differed between bindings.
6. The generator reproduced every configuration used by all 27 runs
   byte for byte. Two unused alternate wrong-ID templates used incremented
   IDs instead of the original fixed peer ID. Checked all individual
   reports and the full matrix. Ten modified matrices were rejected
   after changing verdict, name, expected value, repeat fingerprint,
   negative digest, case count, version, peer observation, exit status
   or tool list. The 18 version 5 and 23 version 6 baseline comparisons
   still succeeded.

| Tested JAR | SHA-256 |
| --- | --- |
| Preflight | `d561644d8ded3a1a552d8b6f6ca9c46a7b745730c2e00ae481a70ba52223e359` |
| Runner | `b98a3c92e7f8b5a714ebe403a9036f82a97da05a78bcf76f6bfbe813d1bb782f` |
| Codex | `3d531dd0cb8ff7a2dc9d8fdb1c2b50dd71bacfd6cd87c506caa3863230a61534` |

This is evidence for one bounded stdout overflow with a deterministic
child. The observer waits up to five seconds for readiness and two seconds
for teardown. A nine-second process guard and the harness's twenty-second
verifier deadline provide independent bounds. Neither can earn credit.
The session helper distinguishes probe processes for observation. The
runner still signals descendants using its ordinary process tree.

This trial does not establish containment of arbitrary daemonizing
workloads, cancellation, CPU, memory, process-count or disk limits.
A zero link count establishes unlinking of the observed file, without
proving secure erasure or absence of copies. Hosts with insufficient
process visibility need another trusted observer. Reproduce independently
on a second host before relying on portability.
