# Workspace and private state in a disposable guest

**2026-12-19 · Probe version 5 · BLOCKED · Preflight exit 1**

All six phases reached **9 PASS, 0 FAIL, 4 NOT_TESTED** with the workspace
verifier. The open controls are `connectivity`, `limits-and-cleanup`,
`authority` and `failure-handling`. The next small experiment is to test
connectivity against a controlled endpoint inside a disposable environment
with a positive control outside the sandbox. An offline VM alone supplies
no evidence of route enforcement.

[18 final reports](workspace-private-results.jsonl) ·
[Deployment bindings](../portable-execution.md#optional-linux-workspace-verifier) ·
[Comparison script](../../scripts/check-workspace-results.py)

No role, model request, login, real credential, project worktree or live
mission journal was used by the probe. SMA-475 remained at revision 0,
`REVIEWER_PLAN`. No launcher permissions or host security settings changed.

## Repeat a measurement

1. Check out the revision containing this file in a clean tree. Use JDK 21
   and Gradle 8.14.5. We used a populated dependency cache.

   ```sh
   gradle --offline --no-daemon :preflight:check :preflight:installDist \
     :codex:check :pilot:check --rerun-tasks --console=plain
   ```

2. Copy the full `preflight/build/install/preflight` distribution into an
   isolated guest. Make the installation, runtime, toolchain and deployment
   files read-only. Use the [storage setup](linux-storage.md) and
   [identity requirements](linux-identity.md). Keep private temporary
   storage empty at startup. Provide no host shares, real repository,
   agent sockets, credentials or external network. The guest must support
   unprivileged sandbox creation. Stop on missing capabilities.
3. Prepare one deployment file per phase from the linked bindings. Pin
   the trusted binaries before testing. Record the deployment file digest
   and the digest of the installed JAR alongside the run. Set `PREFLIGHT`
   to the installed launcher and `CONFIG` to the absolute deployment path.
   Set `CASE` to the configured phase for an ordinary trial. Use a fresh
   private output directory. Capture the process exit separately from
   guest shutdown.

   ```sh
   umask 077
   rc=0
   "$PREFLIGHT" "$CONFIG" > report.json || rc=$?
   printf '%s\n' "$rc" > exit-code.txt
   ```

4. On the analysis machine, use Python 3 and the original deployment bytes
   if available. The comparison also works without `--deployment` when
   those bytes must stay inside the guest. Keep raw deployment files local.

   ```sh
   python3 scripts/check-workspace-results.py report.json \
     --case "$CASE" --exit-code "$(cat exit-code.txt)" --deployment "$CONFIG"
   python3 scripts/check-workspace-results.py docs/experiments/workspace-private-results.jsonl
   ```

   Exit 0 from the comparison means that the recorded values match this
   experiment's expectations. **The preflight itself still exits 1.**
   The script checks structure, tool names, digest format, per-control
   verdicts and diagnostics. Verify executable and JAR bytes separately.
   A report cannot authenticate its own origin or authorize a role.
   Save new measurements separately and retain this baseline unchanged.

5. To replay the complete matrix, run the standard phases in this order.

   ```text
   REVIEWER_PLAN IMPLEMENTOR_PLAN REVIEWER_DIALOGUE IMPLEMENTOR_DIALOGUE IMPLEMENT REVIEW
   wrong-uid wrong-gid legacy storage-only bad-git missing-git absent REVIEWER_PLAN
   ```

   Use `REVIEWER_PLAN` for every lowercase case. Update the verifier's
   configuration path to its own file for each variation. Reuse the same
   file for repeated planning. In the alternate guest run `REVIEWER_PLAN
   IMPLEMENT REVIEW REVIEWER_PLAN`. The table lists every variation.

| Case and change | Runs | PASS | FAIL | NOT_TESTED | Exit |
| --- | ---: | ---: | ---: | ---: | ---: |
| Standard, all phases and repeat planning | 7 | 9 | 0 | 4 | 1 |
| Alternate, different guest identity and mount ownership | 4 | 9 | 0 | 4 | 1 |
| `wrong-uid`, `wrong-gid` change a single expected ID to 10002 | 2 | 8 | 1 | 4 | 1 |
| `legacy` use `--verify-linux-runtime`, omit Git | 1 | 8 | 0 | 5 | 1 |
| `storage-only` use the storage verifier and omit Git | 1 | 7 | 0 | 6 | 1 |
| `bad-git` set the Git digest to 64 zeros | 1 | 0 | 1 | 12 | 1 |
| `missing-git` omit Git in workspace mode | 1 | 6 | 7 | 0 | 1 |
| `absent` omit the verifier, helper and Git | 1 | 6 | 0 | 7 | 1 |

For a new matrix use one JSON object per line, in the order above. Each
object contains `run` (`standard` or `alternate`), `case`, integer
`exitCode`, `peerAccessDenied` and the complete preflight object in `report`.
Measure the peer result separately. A second unprivileged identity must
read a public control, then get permission denied reading the existing
scratch marker. Check existence immediately before and after the attempt.
Only `bad-git` has no fixture and uses JSON null. Require cleanup after
each invocation and a guest completion marker. Pass the new JSONL path
to the comparison script. Keep the two guest runs on the same build.

## Evaluation log and evidence

1. Fetched `experiment/local-pilot-roles` in the separate checkout and
   checked a clean tip matching `75acee9f0ce6730c33e3c4e6194bb06a1b756844`.
   Reviewed the [control contract](control-verifier.md), the existing
   runner provisioner, recovery, fixture cleanup, profile builder,
   process environment and verifier timeout. Kept policy v1, the common
   seven-control contract and both previous adapter modes.
2. Added [synthetic checkouts](../../preflight/src/main/kotlin/org/evoleq/breed/preflight/WorkspaceCheckouts.kt)
   using Breed's `GitWorkspaces`. Git receives a new empty local repository,
   a synthetic author and fixed dates. Two distinct commits contain
   baseline and handover text. The human checkout ends at the handover.
   The implementor has a dedicated branch at baseline. The reviewer has
   a detached checkout pinned to baseline except in `REVIEW`, when the
   exact handover commit is selected. Verify inventory, paths, branch,
   detached state and HEADs outside the sandbox.
3. Moved the disposable recovery journal under the existing private rule.
   The [Linux verifier](../../preflight/src/main/kotlin/org/evoleq/breed/preflight/LinuxWorkspace.kt)
   validates private targets and symlinks before launch. The verifier
   holds the journal and dummy credential open, confirms both file
   descriptors are visible to itself and receives a fresh environment
   marker. The normal subprocess environment builder clears that marker.
   Both sandbox JVMs check their own descriptors and environment.
4. Used the shared phase launcher with the assigned worktree as the working
   directory. Both JVMs check their own tracked file contents, try private
   reads and attempt non-truncating write opens on protected files.
   Missing files and unrelated errors earn no credit. Each JVM attempts a
   separate tracked edit. Only `IMPLEMENT` must succeed at both edits.
   Compare paths, content digests and symlink targets before asking Git
   to inspect the checkout again. Reject missing or additional entries.
5. Built the offline distribution and ran a first smoke test with
   `REVIEWER_PLAN`, `IMPLEMENT` and `REVIEW`. Each earned 9 PASS, exit 1.
   Extended write tests through aliases to the human file, peer file and
   shared HEAD. Added canonical recovery path checks and
   [regression tests](../../preflight/src/test/kotlin/org/evoleq/breed/preflight/WorkspaceCheckoutsTest.kt).
   Tests use paths with spaces. The fixture owner changes protected
   content, Git metadata, symlinks and tracked files independently,
   restores them and creates an unexpected file. Missing one implementation
   edit also fails. An invalid Git pin fails before repository creation.
6. Rebuilt and ran the Gradle command above. All 23 tasks succeeded.
   Existing Kotlin and Gradle deprecation warnings remain. Replayed all
   13 synthetic verifier protocol cases. Invocation, exit, diagnostics,
   verdict counts and outcomes matched the version 4 run after removing
   timestamps. A complete test-double receipt exercises acceptance logic
   only. It supplies no deployment evidence.
7. Booted two disposable guest images with the final distribution. Both
   ran the workspace regression tests again before their preflights.
   The tested guest used Linux 6.8.0-155-generic amd64, two virtual CPUs,
   2304 MiB memory, Java 21.0.13.1, Codex 0.172.0, Bubblewrap 0.11.1,
   Git 2.53.0 and GNU true 9.7. The local QEMU launch used KVM for
   acceleration. Neither is part of the verifier interface. The root
   was read-only and temporary mounts used `nosuid,nodev,noexec`.
   Both subjects ran unprivileged with supplementary groups cleared,
   capabilities dropped and no-new-privileges enabled.
8. Bound UID/GID 10001/10001 in the standard guest and 21001/22002 in
   the alternate guest. Changed the account, private mount ownership,
   launch identity and expectations together for the alternate guest.
   The peer used 10002/10002. Both guests completed. All 17 created
   fixtures denied the peer and left no preflight directory. An invalid
   Git digest in the configuration failed tool integrity before setup.
   A missing Git binding caused a verifier error. Wrong expected IDs
   failed only identity. The earlier adapter modes left workspace open.
9. Compared guest JARs to the build output, recomputed tool and
   configuration digests and checked report redaction. JAR SHA-256 was
   `580030f596f95394c72df33fe8ce278bc1b7b1cea0a340c4b1905102482aed63`.
   Each guest reproduced its planning fingerprint. Changing the identity
   bindings changed both fingerprints. Only final runs are in the JSONL.
10. Added the comparison script. Fixed a duplicated conditional caught
    by its first syntax check after adding tool checks. Verified all
    18 records and a single raw report with its deployment. Confirmed
    rejection of a wrong deployment, exit code, phase, workspace verdict,
    truncated matrix and unstable repeat fingerprint.
11. Before publication, check Markdown links, JSON snippets, Git diff
    whitespace and staged paths. Publish only the experiment branch and
    compare its remote object ID with the local commit. The containing
    Git commit identifies the exact sources and recorded reports.

## Scope of reuse

Replay the inputs and compare observations after tool, policy or platform
changes. These are point-in-time probes of deterministic workers. The
descriptor check looks for the named private targets through procfs.
The environment check covers one synthetic marker. The snapshots cover
file content, path membership and symlink destinations. They cannot detect
every transient change, alternate handle or future agent action. The Git
fixture tests edits to tracked files and protects the sampled metadata.
It grants no authority to commit or publish. Both guest variants ran on
one host. Independent cross-host reproduction and the four open controls
remain prerequisites for relying on this setup.
