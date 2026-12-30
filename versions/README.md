# Verified parallel local releases — #78 P1

P1 imports **explicitly selected local Gradle pilot distributions** into a separate
private release catalog. It hashes every payload file, binds all metadata into a
canonical manifest, and publishes a complete sealed directory under the manifest's
SHA-256 ID. It has no runner, provider, archive or network dependency, and adds no
third-party library beyond the existing Kotlin/annotations runtime.
It never starts a release, writes a mission/default/configuration, selects a runner,
or enables managed missions. #78 P2/P3/P4 and their approved gates remain separate.

The existing Gradle `:pilot:installDist` is still the producer. This module reuses
that bin/lib layout and the existing staging→version directory pattern from
`scripts/setup-local-pilot.sh`, adding one shared JVM import/verification contract.
There is no second build/download pipeline. Existing setup scripts/installations
remain **legacy, unchanged and unverified by P1**; executable existence in an old
commit-named directory is not a content receipt. No automatic adoption or rewrite
of those directories occurs. Docker is not a supported producer in this slice;
its module/classpath closure remains a later explicitly gated packaging correction.

**Never send real mission/research data, paths, configurations, inventories, logs or
manifests to AI systems.** P1 accepts only local code-distribution bin/lib files,
not journals, credentials, worktrees, user profiles or mission configurations.
Operate locally without an AI-connected shell. No real data or installation was
used for development/tests. Examples below are local operating templates, not an
authorization for any current installation, E2E, NAS, push/PR/CI or live mission.

## Release identity and approval

`describe` inventories the **entire** explicitly supplied Gradle distribution root.
Only `bin/pilot`, `bin/pilot.bat` and direct `lib/*.jar` payload paths are accepted;
only the `bin` and `lib` directories may exist. Both entrypoints and exactly one
versioned jar for each current project component are required: core, workflow,
runner, reply, codex, claude, copilot, pilot, archive and archive-runner. Every
additional runtime jar must also be present in the complete file list. Unexpected
files/directories, missing entries, links (including Linux hardlinks), unsafe
portable names, reserved Windows device names, ADS/backslash/traversal, trailing
dots and case aliases are refused. No general unzip or recursive arbitrary import.

The strict canonical ASCII manifest records all relative payload paths, sizes,
SHA-256 hashes and executable modes, exact declared source commit/label, target
OS/architecture, Java21 minimum, producer and declared legacy journal reader/writer
capabilities. Its digest covers **all** those bytes; the manifest does not contain
its own hash. Label/source commit alone is not release identity. The manifest is
stored beside the installed payload, excluded from its own file list; ready marker
binds its full digest. Parser re-encodes and compares exact bytes, rejecting
unknown/reordered/duplicate declarations and unsupported profile changes.

The profile is explicitly `legacy-unmanaged`: declared reader1–8/writer8 is not a
functional or semantic compatibility certificate, native runtime proof, signature,
managed admission permit or migration authority. Hashing named jars does not audit
their code/classpath behavior. A trusted build and the **independently approved
expected manifest digest** establish the import authorization. Merely copying the
adjacent `release.sha256` from an untrusted source is not independent approval.
Review generated manifest and distribution provenance locally before import; never
send it to AI. A changed label, dependency or metadata changes release ID.

## Supported filesystem profile

The working adapter is native Linux with SecureDirectoryStream across every
ancestor, file identity/change checks, private owner directories, POSIX modes,
single-link regular files and local persistent catalog. Unknown OS/providers,
nonlocal known NFS/SMB/FUSE and tmpfs/ramfs profiles are refused. Production rejects
catalogs under Java temp or `/var/tmp`; synthetic tests explicitly exercise their
own disposable profile. No public CLI flag can enable that synthetic test bypass.

Native Windows import/verification is **unsupported and fails closed before catalog
mutation**. Portable manifest/namespace rules, a PowerShell quiet entrypoint and
negative capability checks are not a native Windows handle/ACL/rename/lock proof.
The Windows objective in #78 remains open; this is an intermediate P1 delivery,
not a blanket inheritance of #77's exception. No native Windows backend/library or
weaker fallback was added. A future adapter needs pinned official API/dependency/
license/packaging evidence and actual native synthetic component checks.

JDK21 documents [secure relative directory operations](https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/nio/file/SecureDirectoryStream.html),
whose support depends on the provider; [ACL mappings](https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/nio/file/attribute/AclFileAttributeView.html)
are implementation dependent. Neither a DOS readonly bit nor pathname existence
checks establish the missing profile.

## Staging, publication and retained failures

Before creating a stage, verify the approved manifest digest, platform/layout,
complete source tree, payload hashes, source entrypoint mode and disjoint roots.
An explicit private persistent catalog root must already exist, mode0700, with
`.breed-versions-id` containing the exact independently chosen UUID plus newline.
There are no guessed home/XDG roots, implicit catalog initialization or downloads.
The command's `--local-persistent-confirmed` and API's corresponding boolean are
an Owner attestation, not proof by marker. Do not mount remote filesystems inside
this dedicated namespace. Source/report/catalog must be separate, canonical,
non-symlinked locations. Use a catalog dedicated to this tool.

