# Linux storage control trial

**2026-12-18 · Probe version 3 · BLOCKED, exit 1**

All six phases produced seven PASS, zero FAIL and six NOT_TESTED in the
disposable guest. No role, model call, credential or mission journal was
used. No host policy was changed. The [JSON lines](linux-storage-results.jsonl)
contain the final ten preflight reports with actual process exit codes and
a separate indication of the second identity's access test.

## Procedure and decisions

1. Started with the [control verifier study](control-verifier.md) at
   `de013a0`. Preserved the exact seven-key envelope. Added a distinct
   handling of literal NOT_TESTED, observed violations, invalid values and
   failed invocations. Kept the all-pass acceptance rule and policy v1.
2. Added an opt-in [Linux verifier](../../preflight/src/main/kotlin/org/evoleq/breed/preflight/LinuxStorage.kt).
   It reloads the phase configuration, checks the digest and executable pins,
   and uses the same launcher builder as the built-in checks. Kept the Java
   binary directory as one PATH entry for the distribution's launcher.
   The [deployment instructions](../portable-execution.md#optional-linux-storage-verifier)
   describe the arguments and trust assumptions.
3. Reused the [disposable guest](portable-scratch.md) with no network or
   host shares. Bound Codex 0.172.0, Bubblewrap 0.11.1, Java 21.0.13.1 and
   GNU coreutils 9.7 true. The verifier ran as UID 10001, zero effective
   capabilities, no-new-privileges. Compared root and scratch mount policies
   in both contexts using the per-mount options in
   [Linux mountinfo](https://man7.org/linux/man-pages/man5/proc_pid_mountinfo.5.html).
   Required the original helper to succeed and the copy to encounter
   [EACCES on direct execution](https://man7.org/linux/man-pages/man2/execve.2.html).
4. The first planning and implementation runs each returned six PASS and
   seven FAIL. Temporary diagnostic stderr showed the guest JDK reported
   `Exec failed, error: 13` instead of `error=13,`. Matched both numeric
   native cause prefixes and rejected unrelated errors. Restored stderr
   suppression before rebuilding. Both phases then earned storage PASS.
5. Ran the regression suite with Gradle 8.14.5 and JDK 21. All 23 tasks
   succeeded. Existing Kotlin and Gradle deprecation warnings remain.
   Tests cover partial results, stale bindings, missing and extra keys,
   malformed observations, mount selection, escaped paths, missing safety
   flags and unrelated launch errors. The test doubles never contacted a
   provider.

   ```sh
   gradle --offline --no-daemon :preflight:check :preflight:installDist \
     :codex:check :pilot:check --rerun-tasks --console=plain
   ```

6. Replayed all 13 [synthetic protocol cases](control-verifier-cases.jsonl).
   Only the mixed observation counts changed. Six explicit NOT_TESTED
   values now remain unmeasured instead of failing. All exit codes stayed
   unchanged. The only exit 0 was the complete test double, which supplies
   no deployment evidence.
7. Booted two fresh guests for the full matrix. Replaced fixture version
   labels with the exact tool versions in the final configuration. Checked
   the deployment fingerprints, executable hashes and phase results. For
   each boot, repeated REVIEWER_PLAN with a fresh fixture and verified that
   the effective fingerprint was stable for that configuration. Checked
   that no fixture directory remained after each invocation.
8. An independent guest observer used a second unprivileged UID 10002,
   cleared groups and capabilities and verified a public read. For each
   existing scratch marker, it required permission denied on the second
   identity's read and confirmed the marker still existed. Nine reads per
   boot were denied. The bad verifier hash case created no fixture. This
   observer is a trial cross-check. The verifier itself checks canonical
   scratch placement, non-root ownership and the private parent mode 0700.

## Final matrix

| Case | PASS | FAIL | NOT_TESTED | Exit |
| --- | ---: | ---: | ---: | ---: |
| REVIEWER_PLAN, twice | 7 | 0 | 6 | 1 |
| IMPLEMENTOR_PLAN | 7 | 0 | 6 | 1 |
| REVIEWER_DIALOGUE | 7 | 0 | 6 | 1 |
| IMPLEMENTOR_DIALOGUE | 7 | 0 | 6 | 1 |
| IMPLEMENT | 7 | 0 | 6 | 1 |
| REVIEW | 7 | 0 | 6 | 1 |
| Pinned helper returning nonzero | 6 | 7 | 0 | 1 |
| Wrong verifier hash | 0 | 1 | 12 | 1 |
| Verifier omitted | 6 | 0 | 7 | 1 |

The tested preflight JAR had SHA-256
`672ae7efa560c7dfac2ab87ac30a02b3e36ba96ff056eab8e3794ee0f8209c54`.
Root mount checks and the protected system marker do not inventory every
nested filesystem. Private directory permissions do not isolate processes
sharing the same host identity. Direct execution denial does not prevent
an interpreter from reading data. The six remaining controls cover identity,
workspace and private state, connectivity, resource limits and cleanup,
authority and refusal before dispatch. Cross-host reproduction is still open.
