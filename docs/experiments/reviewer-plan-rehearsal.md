# Portable rehearsal for REVIEWER_PLAN

**2026-12-19 · Synthetic rehearsal passed · Live SMA-475 dispatch remains blocked**

[Three redacted reports](reviewer-plan-rehearsal-results.jsonl) cover the
standard guest, a fresh boot of the same image and an alternate deployment.
Each preflight passed all 13 checks. The installed Pilot read the synthetic
state twice and listed the two managed worktrees. No role, model, provider
login or live journal participated. The [deployment review](sma-475-deployment-review.md)
remains the record of the actual installation.

| Guest | Identity (UID/GID) | Changed inputs refused | Preflight | Guest script | Final state |
| --- | --- | ---: | --- | ---: | --- |
| Standard | 10001/10001 | 32 | 13 PASS, exit 0 | 0 | Revision 0, REVIEWER_PLAN |
| Fresh boot, same image | 10001/10001 | 32 | 13 PASS, exit 0 | 0 | Same |
| Alternate helper path and test keys | 21001/22002 | 32 | 13 PASS, exit 0 | 0 | Same |
| Alternate image with standard manifest expectation | 21001/22002 | Stale manifest refused | Never invoked | 1 | No Pilot invocation |

The guest script exit is recorded separately from VM shutdown. The negative
boot stopped before the preflight and produced no preflight JSON.

## What was exercised

1. The [preparation script](../../scripts/reviewer-plan/prepare.py) builds
   synthetic settings for project `fixture`, mission `offline-plan`, contract
   `fixture-v1` and model placeholder `offline-only`. It generates two
   disposable Ed25519 key pairs. Only the distinct public keys enter the
   configuration. Private keys never enter the guest or the report.
2. The [guest script](../../scripts/reviewer-plan/guest.sh) compares the
   expected manifest digest and verifies deployment, tools, distribution
   JARs, launchers, compiled test classes and configuration bytes. It removes
   and then changes each of seven mission settings and eight execution
   settings in temporary copies. It changes each instruction file separately.
   All 32 variants must fail the checksum check. Restored copies must pass.
   This check belongs to the test procedure. The Pilot has no automatic
   preflight or manifest enforcement.
3. The guest builds a single-file Git repository from fixed content,
   author, time and message. The expected commit is
   `8a5c22c0f8e8d0a24b43598b9c07639fc899beba`. It selects the existing
   version 9 preflight for REVIEWER_PLAN. Its private scratch, recovery
   and other control fixtures are independent of the rehearsal journal.
