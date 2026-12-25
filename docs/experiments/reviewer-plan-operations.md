# Reviewer planning · account inventory, journal continuity and limits

**2026-12-19 · Live dispatch remains blocked.** The installed MCP release
and candidate Pilot shared a synthetic journal across a full guest restart.
The [redacted result](reviewer-plan-operations.json) includes the version 9
preflight and two boot records. Independent reproduction on a second
machine was explicitly deferred. No role, model call, login, live state
migration or live operator decision took place.

## Scope and results

| Observation | Result | Remaining boundary |
| --- | --- | --- |
| Live status | SMA-475 remained at revision 0 in REVIEWER_PLAN. Only the native status container was running. | No live Pilot was installed or activated. |
| Provider | The explicitly selected login volume had no auth file. Two offline checks reported no local login, exit 1. | The operator must authenticate separately. The model stays unset until confirmation. No account or provider endpoint was contacted. |
| Source | The project owner selected the local revision. Its branch was two commits ahead. A private Git bundle imported into an empty repository and passed full integrity verification. | The project, its history, execution template and local digests stay outside Breed. No branch was published or changed in the consuming project. |
| Authority | The new staging tool reproduced the rehearsal configuration using only public test keys. | The human and independent verifier retain their own signing keys. Real public keys and trust assignments remain outstanding. |
| Initial guest | Preflight 13/13, exit 0. All 32 input changes refused. Both peer reads denied. | This evidence covers synthetic inputs. |
| MCP and Pilot | Both read revision 0, then 1 after one synthetic human observation. Both read 1 after reboot. Journal SHA-256 matched. | Clean shutdown and local persistent storage only. No power-loss, distributed locking or live migration claim. |
| Supervision | In each boot the supervisor stopped two isolated process trees. Both cancellation and deadline returned 137 and left empty groups. Both supervisor exits were 0. | The controls run in the test guest. Production resource assignment and enforcement must be confirmed before dispatch. |

The full [deployment review](sma-475-deployment-review.md) and
[rehearsal procedure](reviewer-plan-rehearsal.md) explain the earlier
measurements. The original Docker namespace restriction remains unresolved
for that particular launcher. A test guest with its own isolation boundary
can run the checks without changing the host policy.

## Repeat the no-dispatch preparation

### Dedicated login

Use the [read-only inventory script](../../scripts/check-codex-volume.sh)
on the machine that owns the existing volume. Provide the local Unix
Docker endpoint in `DOCKER_HOST`, the full trusted Docker image ID in
`PILOT_IMAGE_ID`, the existing volume in `CODEX_VOLUME`, and the reviewed
Linux CLI file and digest in `CODEX_BINARY` and `CODEX_SHA256`. Set
`PILOT_USER` if the intended non-root identity differs from the example.
The selected image must have a shell, core utilities and a compatible
runtime. No image is pulled.

```sh
sh scripts/check-codex-volume.sh
```

The check uses an isolated process with networking disabled, no
capabilities, a read-only system, a private temporary directory and a
read-only credential volume. It exposes no raw CLI output. Only
`LOCAL_LOGIN_REPORTED` and exit 0 mean the CLI reports a local session.
`NO_LOCAL_LOGIN` and exit 1 mean it explicitly reports no login. Treat
every other result as inconclusive. The inventory intentionally declines
custom client configurations. A reported session alone cannot prove
service availability, account entitlement or permitted network routing.
For an actual enrollment use a trusted, isolated client with the intended
dedicated storage and an approved network route. Keep login interaction
and secrets outside the test and operator logs. Repeat the inventory
after enrollment. Do not copy a personal profile into the guest.

### Source and authority

Pin the reviewed project commit in a private execution template. Preserve
the original generated mission settings. In this trial the local candidate
directory used mode 0700 with files at 0600. The draft model field is
empty, and the proposed separate implementation branch has not been
created. Confirm instructions, source and model before any activation.