An OS lock and JVM handle guard serialize this tool's writers before opening a
possibly locked inode a second time. No mission lock participates. Bytes are copied
into independent new files under same-root `staging-UUID`, never materialized by
source hardlinks. Each file is synced, manifest/ready written, payload and control
files sealed0400 (Unix entrypoint0500), directories0500. Re-read all content, modes,
ownership and exact tree; source is fully revalidated again before publication.
The source is never modified. No artifact is executed to test it.

Publication uses a retained parent-relative `SecureDirectoryStream.move` on the
same catalog filesystem, under the catalog lock after an explicit target absence
check. **The move itself has replacement semantics**: it is not a portable
rename-no-replace primitive. The no-overwrite contract depends on this private
Owner-controlled namespace and all legitimate writers using the same stable lock;
it does not protect against a hostile/uncooperative process with the same OS Owner
or administrator. The API refuses existing/foreign targets before moving; no
`ATOMIC_MOVE` is mistaken for a no-replace guarantee. Failed stages are retained.
No weaker copy fallback, overwrite, automatic deletion or cleanup is performed.

A complete but lost acknowledgment is possible after publication. Return code36
means publication uncertain: preserve artifacts and `verify`/repeat exact approved
import. Existing release IDs are accepted only after the **entire installed tree**,
manifest/ready, hashes, ownership and readonly modes are revalidated. A missing,
modified, extra or writable file blocks; there is no repair/unseal/adopt operation.
Older versions remain untouched. Consumers can verify without original source.

Readonly is an adapter/trusted-Owner invariant, not an OS immutability bit against
the Owner. Private storage permissions are required; do not grant role access to
catalog controls or write access to releases. File fsync and atomic directory rename
support the tested process-interruption profile. Directory fsync, power-loss,
multi-host/cross-process native lock proof and hostile mount changes are unproved.

## Local command templates

Java21+ and provisioned build dependencies are prerequisites. Building distributions
is separate from importing them; imports never build or download. `:versions:installDist`
produces quiet tools in `versions/build/install/versions/bin`. Do not use Gradle run,
an IDE run or a model-connected shell for real local operations. The quiet wrappers
suppress stdout/stderr and Java option injection; the local OS/supervisor can still
observe arguments. Use verified local JVM/PATH policy. No whole CLI bootstrap was
run as part of the component tests.

Precreate a fresh private report directory separate from the distribution/catalog.
Declare only the source commit actually used by the trusted local build:

```text
breed-versions describe --source GRADLE_DIST --commit SOURCE_COMMIT --label LABEL --os LINUX --arch AMD64 --report PRIVATE_FRESH_REPORT
breed-versions import --source GRADLE_DIST --manifest PRIVATE_FRESH_REPORT/release.manifest --approved INDEPENDENTLY_APPROVED_MANIFEST_SHA256 --catalog PRIVATE_LOCAL_CATALOG --catalog-id UUID --local-persistent-confirmed
breed-versions verify --catalog PRIVATE_LOCAL_CATALOG --catalog-id UUID --release MANIFEST_SHA256 --local-persistent-confirmed
```

`describe` writes create-only `release.manifest` and `release.sha256`, never a console
inventory. Neither command accepts a default/mission/run/switch action. `verify`
may create/open the dedicated `.install.lock`; it does not rewrite a release.
Reports and interrupted stages stay local; no automatic deletion/retention manager.

Limits:4096 payload files,256MiB per file,1GiB payload,2MiB manifest, depth8/path240
portable namespace, default4GiB retained catalog bytes and256 top entries (explicit
API may lower limits; fixed maxima bound overrides). Retained stages count toward
capacity; all regular link entries count conservatively. Raw manifest size is checked
before copying or hashing. Root-entry budget reserves both the first lockfile and
each new stage/final slot before creation; exact reuse needs no new slot. Full catalog blocks new
imports without invalidating existing verified releases. Hashing/revalidation passes
cause bounded repeated I/O; no whole distribution is buffered in memory. Quiet
launcher heap256MiB/two active processors. No guarantee against unrelated disk use.

Exit0 success/exact verified reuse;20 input;30 unsupported;31 unsafe path/profile;
32 changed;33 capacity;34 conflict/integrity;35 busy;36 uncertain publication;
37 interrupted;38 fixed I/O failure. Unknown syntax never launches another process.

## Focused evidence

`:versions:versionsTest` uses invented temporary distributions, fake nonexecuted jar
and script bytes, deterministic fault checkpoints, fake targetOS capability denial,
threaded catalog contention and in-process CLI calls. These prove domain ordering,
content closure, retention and the supported local adapter profile; no actual pilot,
provider, installed release, JVM CLI bootstrap, Docker, real-data inventory, E2E,
NAS or CI is run. Existing source modules/journal/mission configs are unchanged.
The initial red normal-publication test exposed path-based move failure on a sealed
stage; retained-parent handle publication corrected that case. No native Windows,
bootstrapped or complete application acceptance is claimed by passing these tests.


Managed new-mission profile2 and additive P2+P3 integration are documented in [managed missions](../docs/managed-missions.md). Profile1 remains legacy-unmanaged; managed declaration alone does not grant execution.
