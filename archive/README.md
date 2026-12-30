# Breed Archive — M1.1 local inventory

M1.1 locates legacy mission configurations, journals and explicitly named evidence.
It is a read-only inventory and dry-run, not a backup or a consistent snapshot.
There is no import, delivery, restore, automatic registration or continuous worker yet.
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
gradle --offline :archive:archiveTest :archive-cli:archiveCliTest
gradle --offline :archive-cli:installDist
```

These two named tests use only temporary, explicitly created synthetic sources.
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