To reproduce the offline source check set `SOURCE`, `SOURCE_REF`,
`PIN` and `PRIVATE` to the project checkout, exact full branch ref,
approved commit and a fresh private directory. The bundle contains history
and must stay private.

```sh
set -eu
umask 077
test "$(git -C "$SOURCE" rev-parse "$SOURCE_REF")" = "$PIN"
git -C "$SOURCE" bundle create "$PRIVATE/source.bundle" "$SOURCE_REF"
git init --bare --template= "$PRIVATE/verify.git"
git -C "$PRIVATE/verify.git" bundle verify "$PRIVATE/source.bundle"
git -C "$PRIVATE/verify.git" -c core.hooksPath=/dev/null fetch --no-tags \
  "$PRIVATE/source.bundle" "$SOURCE_REF:refs/heads/baseline"
test "$(git -C "$PRIVATE/verify.git" rev-parse refs/heads/baseline)" = "$PIN"
git -C "$PRIVATE/verify.git" fsck --full --no-dangling
```

Each signer should independently supply only an X.509 SubjectPublicKeyInfo
Ed25519 public key in DER form. Use JDK 21 to run the [staging tool](../../scripts/PrepareSignedPilot.java)
on a trusted machine. Use an unused output path outside the active
deployment. The tool checks the generator's exact four-field layout,
including consistency of project, mission and runtime path. It cannot
determine which project or public keys the operator intended. Verify the
source digest and both printed fingerprints with the owners separately.

```sh
umask 077
"$JAVA_HOME/bin/java" scripts/PrepareSignedPilot.java \
  "$GENERATED_CONFIG" "$HUMAN_PUBLIC_DER" "$VERIFIER_PUBLIC_DER" "$NEW_CONFIG"
```

