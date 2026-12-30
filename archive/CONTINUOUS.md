# Continuous local capture (M2)

M2 is opt-in and additive. `:archive` owns the private registry/outbox and bounded
worker. `:archive-runner` adapts its byte-oriented capture contract to Runner;
`:pilot` supplies that adapter only when `BREED_ARCHIVE_CONTINUOUS_CONFIG` names
an explicit machine-local properties file. `:archive-cli` still depends only on
`:archive`. M1 rescue remains standalone and does not load an installed runner.
No external dependency, daemon, provider call or network library is added.

**Real mission/research content, paths, manifests, diagnostics and reports must
never be sent to AI systems.** Configure and operate these commands yourself in
an offline local console. No real data was used to develop or review this slice.
The commands here are templates, not permission for E2E or NAS transfers.

## Activation and compatibility

Use a separately installed new version for future missions; do not replace a
binary/classpath in use. The operator sets the explicit environment variable
only for that new installation. No installation or running mission is modified
by this source change. Rolling updates and mission-scoped runner-version pinning
belong to #78; they are not implemented here.

With the variable absent, the old FileMissionStore path stays active. With it
present, a previously absent runtime directory under the configured mission root
is registered automatically with a stable UUID. An enrollment intent is persisted
before directory creation, then a staged private directory with a complete
`.breed-capture-required` marker is moved into place without replacement. A
completion receipt follows. Interrupted enrollment is recoverable using the same
registry identity; inconsistent identities block opening.

An existing unregistered runtime directory, even an empty one, remains legacy:
it is not enrolled, its files are unchanged, and the adapter emits a fixed
coverage-gap notice. Do not precreate a new mission's runtime directory. A missing
or invalid global config/registry never activates a legacy fallback. In configured
mode, registry membership is authoritative even when a runtime marker is missing.
The updated two-argument FileMissionStore refuses a marked enrolled runtime without
its capture capability. Old uninstrumented binaries cannot enforce that marker;
removing all enrollment evidence and bypassing configured mode is not prevented.
This is no substitute for #78's version routing or owner-controlled launch policy.

## Private local setup

Prepare separate owner-only directories (Linux mode 0700):

- A persistent **local** state root containing `.breed-continuous-id`, whose sole
  value is a newly generated installation UUID. It must not be a temporary path,
  NAS, tmpfs, FUSE, or symlinked path. The root is registry and plaintext outbox.
- A dedicated private local mission root (known NFS/SMB/FUSE profiles are rejected). Desired runtime directories are absent.
- The persistent local M1 spool with its existing `.breed-spool-id` marker.
- A fresh private report directory for each report. Keep configuration, recipients,
  state, runtime, spool, tool and archive destination separate. The M2 state root
  cannot contain or be inside any of those configured locations. Mission root must
  also be disjoint from spool, declared/actual destination and control files,
  irrespective of the independent M1 inventory roots. Comparisons normalize paths
  and reject both ancestor and descendant overlaps before enrollment.

A dedicated spool prevents unrelated producers from bypassing the worker's byte
accounting. Owner-controlled ancestors and namespace are required; this is not a
sandbox against another program running as the same owner. Prefer an encrypted
local filesystem. The outbox deliberately retains original plaintext before
content approval, including potentially sensitive data. It is operative recovery
storage, not an approved archive. No automatic deletion or cleanup is performed.

Create the machine-local configuration outside those directories. Relative paths
resolve against its own file. Properties follows the existing UTF-8 Reader syntax,
including escaping of backslashes on Windows. Example with invented relative paths:

```properties
schema=1
stateRoot=private-state
installationId=11111111-1111-1111-1111-111111111111
missionRoot=private-missions
archiveConfig=archive.properties
localPersistentConfirmed=true
classification=UNKNOWN
classificationReason=Owner will classify and review each captured selection locally
breedVersion=unknown
maxRegistrations=128
maxCaptures=4096
maxCapturesPerMission=1024
maxStoredBytes=1073741824
maxSnapshotBytes=16777216
maxSpoolBytes=1073741824
maxArchiveAttempts=3
```

`archiveConfig` is the existing strict M1 configuration described in [README](README.md):
explicit roots, age v1.4.0 executable/hash, recipient file/hash, local spool/identity,
optional destination path and destination identity/retry. The worker selects only
immutable outbox images, irrespective of inventory roots. A destination can be a
local folder on this computer; NAS is optional. No destination is accessed by
opening a mission, capturing, planning approval, or reading queue status.

Classification, local identities, spool, recipients and encryption tool are bound
to the registration policy hash. Changing those for an enrolled registry blocks
reuse instead of silently reclassifying old captures. `breedVersion` is explicit
research metadata, not a runner-version selector or independently verified claim.
Do not guess it from an installed runner. Limits are enforced independently.
Windows retains M1's documented fail-closed restriction: the current JDK Windows
provider lacks the required SecureDirectoryStream/private POSIX capability. No
Windows enrollment, archival success, ACL proof or UNC E2E result is claimed.

## Capture and recovery contract

Journal format 8 and existing mission locking/serialization remain unchanged. The
optional local capability runs under the producer's existing writer lock:

1. Reconcile pending capture against the currently persisted bytes and last known
   observation before another transaction.
2. Save the complete synced candidate as a private immutable blob, its provenance
   descriptor and a numbered PREPARED record before journal replacement.
3. Run the existing journal replacement, then persist COMMITTED confirmation.

Every byte-changing persistence is captured, including claims and usage with the
same logical revision, terminal completion and owner stop. Additional
`role-settings.log` and rejected-reply files have separate capture boundaries under
their own writer locks. Their timestamps/revisions are provenance, not a claim of
one atomic multi-file snapshot. Arbitrary external files, refinements or reviews
outside those producers need explicit M1 selection; they are not watched recursively.
New registered role environments deny access to archive state, runtime/root,
configuration, recipients, tool, spool and destination using existing provider
protection capabilities. No archive bytes enter Agent.Task or role prompts.
These are configured protections, not an unexecuted provider/OS security proof.

