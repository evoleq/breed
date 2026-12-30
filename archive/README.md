# Breed Archive — standalone local inventory and rescue

M1.1 locates legacy mission configurations, journals and explicitly named evidence.
Inventory remains a read-only dry-run, not a backup or a consistent snapshot.
M1.2 adds explicitly approved rescue into encrypted local spool packages.
There is no destination delivery, restore, automatic registration or continuous worker yet.
No agent, provider, Docker, HTTP client, or NAS client is used by these modules.

**Never send real mission/research data to an AI system.** This includes inventory
files, paths, errors, manifests, console output and screenshots. Run the program
yourself in a local terminal without an AI connection. View the results locally.
Development and review use only invented fixtures. The commands below are templates,
not an authorization to scan any particular source. No real inventory is run by an agent.

## Build and focused verification

Java 21 and the repository's Kotlin/Gradle toolchain are prerequisites. With build
dependencies provisioned locally:

```bash
gradle --offline :archive:archiveTest :archive:rescueTest :archive-cli:archiveCliTest
gradle --offline :archive-cli:installDist
```

These named tests use only temporary, explicitly created synthetic sources.
Rescue workflow tests use a fake cipher and do not claim cryptographic coverage; the
separately enabled `rescueAgeTest` checks the real local age adapter with invented bytes.
CLI tests call the command function in-process; they do not launch the application,
roles, services or transfer data. Do not run root `check`, E2E scripts, push a branch
or open a PR without the owner's separate E2E approval: existing CI also runs on push/PR.

The distribution has quiet launchers in `archive-cli/build/install/archive-cli/bin`.
Use those launchers for local data, not Gradle `run`, an IDE run configuration,
or a model-connected shell. They suppress stdout/stderr before JVM startup and remove
Java option injection variables. A process supervisor, shell transcript, OS telemetry
or user-provided JVM can still observe argv; choose an owner-controlled offline environment.

## Configure explicit roots

Create an owner-only local configuration outside the source roots. No host paths
are guessed, and there is no automatic search of home, XDG, `/data`, `/tmp`, network
mounts or Docker volumes. Authorize the intended roots locally, including referenced
runtimes outside the configuration folder. Docker volumes require a separate,
owner-authorized, read-only host inventory; this tool does not inspect Docker.

Example properties, using entirely invented relative paths:

```properties
schema=1
roots=2
root.1.path=synthetic-source
root.1.priority=0
root.1.classification=UNKNOWN
root.2.path=synthetic-volatile-source
root.2.priority=100
root.2.classification=SYNTHETIC
root.2.reason=Operator-designated invented fixture
configurationNames=pilot.properties
evidenceNames=review.txt,usage.csv
maxDepth=12
maxEntries=10000
maxFileBytes=67108864
maxTotalBytes=268435456
maxConfigBytes=65536
destination.path=local-archive
```

All paths resolve relative to the config file, using native filesystem semantics.
The optional `destination.path` declares any eventual local directory, Linux mount,
or Windows UNC target. **M1.1 never opens or creates that target.** NAS is optional.
Spool, encryption and target publication belong to M1.2/M1.3, not inventory.

Settings are strict: unknown keys/versions, empty lists and invalid limits fail.
Root indices start at 1. Roots are visited in descending priority; priority does
not assert that a directory is temporary. Classification is an explicit operator
rule with a required reason except for UNKNOWN. Supported classifications: REAL,
SYNTHETIC, HISTORICAL_COPY, EXAMPLE, UNKNOWN. Folder names do not prove classification.
Overlapping roots retain separate mission provenance; content groups use distinct paths.

Java Properties Reader semantics preserve UTF-8, continuations, Unicode escapes and
backslash escapes, consistent with `PilotConfiguration`. On Windows use forward slashes
in drive paths or doubled backslashes; a UNC value requires four initial backslashes
in the properties text. Examples of syntax only:

```properties
root.1.path=C:/Example/Private/Sources
destination.path=\\\\example-host\\example-share\\archive
```

`configurationNames` and `evidenceNames` contain explicit basenames, not glob patterns.
Every visited file counts toward the entry bound, even if it is not selected.
Only selected configurations, `mission.bin`, and selected evidence are read/hashed;
arbitrary worktree contents and credential files are not copied. The tool does not
recognize every historical layout automatically: add known configuration basenames
and roots locally; unsupported layouts remain outside its coverage.

## Run locally

On Linux, precreate a dedicated empty report directory with mode 0700, separate from
every source root, its ancestors and the config file. Do not reuse a completed report.
The directory must belong to the invoking user. Only report files are written; sources
are never opened for writing, and missing runtimes/locks are never created.