Use the reviewed output as the trusted mission configuration when
provisioning a candidate. The signed settings cannot be supplied via the
worker execution file. Do not replace an active binding as part of this test.
See [signed approval and verification](../runner.md#signed-approvals-and-verification).

### Two-boot integration test

1. Start with the [disposable rehearsal layout](reviewer-plan-rehearsal.md#repeat-on-a-clean-system).
   Use a dedicated fresh Linux guest, working unprivileged namespaces,
   read-only system, isolated temporary mounts, loopback and no external
   network adapter. The test guest used Linux 6.8.0-155-generic amd64,
   Temurin 21, two virtual CPUs and 2304 MiB RAM. QEMU used KVM locally.
   No guest program depends on that accelerator.
2. Install only the reviewed MCP application distribution under
   `/opt/mcp`. Install the [supervisor](../../scripts/reviewer-plan/operations-guest.sh),
   [journal check](../../scripts/reviewer-plan/journal-test.sh) and
   [limit subject](../../scripts/reviewer-plan/limit-subject.sh) at
   `/opt/` under their original filenames. Provide the previous guest
   script at `/runprobe` and the independent peer observer at `/peer`.
   Log the unprivileged script exit as `GUEST_EXIT` even on failure.
   Keep the guest image and bootstrap trusted and immutable.
3. Before packing the image, extend the rehearsal's artifact manifest
   with the MCP distribution and three scripts. Record the **final**
   manifest digest externally. For example, from a staging tree with
   GNU tools and with `GUEST` set to the guest root, run this once.

   ```sh
   (
     cd "$GUEST"
     find opt/mcp opt/operations-guest.sh opt/journal-test.sh opt/limit-subject.sh \
       -type f -print0 | sort -z | xargs -0 sha256sum | sed 's@  opt/@  /opt/@' \
       >> config/artifacts.sha256
     sha256sum config/artifacts.sha256
   )
   ```

4. Supply a private persistent filesystem at `/var/lib/breed` instead
   of temporary storage. We used an empty 96 MiB ext4 test disk and
   bound its private 0700 subdirectory with `nosuid,nodev,noexec`.
   Use no live volumes or host shares. Mount cgroup v2 with CPU,
   memory, swap and PID controls available to the guest supervisor.
   Only the trusted supervisor may manage groups.
5. In the disposable guest's PID 1 bootstrap set `BREED_TEST_GUEST=offline-plan`,
   `TEST_UID`, `TEST_GID`, `JAVA_HOME` and `EXPECTED_MANIFEST`. Set an
   exit trap to record `SUPERVISOR_EXIT` and shut down the guest. Source
   `/opt/operations-guest.sh` there. Never run this bootstrap on the host.
   It creates fresh groups, applies limits and drops privileges before
   every test process. The first boot runs the rehearsal. It starts the
   actual MCP server on loopback and queries the read-only status tool.
   The Pilot adds one synthetic observation to the disposable journal.
   A second read from both processes must observe the change.
6. In separate groups run a sandboxed shell and sleeping child. Once
   ready, cancel one immediately and allow the second a two-second
   deadline. Require a populated group before termination and an empty
   group afterwards. The supervisor syncs and unmounts the test store.
   Reboot the same immutable image with the same test disk. Verify the
   existing journal before any additional input. The second boot only
   observes the state and repeats the containment tests.
7. Save both private consoles and the retained input files. Run the
   [collector](../../scripts/reviewer-plan/collect-operations.py) on the
   analysis machine. Preserve the resulting JSON after redaction checks
   and discard the test environment.

   ```sh
   python3 scripts/reviewer-plan/collect-operations.py \
     first.log reopen.log "$GUEST/REVIEWER_PLAN.json" "$GUEST/config/artifacts.sha256"
   ```

## Evaluation log

- Verified the separate Breed checkout matched the remote tip `25851b3`.
  Checked live status, the native container inventory and volume metadata.
  Only the installed application software was copied from the status
  service. No live journal was mounted. The credential inventory used the
  separately selected existing volume and pinned CLI. Both checks returned
  `NO_LOCAL_LOGIN` or the equivalent CLI diagnostic.
- On the first test pair the installed alpha MCP service and Pilot already
  agreed across reboot. Added immutable artifact checks, guest-only guards
  and structured validation. Repeated both boots with a fresh test disk.
  The final MCP JAR SHA-256 was
  `a7bb2e41dc156ef68373d2899d4fd6e32142e18e7b513335564f4d52e530b4fb`.
  The installed MCP Runner JAR SHA-256 was
  `ffce03eb268e6ef1bf4ede38e1052c030dcde9c9c7650805fd4b4434dfc4762e`.
- The shell's default compiler was Java 8. Selected the JDK 21 toolchain
  explicitly. Two valid public-key configurations passed with LF and CRLF.
  Eight checks rejected repeated, wrong-type or malformed keys, incorrect
  state paths and mission bindings, duplicate fields, existing authority
  settings and an existing destination. Staging with the two public
  rehearsal keys reproduced the input file byte for byte.
- The guest used one CPU equivalent per active test group, 1 GiB RAM,
  zero swap and 256 tasks. The operations group peaked at 189095936
  bytes and 75 tasks on the first boot, 122798080 bytes and 35 tasks
  on the second. No OOM kill or PID-limit hit occurred. These are tested
  example bounds. They are not a capacity estimate for a live model turn.
- The collector checked the tool inventory, structured and textual
  responses, Pilot observations, journal equality, limits, termination and
  completion. It rejected 14 altered consoles. Reviewed the sanitized JSON
  and compared the installed test scripts with the source files.

The actual deployment still needs the operator's login, two independently
confirmed public keys, model and instructions, permitted provider routing,
and a verified runtime with equivalent limits and a controlled state
cutover. The resource test exercises a supervisor with a synthetic
workload. It does not configure the live Docker service or certify a
production deadline. Keep the existing mission and all pending claims
under the current authority until the cutover is approved.
