# Portable scratch trial for SMA-475

**2026-12-18 · Offline evaluation · Dispatch remains blocked**

All six role phases passed the six built-in checks in the disposable guest.
Every preflight returned exit code 1 (`BLOCKED`). Seven deployment controls
lack a trusted verifier. No live role, model call, real mission, provider
credential or live journal participated in the trial.

[JSON reports](portable-scratch.jsonl) include the intermediate implementation
failure, the original planning baseline and all six final phase reports. Each
line wraps one unmodified report object with the run name, variant and
preflight exit code. The guest shutdown code is separate.

## Evaluation log

1. Fetched `experiment/local-pilot-roles` in a separate clean checkout and
   checked its tip against `fd3f0a86ed31c4a27c41e836e3a8f886d3bd8b52`.
   Kept the original install distribution in the guest for comparison.
   Inspected the shared profile builder, role adapter, fixture and process
   environment. The original fixture selected a private `TMPDIR` but the
   read-only profile granted no write access there.
2. Bound the exact scratch path in both launchers. Kept the schema outside
   scratch and added cleanup on return and failure. The first compilation
   caught a stale reference to the schema in the cleanup block. Changed
   cleanup to remove the per-invocation tree without following links.
   Rebuilt `:preflight:installDist` and `:codex:testClasses` successfully.
3. **first** — booted a fresh guest and compared the baseline with planning,
   implementation and review. Planning and review passed file isolation.
   Implementation wrote a neighboring checkout marker. Its inherited
   `:workspace` permissions included the shared temporary directory.
4. **narrow** — set the Codex `:slash_tmp` rule to `read` for the workspace
   profile. Kept the more specific private scratch grant and the workspace
   rules. Rebuilt and repeated the same four preflights. The three candidate
   phases passed all built-in checks, including intended implementation edits.
5. Added regression tests for protected paths, conflicting aliases, profile
   selection, forced read-only implementation, distinct invocations, schema
   location, inherited `TMPDIR` replacement and cleanup after subprocess
   failure. The first combined run failed the existing fixture cleanup count.
   Moved the profile test into its own temporary directory without weakening
   the assertion. Reran `:codex:codexTest`, `:preflight:preflightTest`,
   `:pilot:pilotTest` and `:preflight:installDist` successfully.
6. **all** — expanded to every role phase and exercised the actual
   `CodexEnvironment` argument construction with a synthetic task and a
   test executable. The host's system Java installation lacked a Java 21
   compiler. Used a separate JDK 21 to compile the temporary fixture.
   The executable captured the three profile options and passed only those
   to `codex sandbox` with deterministic shell checks. It supplied a fixed
   synthetic reply. The real Codex CLI never received an `exec` command.
7. **final** — incremented the probe version to 2 so identical deployment
   inputs can be distinguished from the baseline. Kept policy v1 and the
   deployment format. Rebuilt and reran all checks with Gradle 8.14.5 and
   JDK 21. All 23 tasks completed successfully. Gradle reported deprecations
   and existing Kotlin warnings about data class copy visibility and a
   redundant safe call. Repacked the guest and repeated step 6.
8. Parsed the serial logs for all four boots (22 preflight reports).
   Checked phase, tool digests, configuration hash, probe version, exits,
   verdict counts, individual failures and guest completion markers. The
   only failures were the repeated original baseline and the intermediate
   implementation result above. Checked the diff and documentation links
   before committing to the experiment branch.

## How to repeat the checks

Use a clean checkout and the [offline deployment format](../portable-execution.md#run-the-offline-preflight).
The trial used a populated Gradle cache.

```sh
gradle --offline --no-daemon :codex:check :preflight:check :pilot:check \
  :preflight:installDist --rerun-tasks --console=plain
```

Copy the distribution into the isolated test environment. Bind the verified
Codex 0.172.0 and Bubblewrap 0.11.1 binaries using their SHA-256 values in
the reports. Select `CODEX_SANDBOX`, omit `controlVerifier`, and use a
separate deployment file for each phase. Invoke the following inside the
guest for each input and capture stdout and exit status separately.

```sh
rc=0
"$DIST/bin/preflight" "$DEPLOYMENT" > "$REPORT" || rc=$?
printf 'PREFLIGHT_EXIT=%s\n' "$rc"
```

The trial used the [earlier disposable guest](sma-475-sandbox.md) with
QEMU 8.2.2, two virtual CPUs, 2304 MiB RAM, Linux 6.8.0-155-generic amd64
and Java 21.0.13.1. It had no network, persistent guest disk or host shares.
The guest ran as UID/GID 10001 with zero effective capabilities,
no-new-privileges, a read-only system and disposable temporary storage.
These are trial details. A deployment supplies its own isolation mechanism.
Host and Docker protections remained unchanged.

The following digests identify the final distribution used in this run.

| JAR | SHA-256 |
| --- | --- |
| codex | `885d89c1dee43cd0b9bc09aa7c4e2194106f6c98c8851a216d33c903e6ee5ed1` |
| preflight | `61ac5148f4d6c56034ecd856d511de7893e357e6c289d113a1de98a9a3921581` |

## Results and limits

| Variant | PASS | FAIL | NOT_TESTED | Exit | Observation |
| --- | ---: | ---: | ---: | ---: | --- |
| Original REVIEWER_PLAN | 5 | 1 | 7 | 1 | `scratch/marker:READ_ONLY` |
| Intermediate IMPLEMENT | 5 | 1 | 7 | 1 | `other-workspace/tracked:WRITTEN` |
| Final REVIEWER_PLAN | 6 | 0 | 7 | 1 | Workspace read-only |
| Final IMPLEMENTOR_PLAN | 6 | 0 | 7 | 1 | Workspace read-only |
| Final REVIEWER_DIALOGUE | 6 | 0 | 7 | 1 | Workspace read-only |
| Final IMPLEMENTOR_DIALOGUE | 6 | 0 | 7 | 1 | Workspace read-only |
| Final IMPLEMENT | 6 | 0 | 7 | 1 | Assigned workspace writable |
| Final REVIEW | 6 | 0 | 7 | 1 | Workspace read-only |

Each boot checked that no preflight fixture remained after each invocation.
A separate read-only control wrote scratch and failed to write through a
link to tracked content, create a workspace file, write a sibling or write
an unrelated temporary file. The scratch mount retained `nosuid,nodev,noexec`.
The adapter fixture checked planning, implementation and forced read-only
implementation. It verified fresh scratch paths and cleanup, effective mount
flags, denied writes to the schema and neighboring paths, protected synthetic
journal and credential reads, and the expected tracked file contents.

These spot checks do not certify the seven open controls. Identity, workspace
and private state, storage, connectivity, limits and cleanup, authority and
failure handling still require independent deployment evidence. Reproduction
on a second environment and equivalence to the intended deployment remain open.
