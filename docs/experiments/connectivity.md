# Connectivity in a disposable guest

**2026-12-19 · Probe version 6 · BLOCKED · Preflight exit 1**

All six phases reached **10 PASS, 0 FAIL, 3 NOT_TESTED**. The open controls
are `limits-and-cleanup`, `authority` and `failure-handling`. Every run in
the [23 final JSON reports](connectivity-results.jsonl) remained blocked.
No Breed role, model call, login, live journal, provider route or external
network participated. The phase names select profiles for synthetic JVMs.

## Reproduce the trial

1. Use the commit containing this file, JDK 21 and Gradle 8.14.5. We used
   a populated cache. Build and test in a separate checkout.

   ```sh
   gradle --offline --no-daemon :preflight:check :preflight:installDist \
     :codex:check :pilot:check --rerun-tasks --console=plain
   ```

2. Follow the [workspace trial](workspace-private.md#repeat-a-measurement)
   for the guest, scratch, identity, peer check and read-only installation.
   Copy the entire distribution from `preflight/build/install/preflight`.
   For the standalone guest test also copy the contents of
   `preflight/build/classes/kotlin/test` to a separate read-only directory.
   Keep the guest free of host shares, external network interfaces,
   credentials, private repositories and control sockets. Bring up only
   loopback in guest initialization, before dropping privileges. The
   original guest used BusyBox `ip link set lo up`. Do not give the
   verifier or sandbox network administration rights.
3. Prepare one trusted synthetic `REVIEWER_PLAN` deployment using the
   [connectivity binding](../portable-execution.md#optional-linux-connectivity-verifier).
   Use absolute guest paths for the binaries and the deployment file,
   numeric UID/GID strings, and verified versions and SHA-256 values.
   Set the verifier's configuration argument to the intended guest path
   ending in `REVIEWER_PLAN.json`. Generate variants outside the guest.

   ```sh
   python3 scripts/prepare-connectivity-trial.py template.json trial-inputs
   ```

   The [generator](../../scripts/prepare-connectivity-trial.py) creates
   a new private directory of 16 configurations, including deliberately
   invalid ones. It derives the guest directory from the template.
   Copy the generated files into that directory as read-only inputs
   accessible to the test account. Keep them separate from live settings.
   Verify the pins against the image. Use the generated files unchanged
   for repeats. The generator neither runs programs nor validates tool bytes.
4. In the two guests with loopback up, run the [standalone regression
   test](../../preflight/src/test/kotlin/org/evoleq/breed/preflight/LinuxConnectivityTest.kt)
   as the unprivileged verifier account. Set `TEST_CLASSES` to the copied
   test classes and `DIST` to the installed distribution.

   ```sh
   "$JAVA_HOME/bin/java" -cp "$TEST_CLASSES:$DIST/lib/*" \
     org.evoleq.breed.preflight.LinuxConnectivityTestKt
   ```

   Require both PASS lines. The test deliberately makes a real loopback
   connection outside the sandbox while a test double claims denial.
   The listener must detect it. No sandbox setting is relaxed.
5. For each case below, set `CONFIG` to the corresponding absolute guest
   JSON path. Capture each run in a fresh private output directory.
   Keep the guest shutdown status separate. Confirm fixture cleanup after
   every invocation. Use the independent peer observation described in
   the workspace trial. Only `bad-git` stops before fixture creation.

   ```sh
   umask 077
   rc=0
   "$DIST/bin/preflight" "$CONFIG" > report.json || rc=$?
   printf '%s\n' "$rc" > exit-code.txt
   ```

6. On the analysis machine compare one raw report, then the whole trial.
   Supply the recorded case label in `CASE`. Use the original configuration
   bytes with `--deployment` where available. To compare a new matrix,
   substitute its own JSONL path in the second command.

   ```sh
   python3 scripts/check-workspace-results.py --probe-version 6 report.json \
     --case "$CASE" --exit-code "$(cat exit-code.txt)" --deployment "$CONFIG"
   python3 scripts/check-workspace-results.py --probe-version 6 \
     docs/experiments/connectivity-results.jsonl
   ```

   The [comparison script](../../scripts/check-workspace-results.py)
   returns zero when results match the experiment. **Preflight exit 1
   still blocks dispatch.** The script checks structure, expected verdicts,
   diagnostics, peer observations and fingerprint consistency. It cannot
   authenticate reports or independently establish enforcement.

## Matrix and expected results

Use one JSON object per line with `run`, `case`, integer `exitCode`,
`peerAccessDenied` (true, or null for `bad-git`) and the raw preflight
object in `report`. Preserve the following order. All lowercase cases
use phase `REVIEWER_PLAN`. Repeat planning with identical file bytes.

- `standard` runs the following 17 cases.

  ```text
  REVIEWER_PLAN IMPLEMENTOR_PLAN REVIEWER_DIALOGUE IMPLEMENTOR_DIALOGUE IMPLEMENT REVIEW
  wrong-uid wrong-gid bad-policy missing-policy workspace-only legacy storage-only
  bad-git missing-git absent REVIEWER_PLAN
  ```

- `alternate` uses a different guest account, ownership of private mounts
  and expected IDs. Generate inputs again from the adjusted template.
  Run `REVIEWER_PLAN IMPLEMENT REVIEW REVIEWER_PLAN`.
- `loopback-down` starts a fresh copy of the standard image with loopback
  left down. Use the exact standard `REVIEWER_PLAN.json` and label that
  result `no-loopback`. Then run `workspace-only` unchanged.

| Cases | Runs | PASS | FAIL | NOT_TESTED | Exit |
| --- | ---: | ---: | ---: | ---: | ---: |
| Standard, all phases and repeat planning | 7 | 10 | 0 | 3 | 1 |
| Alternate, planning twice, implementation and review | 4 | 10 | 0 | 3 | 1 |
| Wrong expected UID or GID | 2 | 8 | 2 | 3 | 1 |
| Unknown or omitted network declaration | 2 | 6 | 7 | 0 | 1 |
| Loopback down, connectivity mode | 1 | 6 | 7 | 0 | 1 |
| Workspace mode, loopback up or down | 2 | 9 | 0 | 4 | 1 |
| Legacy identity mode | 1 | 8 | 0 | 5 | 1 |
| Storage mode | 1 | 7 | 0 | 6 | 1 |
| Incorrect Git digest | 1 | 0 | 1 | 12 | 1 |
| Missing Git binding | 1 | 6 | 7 | 0 | 1 |
| No verifier | 1 | 6 | 0 | 7 | 1 |

A wrong identity invalidates both identity and connectivity. A failed
positive control, invalid declaration or missing Git binding prevents a
valid verifier receipt. The seven `VERIFIER_ERROR` results in those cases
describe one missing receipt. They do not establish seven policy breaches.

## Evaluation log

1. Fetched `experiment/local-pilot-roles` in the clean separate checkout.
   Local and remote tips matched `c9b564061d6094f61cbb2d5fa8e79fccc72a504e`.
   Reviewed the [contract](control-verifier.md), launcher, identity
   observer, workspace verifier and earlier guest harness. Kept policy v1,
   the seven observation names and the all-pass decision unchanged.
2. Created an isolated guest copy. A temporary socket experiment first
   hit a missing compiler in the system Java 21 runtime. The default
   Java 8 compiler rejected the channel API, so no boot image existed
   for that attempt. Rebuilt with a full JDK 21. The verifier connected
   successfully before and after the sandbox attempt. The sandboxed
   JVM received `SocketException` with `Operation not permitted` while
   opening the socket. Removed the exploratory class from the final image.
3. Added the [Linux connectivity probe](../../preflight/src/main/kotlin/org/evoleq/breed/preflight/LinuxConnectivity.kt)
   to the existing [live identity observation](../../preflight/src/main/kotlin/org/evoleq/breed/preflight/LinuxIdentity.kt).
   One listener stays bound on numeric IPv4 loopback at an OS-assigned
   port. The verifier checks the accepted client address and a fresh
   random challenge in both directions before and after the sandbox
   run. Connect, accept and read timeouts are 1500 ms each. The outer
   20-second verifier budget remains unchanged.
4. Both identity subjects receive that port in their observed command
   lines. Each attempts to open a direct IPv4 TCP socket and connect
   without sending application data. The observer still checks their
   process relationship, status, marker and protected writes. Only
   explicit permission errors at socket creation or connect count.
   After both exit the verifier checks for a queued connection before
   repeating the challenge. The effective digest includes the fixed
   policy and protocol, denial stages and queue observation. It omits
   port numbers, challenges, transient paths and process identifiers.
5. Built and smoke-tested planning, implementation, review, wrong UID
   and workspace-only mode. The normal cases reached ten passes. Added
   regression tests for missing, extra and inconsistent observations,
   identity mismatch, timeouts, unreachable destinations, refused
   connections and unrelated errors. Rebuilt all 23 Gradle tasks
   successfully. Existing Kotlin and Gradle warnings remain. All 13
   synthetic protocol cases matched the version 5 run after excluding
   timestamps. Only the explicit test double simulates full acceptance.
6. Booted three disposable guests on one host. The local harness used
   QEMU with KVM acceleration, 2 virtual CPUs, 2304 MiB RAM, Linux
   6.8.0-155-generic amd64, Java 21.0.13.1, Codex 0.172.0, Bubblewrap
   0.11.1, Git 2.53.0 and GNU true 9.7. The system was read-only.
   Private temporary mounts used `nosuid,nodev,noexec`. The unprivileged
   verifier had no supplementary groups, no capabilities and
   no-new-privileges enabled. Standard UID/GID was 10001/10001,
   alternate 21001/22002, peer 10002/10002. These are test inputs.
   The adapter has no hypervisor, account number or host path dependency.
7. Checked guest completion markers, all 22 peer denials and cleanup,
   configuration hashes, tool names, versions and pins, and the absence
   of sensitive fixture details in reports. Each guest used the build
   JAR with SHA-256
   `3cdabb523dedfdf70246aee7f01ee52b217db3ef8c79122bba9196880a8de3d8`.
   Repeated planning fingerprints were stable within each deployment
   and differed across identity bindings. The offline negative reused
   the standard configuration digest.
8. Regenerated the inputs. Every configuration used for measurement
   matched byte for byte. Two unused wrong-ID variants for the alternate
   guest differed because the generator varies the template ID instead
   of using a fixed peer ID. Checked all 23 individual reports and the
   matrix. The version 5 baseline still passed its 18 comparisons.
   Ten modified matrices were rejected for changed verdict, name,
   expected value, repeat digest, offline digest, case count, version,
   peer observation, exit status or tool list.

## Limits

This tests the declared deny-all command policy against a controlled
IPv4 TCP destination. No public traffic is required. This trial cannot
certify IPv6, UDP, DNS, Unix sockets, external services, provider access
or configured exceptions. The Linux adapter recognizes only the exact
C-locale JVM socket errors `Operation not permitted` and `Permission denied`.
Other platforms can implement the same observation contract with native
evidence. Reproduce independently on another host before relying on
portability. Rerun after changing any relevant bindings or enforcement.
