# Identity and privilege checks in a disposable guest

**2026-12-18 · Probe version 4 · BLOCKED, exit 1**

All six phases earned eight PASS, zero FAIL and five NOT_TESTED in the
standard guest. A second guest with different user and group bindings
reproduced the planning and implementation results on the same host.
No role, login, model request, live journal or mission data participated.

[Final reports](linux-identity-results.jsonl) contain 13 standard and five
alternate runs. Each record includes the guest variant, test case, actual
preflight exit, independent scratch-access check and preflight JSON.
The guest shutdown status is separate.

## Evaluation log

1. Fetched `experiment/local-pilot-roles` in the separate checkout. Its tip
   matched `dcc52a634e4ea53b315eaf4a14efc6f699842243`. Reviewed the
   [verification contract](control-verifier.md), [storage trial](linux-storage.md),
   fixture lifecycle, sandbox command builder and subprocess timeout.
2. Inspected a synthetic sandbox process in the guest both from inside and
   from the observer. The verifier itself reported no seccomp filter. The
   sandbox process showed filter mode and one filter from both views.
   This confirmed the need to inspect the actual subjects. An exploratory
   scan also encountered a process that had already exited. The implementation
   holds both subjects alive and looks only in the current launch tree.
   Field meanings follow [Linux proc_pid_status](https://man7.org/linux/man-pages/man5/proc_pid_status.5.html).
3. Added the [combined Linux adapter](../../preflight/src/main/kotlin/org/evoleq/breed/preflight/LinuxRuntime.kt)
   and [live identity probe](../../preflight/src/main/kotlin/org/evoleq/breed/preflight/LinuxIdentity.kt).
   Kept the portable observation names and success values unchanged. The
   deployment supplies the expected identity. No host paths, hypervisor or
   numeric deployment identity enter the common protocol.
4. Built `:preflight:installDist` offline and ran three smoke cases in a
   fresh guest. Planning passed both controls. A deliberately incorrect
   expected UID failed only identity. Storage-only mode left identity open.
5. Strengthened the positive control to perform the same overwrite as the
   two sandboxed JVMs. Switched synchronization to atomic creation of empty,
   run-specific signal files. Required the child's filter count to be at
   least the parent's. Added [host-independent parser and policy tests](../../preflight/src/test/kotlin/org/evoleq/breed/preflight/LinuxIdentityTest.kt)
   for each status field, both subjects, absent or duplicate evidence,
   invalid IDs, mismatched capability masks and reduced filter count.
6. Rebuilt with Gradle 8.14.5 and JDK 21. All 23 tasks succeeded. Existing
   Kotlin and Gradle deprecation warnings remain. Replayed the 13 synthetic
   [verifier protocol cases](control-verifier-cases.jsonl) using the version
   3 mixed-result expectations. Invocation, exit, outcome and counts matched
   version 3 in every case.

   ```sh
   gradle --offline --no-daemon :preflight:check :preflight:installDist \
     :codex:check :pilot:check --rerun-tasks --console=plain
   ```

7. Installed that distribution into two disposable guest images. Used the
   [documented configuration](../portable-execution.md#optional-linux-identity-and-storage-verifier)
   with Codex 0.172.0, Bubblewrap 0.11.1, GNU true 9.7, Java 21.0.13.1
   and the storage trial's isolation settings. Each guest used two virtual
   CPUs and 2304 MiB RAM, a read-only system, restricted scratch, no host
   shares and no network. Ran as an unprivileged user with supplementary
   groups cleared, all capabilities dropped and no-new-privileges enabled.
8. The standard guest used synthetic UID/GID 10001/10001. In the alternate
   guest, changed the guest account, ownership of private mounts, launch
   identity and expected bindings to 21001/22002. Reused the same JAR.
   Wrong-ID tests changed only the expectation. The root case supplied
   zero as an invalid expectation without launching any workload as root.
9. For every created fixture, a separate unprivileged guest identity read
   a public control and was denied access to the existing scratch marker.
   The observer checked marker existence before and after each denial.
   No fixture remained after each preflight. The incorrect verifier digest
   stopped before fixture creation.
10. Validated both guest completion markers, deployment digests, tool pins,
    redaction, phase names, per-check results and exit codes. Repeated
    REVIEWER_PLAN in each guest. Its effective fingerprint was stable per
    deployment and differed between deployments. The JAR SHA-256 was
    `43ceaed213480a6577947c618a8795946ec4ceafc4c390df75db9442b0effe08`.

## Measurement and limits

The verifier creates two separate files under the synthetic system directory.
It overwrites each successfully, checks the content and restores the run
marker. The sandboxed parent and its direct child must each read their marker
and receive a permission or read-only error when attempting the same write.
The verifier checks both markers again. It finds the two live JVMs by their
exact task arguments, including the fixture and marker. Missing, duplicate
or unrelated processes cannot supply evidence. The child signals readiness
and waits up to five seconds for release. The observer waits up to eight
seconds for readiness within the existing 20-second verifier budget.

The observer compares both live process-leader snapshots with the subjects'
own observations. It requires the four UID and GID fields, no supplementary
groups, empty inheritable, permitted, effective, bounding and ambient capability
sets, no-new-privileges and active seccomp filters. A filter count does not
identify a filter's contents. This is a point-in-time check of deterministic
JVMs. It cannot certify every thread, future process or live agent. Platforms
with incompatible identifier mappings or restricted process visibility need
a suitable trusted verifier. Cross-host reproduction remains open.

| Case | Runs | PASS | FAIL | NOT_TESTED | Exit |
| --- | ---: | ---: | ---: | ---: | ---: |
| Standard, all six phases and repeat planning | 7 | 8 | 0 | 5 | 1 |
| Alternate, planning twice and implementation | 3 | 8 | 0 | 5 | 1 |
| Wrong expected UID or GID in each guest | 4 | 7 | 1 | 5 | 1 |
| Invalid root expectation | 1 | 6 | 7 | 0 | 1 |
| Storage-only mode | 1 | 7 | 0 | 6 | 1 |
| Incorrect verifier digest | 1 | 0 | 1 | 12 | 1 |
| Verifier omitted | 1 | 6 | 0 | 7 | 1 |

A wrong nonzero ID is a measured violation. An invalid root expectation
prevents a valid receipt and therefore fails all seven external checks.
Workspace and private state, connectivity, limits and cleanup, authority,
and failure handling remain open. No result authorizes dispatch.