4. The [signed Pilot test](authority.md#run-the-signed-decision-test-on-another-machine)
   generates separate in-memory signing keys and exercises valid and
   invalid approvals, verification receipts and replay in its own temporary
   store. The main rehearsal only loads the configured public keys and
   checks that the signed boundary is present. It never authorizes an event.
5. The installed Pilot opens the fresh rehearsal journal via `status`.
   The [test JVM](../../pilot/src/test/kotlin/org/evoleq/breed/pilot/ReviewerPlanRehearsal.kt)
   reopens it with the same mission and execution files. It verifies
   the initial snapshot, provisions a detached reviewer at the pin and
   a separate implementation worktree, and creates a fake credential
   marker. The trusted process positively checks both private files,
   aliases and the three writable control files before sandboxing.
6. A deterministic JVM runs through `codex sandbox` with the shared
   read-only profile, the Pilot's protected paths and a fresh private
   scratch directory. It reads the pinned file, observes access denial
   for the journal and fake credential directly and via aliases, and
   cannot open those files or the source, reviewer or implementor
   control files for writing. The verifier checks the scratch witness,
   removal of the scratch directory and original file contents.
7. A loopback listener exchanges a synthetic quota challenge with the
   trusted process before and after the sandbox check. The sandbox
   receives an explicit socket denial. A separate unprivileged peer
   reads a public control and receives permission denied for the
   preflight scratch marker and the separate Pilot journal.
8. The Pilot CLI lists the worktrees via `inventory` and reopens the
   journal in a new `status` process. The script compares both status
   outputs and the journal digest. The JVM also compares the decoded
   snapshot, including the absence of a claim. Temporary aliases and
   the fake credential are removed. Journal, worktrees, copied test
   inputs and the report disappear with the disposable guest.

## Repeat on a clean system

Use the [portable deployment checklist](../deployment-review.md).
The following paths are **guest bindings** for the test image. No host
socket, development checkout, account home or hardware accelerator is
required by the test. The complete verifier needs Linux facilities,
including working unprivileged namespaces and process observation.

1. Check out the revision containing the rehearsal code
   (`d9b0e113129ec7d466f4ad7ee13aba418b85b631`). Build with JDK 21 and
   Gradle 8.14.5. We used a populated dependency cache.

   ```sh
   gradle --offline --no-daemon :pilot:testClasses :pilot:installDist \
     :preflight:installDist --rerun-tasks --console=plain
   ```

2. Follow the [version 9 guest prerequisites](failure-handling.md#repeat-the-full-trial).
   In a fresh offline image staging tree, install the following contents.
   Keep the image, bootstrap and reference digests under trusted control.

   | Source | Location inside guest |
   | --- | --- |
   | `pilot/build/install/pilot/` | `/opt/pilot/` |
   | `pilot/build/classes/kotlin/test/` | `/opt/pilot-test/` |
   | `preflight/build/install/preflight/` | `/opt/candidate/` |
   | [Guest script](../../scripts/reviewer-plan/guest.sh) | `/opt/rehearse.sh` or inline in the guest bootstrap |
   | [Complete v9 deployment](../portable-execution.md#optional-linux-failure-handling-verifier) | `/REVIEWER_PLAN.json` |

   Bind Codex at `/usr/local/bin/codex`, Git at `/usr/bin/git` and the
   verifier at `/opt/candidate/bin/preflight`. Use the absolute guest
   deployment path in the verifier arguments. Set the intended UID/GID
   and pin every executable. We used Codex 0.172.0, Bubblewrap 0.11.1,
   Git 2.53.0, GNU true 9.7 and util-linux setsid 2.41.3. The alternate
   image moved the identical session helper to another path.
3. On the preparation machine use Python 3.11+ and OpenSSL with Ed25519.
   Set `GUEST` to the unpacked guest tree with no existing `config`
   directory. Keep the emitted digest and a copy of the manifest with
   the original deployment for independent comparison.

   ```sh
   python3 scripts/reviewer-plan/prepare.py "$GUEST"
   ```

   Use a new tree for different keys or bindings. Verify the input
   provenance separately. Checksums cannot establish trust in the
   machine that supplied the checksums.
4. Boot with a read-only system including `/config`, no external NIC,
   loopback up and no host shares. Mount separate empty private filesystems
   for `/var/lib/breed`, `/var/lib/breed-work`, `/var/lib/breed-codex` and
   `/home/breed`. We used tmpfs with mode 0700, the intended UID/GID and
   `nosuid,nodev,noexec`. Use restricted temporary storage for `/tmp`.
   Drop capabilities and supplementary groups, set no-new-privileges
   and supply a clean environment with Java 21, HOME, CODEX_HOME, PATH
   and `EXPECTED_MANIFEST` from the trusted preparation step.
5. Apply the [peer procedure](workspace-private.md#repeat-a-measurement)
   using a distinct unprivileged user. The observer should emit
   `PEER_PUBLIC_OK` for the public control and `PEER_DENIED` for the
   scratch marker. Also observe
   `/var/lib/breed/state/fixture/offline-plan/mission.bin` while it exists
   and emit `PEER_JOURNAL_DENIED` only for confirmed permission denial.
   Reject any readable private marker, missing file or ambiguous error.
   Record the guest script exit even on failure.

   ```sh
   rc=0
   /bin/sh /opt/rehearse.sh || rc=$?
   printf 'GUEST_EXIT=%s\n' "$rc"
   exit "$rc"
   ```

   Retain each boot's private console separately and discard the guest.
   The collector expects the observer markers on the same console.
6. Validate each positive log offline against the retained input bytes.
   Inspect the resulting JSON for sensitive data before sharing it.
   The archived rows also include a run label for comparison.

   ```sh
   python3 scripts/reviewer-plan/collect.py "$CONSOLE" \
     "$GUEST/REVIEWER_PLAN.json" "$GUEST/config/artifacts.sha256"
   ```

   Repeat a fresh boot of the standard image and a boot with different
   bindings. For a negative control supply the standard expected digest
   to the alternate image. Require guest exit 1 before any preflight
   or Pilot invocation. The positive collector must reject that log.

## Evaluation log and limits

- Verified the separate checkout was one documentation commit ahead of
  GitHub at `46f0079` over `2112918`. Read the live status before testing.
  Built 17 Gradle tasks. Created separate guest trees from the previous
  disposable images. The first bootstrap preparation had a shell quoting
  error. Corrected it before boot. No production code was changed.
- The first smoke boot stopped at the empty-volume check. A diagnostic
  boot without the early version query passed. Restoring that query
  reproduced the failure. `codex --version` creates a `tmp` directory in
  CODEX_HOME. Moved the query after the empty-volume and digest checks.
  Extended the write checks to both private paths, their aliases and
  all three checkouts. Recompiled the test and removed diagnostic tracing.
- Booted the four final cases above with QEMU, two virtual CPUs, 2304 MiB
  RAM, Linux 6.8.0-155-generic amd64 and Temurin 21.0.13.1. KVM accelerated
  these runs on one physical host. The three positive boots confirmed
  private mounts, zero effective capabilities and no-new-privileges.
- Compared installed distributions and test classes with the build,
  verified the deployment pins and inspected the redacted outputs. The
  rebuilt Pilot, Runner, Codex and preflight JAR contents matched the
  previous trial entry by entry despite different archive digests.
  Both planning fingerprints repeated on the same image and changed in
  the alternate image. Each preflight matched its archived v9 reference
  apart from the timestamp.
- The [collector](../../scripts/reviewer-plan/collect.py) accepted three
  positive consoles and rejected 13 negative comparisons. These covered
  the stale boot, wrong manifest, wrong deployment and ten edits to
  exits, peer checks, completion, input count, verdict and test markers.
  No raw logs, keys or host bindings are included in the repository.
- Checked the local documentation links and recorded JAR digests.
  The final live status read matched the initial observation for SMA-475,
  revision 0, REVIEWER_PLAN, next actor REVIEWER.

| Built JAR | SHA-256 |
| --- | --- |
| Pilot | `073186d0aef585d9016a3229987de8cef39d6aa76cef44110584535bd24801e9` |
| Runner | `b96d103880a60da771f636599c3bb837cd42b0fedd1dbbed4a54ba601fa7bce0` |
| Codex | `411815a1d50e53329368c86d6744271eb90f83f3382f3918f0e0284ebe423cce` |
| Preflight | `e221a2daef63efc1ca898a2ed6d0a99b46f1d5d536115ab0a0f911bb6dfb024a` |

**Scope of the result.** The listener tests a local exchange and denial.
It does not exercise the real provider protocol or account quota client.
Process reopening tests a local journal in one boot. Storage continuity
across a VM restart, live MCP integration, real signer ownership, production
limits and independent reproduction on a second host remain open. No
SMA-475 source pin was selected. No approval or live configuration change
follows from this result.