```bash
umask 077
mkdir -m 700 /example/private/report-001
/example/install/bin/breed-archive --config /example/private/archive.properties inventory --report /example/private/report-001
# Inspect the exit status locally. dry-run is an alias for the same read-only operation.
```

Exit statuses: 0 = traversal completed without recorded gaps; 10 = report written with
gaps (normal for mission inventory because activity/semantic validity are unknown);
20 = bad invocation/configuration, no report written; 30 = report safety/write failure.
JVM/bootstrap failures can produce another nonzero code. No source-specific diagnostic
is printed to a console, including on failure. Fix config/output errors locally; do not
paste them or the resulting paths into an AI conversation.

`inventory.properties` contains metadata, not raw source files; it still is sensitive.
`inventory.complete` contains its SHA-256. Only a closed, matching pair is a complete
report. Files are create-only with mode 0600; no old results are overwritten or deleted.
An interrupted run may leave partial files: preserve them and use a new report directory.
No general power-loss guarantee is claimed.

## Observations and safety limits

The report lists each configuration's project/mission, actual resolved runtime and
journal presence/hash, explicit classification/reason, content-duplicate groups retaining
source paths, and fixed-code gaps. Malformed configs, missing/unauthorized roots,
orphan journals, links, depth/entry/byte limits and changed files are visible.
Declared project/mission values are metadata, not trusted global identity. Duplicate
bytes do not imply the same mission. A journal format hint recognizes the header only;
revision, semantic validation and activity remain unknown. Unknown formats still get
hashed, not discarded. No `FileMissionStore` or pilot status command is instantiated.

All path components are opened through directory handles with NOFOLLOW_LINKS. Reads
are bounded and checked for replacement/size/mtime changes. Hashing is an observation;
it does not establish a coordinated multi-file snapshot or prove an active source was
unchanged. This inventory does not stop or lock running missions. Roots are private,
trusted operator locations; same-user malicious processes and filesystem metadata
forgery are outside the protection of a read-only inventory. Ordinary reads may update
filesystem access times; this is not a forensic no-atime guarantee.

Evidence hashing is **not secret clearance**. Raw properties and evidence contents are
never serialized to the report. Selected project/mission fields and provenance may
themselves be sensitive and remain local. Suspected/unreviewable content must not be
imported later; M1.2 requires local human approval and consistency coordination.

## Windows and unsupported filesystems

The domain, native Properties paths and quiet PowerShell launcher are portable. However,
the standard JDK Windows provider does not supply SecureDirectoryStream. This version
fails closed before reading source/config content on that provider. It does **not**
provide a complete Windows inventory or verified Windows ACL report writer. Providers
without safe directory handles return SAFE_ACCESS_UNAVAILABLE; config/report access
can therefore fail with status 20/30 before a root report can be produced.

Do not substitute `toRealPath`/attribute checks for secure handle access: concurrent
junction/reparse replacement is not contained by those checks. A native Windows handle
adapter and actual Windows verification are still required for full Windows support.
Neither Linux string tests nor the presence of a `.ps1` launcher constitute that proof.
UNC/NAS E2E and separate-host restoration remain unrun and require owner approval.

## M1.2: explicitly approved local rescue