On recovery: after-hash observed means COMMITTED; before-hash observed means
NOT_COMMITTED; neither means AMBIGUOUS and blocks. Equal hashes become NO_CHANGE,
which still anchors subsequent observations. Both committed and rejected attempts
preserve the last observed state; drift blocks rather than adopting it. A missing
supplement lock with existing pending evidence blocks recovery. Captures are not
an authority for replaying commands; use the existing mission recovery procedure.
If preparation fails, journal publication is not attempted. Failure confirming an
already replaced journal explicitly reports that publication happened and requires
recovery. Never retry a non-idempotent mission action based only on that exception.

The shared local capture lock is nonblocking, with JVM handle ownership protection
and a stable OS lock file. Mission locks never enclose encryption, delivery, worker
waiting, retries or network operations. Storage failure/capacity in mandatory local
capture blocks a new enrolled commit; a NAS outage does not. This local persistence
coupling and preapproval plaintext retention are the approved PLAN_GATE tradeoffs.
File fsync/create-only hardlinks and retained pending files support process-crash
recovery on the documented local profile. No distributed transaction or general
power-loss durability is promised; directory fsync is not implemented.

## Separate local worker and approval

Use the quiet distribution launchers from M1, not Gradle `run`, an IDE launch or a
model-connected terminal. For each registered mission obtain its UUID locally from
the private registry. Reports are create-only and contain private metadata; never
paste them into chat. Capture IDs and ordered records are in the local queue report.

```text
breed-archive --continuous-config CONTINUOUS queue-status --registration UUID --report FRESH_PRIVATE_REPORT
breed-archive --continuous-config CONTINUOUS queue-plan --registration UUID --capture UUID --report ANOTHER_FRESH_PRIVATE_REPORT
breed-archive --continuous-config CONTINUOUS queue-archive --registration UUID --capture UUID --approval LOCALLY_REVIEWED_SHA256
breed-archive --continuous-config CONTINUOUS queue-deliver --registration UUID --capture UUID
```

`queue-plan` hashes the captured image and descriptor and writes `selection.sha256`.
Before using that digest, inspect both files and the registration/configuration
**locally**, approve the exact content/classification/coverage, and confirm the
immutable selected bytes remain quiescent. Never grant approval from hash alone.
The digest binds all selection metadata, recipient set, spool and file hashes.
A worker intent also binds registration, policy/tool/recipient/spool identity and
preassigned capture/package UUIDs. Known secret patterns and original logical paths
are still checked before encryption; those checks cannot prove absence of secrets.

`queue-archive` creates at most one new encrypted package per invocation. It does
not deliver. A post-ready crash reuses the expected package only after revalidating
the actual private/persistent spool capability and marker, complete ready receipt
and ciphertext hash against the bound intent. Incomplete
attempts are retained. The configurable **lifetime** attempt cap per capture (1–5)
blocks unbounded failed copies; at the cap, stop for local operator investigation
rather than deleting/replacing attempts. There is deliberately no reset/delete
command in this slice. Global record/byte caps and per-mission caps also include
retained attempts and pending links; the worker additionally reserves the maximum
configured ciphertext budget before a new attempt. A full disk remains possible
from unrelated processes; such failure is visible and fails closed.

`queue-deliver` is separately explicit and reuses M1's checked destination identity,
create-only publication, retry and integrity contract. Recovery is repeated delivery
of the same ready package; no overwrite or deletion. Follow the owner's separate
approval requirement before real NAS delivery. CLI delivery failure returns a fixed
nonzero status, not raw diagnostics. Queue status uses only local evidence:
POLICY_BLOCKED (no verified ready package), LOCAL_READY, or DELIVERED_LOCAL_ACK.
The latter verifies the local delivery receipt; it does not re-probe the destination.
Status also lists sequence, declared revision, phase, capture preparation time,
attempt count/limit and verified ready package UUID. A blocked item with attempts at
the limit needs local investigation; POLICY_BLOCKED alone does not distinguish an
unreviewed item from a failed archival attempt.
Any PREPARED, AMBIGUOUS or NOT_COMMITTED entries remain visible; only COMMITTED
entries are eligible for archival. NO_CHANGE is explicit and not an extra revision.
There is no background automatic content approval or hidden daemon; schedule bounded
worker invocations only under a separately established local operating policy.

Exit codes: 20 input/config; 70 busy; 71 capacity; 72 conflict/recovery;
73 content approval missing; 74 fixed worker I/O/policy/integrity failure;
75 reserved rescue failure; 76 delivery not confirmed. No console data is emitted.

## Evidence and limits

Named in-process tests: `:archive:continuousTest`, `:archive-runner:archiveRunnerTest`,
`:pilot:continuousPilotTest`, `:archive-cli:archiveCliTest`. Runner tests create only
invented fixtures under an explicit `-PbreedContinuousTestRoot` on a supported local
filesystem. Helper tests never invoke pilot(), roles or provider CLIs. Worker tests
use a fake cipher/delivery callback to test orchestration; M1's real age adapter and
delivery/restore component checks retain their own separate evidence.

No application/E2E, CI/push, real inventory, real mission access, NAS transfer,
separate-system restore, native Windows acceptance or RPO/RTO measurement was run.
Those operational/host proofs still require owner authorization. Local unit recovery
checks are not OS-crash or complete-application evidence. Unknown/uncontrolled writer
coverage, pending policy approval and offline delivery remain explicit gaps. A local
archive on the same drive cannot survive loss of that drive.