M1 is a standalone distribution: it bundles its own Kotlin/archive jars and needs
Java 21 plus separately provisioned age, not an installed Breed runner or its journal
codec. Unknown journal formats and originating Breed versions can be preserved as
opaque original bytes; semantic validation stays explicitly unknown. Existing runner
installations and mission directories are never modified. The owner clarification in
[issue #77](https://github.com/evoleq/breed/issues/77#issuecomment-8210953450) is binding:
M2 will be additive for new missions; rolling updates and mission-scoped runner-version
pinning belong to #78 and are not implemented here.

### Provision locally, without AI or runtime downloads

Use an existing private persistent **local** spool directory, mode 0700, owned by the
invoking user, with owner-controlled ancestors. Keep it separate from source roots,
config/selection files, tooling, recipients and the eventual destination. Never choose
`/tmp`, `/var/tmp`, tmpfs, network/FUSE filesystems or a NAS for production spool.
Known temporary/remote filesystem types are rejected; an owner attestation is still
required because type names/markers cannot prove locality or durability.

Create `.breed-spool-id` there containing a locally chosen canonical UUID, mode 0600.
Do not overwrite an existing marker. Example setup in a local owner terminal only:

```bash
umask 077
mkdir -m 700 /example/private/persistent-spool
# noclobber prevents accidental replacement; replace the example UUID locally.
(set -C; printf '%s\n' '11111111-1111-1111-1111-111111111111' > /example/private/persistent-spool/.breed-spool-id)
```

Provision age **v1.4.0** from a trusted source; check the official release archive's
checksum/provenance before use, and pin the extracted executable SHA-256 in the config.
This code does not install/update age or any Breed version. It accepts native age
post-quantum recipients only, without plugins, SSH keys/agents or passphrase prompts.
A separate local recipients file contains public recipients; private decryption keys
stay in a separate protected owner store and never enter this application, its config,
manifest, spool, Git, logs or AI context. Keep an authorized private-key backup separately.

Upstream references: [age v1.4.0 release](https://github.com/FiloSottile/age/releases/tag/v1.4.0),
[release checksums](https://github.com/FiloSottile/age/releases/expanded_assets/v1.4.0),
[pinned CLI documentation](https://github.com/FiloSottile/age/blob/v1.4.0/doc/age.1),
[BSD-3-Clause license](https://github.com/FiloSottile/age/blob/v1.4.0/LICENSE).
We invoke a separately supplied executable; no age binary or cryptographic implementation
is bundled or reimplemented in these modules.

Extend the existing local `schema=1` inventory config with all required rescue settings:

```properties
spool.path=persistent-spool
spool.id=11111111-1111-1111-1111-111111111111
spool.localPersistentConfirmed=true
age.path=/example/private/tools/age
age.version=v1.4.0
age.sha256=REPLACE_WITH_VERIFIED_EXECUTABLE_SHA256
age.recipients=/example/private/keys/public-recipients.txt
age.recipients.sha256=REPLACE_WITH_EXACT_PUBLIC_RECIPIENT_FILE_SHA256
age.timeoutSeconds=60
rescue.maxFiles=128
rescue.maxFileBytes=16777216
rescue.maxTotalBytes=33554432
rescue.maxCiphertextBytes=67108864
```

Hashes are lowercase hex. All paths are relative to the config file unless absolute.
Rescue settings do not give inventory any destination-writing capability. The optional
`destination.path` may still name a localhost folder; neither inventory nor rescue
opens it. Spool and destination must be separate, even when both are local.

### Approve an exact selection while sources are coordinated and quiescent

Keep selection/config files outside source roots and spool. Select individual regular
files only, not whole worktrees. Raw Properties config files, known credential/key paths,
and matching secret patterns are denied. A neutral filename does not bypass content
checks. Automated checks cannot prove secret absence in arbitrary binary/text data:
the owner must review the exact content locally and approve its exact hash/size.
Do not approve content whose sensitivity cannot be assessed.

Each invocation requires real coordination over all selected writers for the entire
capture/recheck interval. A checkbox, lock-file absence, matching hashes, or this tool
cannot establish that coordination. Never stop/change a running mission to make the
precondition true without separate authority; defer it instead. Selection hashes from
an earlier inventory are observations, not proof of current quiescence.

Example selection schema (placeholders must be filled locally, never sent to AI):

```properties
schema=1
project=invented-project
mission=invented-mission
missionIdentity=unknown
classification=UNKNOWN
classificationReason=Operator classification still unknown
coordination.reference=Local reference to actual coordination covering all selected writers
quiescenceConfirmed=true
contentsApproved=true
spoolId=11111111-1111-1111-1111-111111111111
recipientSetSha256=REPLACE_WITH_EXACT_PUBLIC_RECIPIENT_FILE_SHA256
host=unknown
breedVersion=unknown
revision=unknown
files=1
file.1.path=source/mission.bin
file.1.bytes=REPLACE_WITH_EXACT_SIZE
file.1.sha256=REPLACE_WITH_EXACT_APPROVED_CONTENT_SHA256
gaps=1
gap.1=Selected files only; other evidence not included
```

Paths resolve relative to the selection file. The tool binds approval to the complete
set, sizes, hashes, classification/reason, coordination reference, declared gaps,
origin metadata, spool ID and recipient-file hash. It does not infer a globally stable
mission identity or the originating runner version. Preserve known source versions as
metadata; leave genuinely unknown facts unknown.

After reviewing the selection and exact contents locally, generate its canonical digest
into a fresh private local report directory; this command does not read selected source
files and grants no content approval itself:

```bash
/example/install/bin/breed-archive --config /example/private/archive.properties approval-digest --selection /example/private/selection.properties --report /example/private/approval-report
```

Read `selection.sha256` yourself locally and add its value as `approvalSha256` to the
selection file. Any relevant selection change requires a new digest and renewed local
review. `contentsApproved=false`, missing/wrong digest or unconfirmed quiescence blocks
rescue. The digest is an integrity binding within an owner-controlled workflow, not an
authentication mechanism against another process with the same user's write access.

While the confirmed coordination still holds, invoke locally:

```bash
/example/install/bin/breed-archive --config /example/private/archive.properties rescue --selection /example/private/selection.properties
```

The quiet PowerShell launcher accepts the same arguments, but the previously documented
Windows secure-handle/ACL limitation remains: Windows rescue is not available yet.
No real run is authorized merely by these examples. No outputs may be copied to AI.

### Package, spool and failure contract

The process keeps a bounded selected-byte snapshot in memory, checks its approved hashes
and known-secret patterns, and streams a versioned ZIP directly to local age stdin.
There is no plaintext ZIP staging file. The private manifest is inside encryption and
contains package/capture IDs, UTC time, provenance, selected sizes/hashes, classification,
origin metadata, approval binding, coordination claim and explicit gaps. Coverage is
always `selected-files-only`; successful rescue does not imply the complete mission was
saved. Identical content is stored once per package with multiple provenance entries.
Original journal bytes are not redacted or reconstructed; no installed decoder is used.

A new opaque UUID names each create-only `.zip.age` spool file. After encryption has
completed and its file is closed/synchronized, sources are rechecked and the entire
ciphertext is reread for size/hash equality. The opaque receipt is written/synchronized
as `.receipt-pending`, then published create-only with a same-filesystem hardlink named
`.ready`. Filesystems lacking this operation fail; replace-capable atomic rename is not
used. The retained pending receipt contains only the same opaque IDs/ciphertext size/hash.
A valid receipt has the exact `breed-archive-ready-1` format ending in `END` and must match
the ciphertext. `.zip.age` alone never denotes a completed rescue. Failed/partial files
and pending receipts are retained; there is no automatic deletion, overwrite or retry
that treats an uncertain package as complete. A new approved invocation creates a new
package and preserves prior captures. Delivery/recovery/restore are M1.3, not this CLI.
An error or process termination after hardlink publication can leave a valid ready
receipt even when no successful return was observed. A nonzero/absent result does not
prove that nothing was published. Later recovery must validate the durable receipt and
ciphertext, never overwrite it or assume it is incomplete from the exit status alone.

Ready files do not contain source paths, project/mission, manifests, approval text,
recipients or plaintext file hashes. These remain inside encryption. As with the local
runner store, no universal power-loss or distributed transaction guarantee is claimed.
Trust the private tooling/spool and their ancestors: executable-path/hardlink publication
still relies on owner-controlled locations; same-user malicious mutation is outside this
boundary. Source revalidation detects changes, not multi-file coordination. A mismatching
source, ciphertext corruption, policy failure, interruption, tool mismatch or timeout
prevents successful readiness. Local output errors return a fixed status and leave any
incomplete ciphertext for authorized inspection; no raw exceptions are printed.

Resource bounds: at most 128 files, 16 MiB per file, 32 MiB aggregate selected bytes,
64 MiB ciphertext. Lower limits may be configured. Budget includes snapshot bytes plus
transient decoding/hash/ZIP/process buffers; the launcher caps JVM heap at 256 MiB and
active processors at two. One age process at a time has a 1..120 second per-process
limit, empty inherited environment except fixed locale/Go resource settings, no PATH
plugins, bounded output and discarded bounded diagnostics. Go memory limit is a soft
limit, not an OS quota. Timeout/child termination is best effort; private local filesystem
responsiveness is assumed. The CLI starts no services and performs no runtime downloads.

Additional rescue statuses: 40 approval required; 41 policy blocked; 42 source changed;
43 tool/encryption failure; 44 invalid selection, budget, cancellation or spool failure.
Inventory status codes retain their M1.1 meanings. Inspect only fixed codes locally;
never paste real paths/diagnostics into an AI session.

### Focused synthetic verification

```bash
gradle --offline :archive:archiveTest :archive:rescueTest :archive-cli:archiveCliTest
# Explicitly provisioned pinned age test tools; no archive CLI is launched:
gradle --offline :archive:rescueAgeTest -PbreedAgeTestDirectory=/example/test-tools/age-v1.4.0
```

`rescueTest` uses fake encryption only for local workflow, manifest, deduplication,
policy, limits, corruption, interruption and create-only failure cases. Test spools are
explicitly synthetic temporary directories; production has no option to permit them.
`rescueAgeTest` separately pins the official Linux-amd64 v1.4.0 tool hashes, generates
fresh synthetic identities and tests actual encryption/decryption, tampering, tool/
recipient rejection, output bounds, timeout and silent diagnostics. It does not launch
the archive application or restore a mission. These focused adapter tests are not a
separate-host restore or an E2E proof. Native Windows, full CLI bootstrap and any E2E/
real-data run remain unexecuted and require the owner's separate authorization.
