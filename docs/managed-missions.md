# Managed new missions (Breed #78 P2+P3)

This additive component pins **new** missions to a reviewed installed release and an immutable effective policy. Existing missions, installed releases, legacy archive registries and active services are never adopted or modified. Switching an existing binding, migration and rollback remain P4.

The local operation is explicit: verify the approved release/profile, reserve an idempotent request and bounded resources, stage a complete managed journal, publish the nonempty runtime, complete optional managed enrollment and confirm its initial capture, then publish the sole Active/READY binding. A physically published runtime before READY is unconfirmed retained initialization. The current process must already be the selected installed release; creation never silently launches or relabels another release. No ordinary execution or archive export is allowed there. Archive REQUIRED never falls back to OFF.

## Components and trust

`versions.ManagedControl` owns private binding/default records, resource reservations and shared/exclusive admission leases. `runner.ManagedJournal` wraps the unchanged inner v8 codec with a header old readers reject. `FileMissionStore` refuses managed paths before directory initialization unless given a live managed context, validates the bound genesis before exposing mutation methods, and rechecks that context at each transaction/callback. `archive.ManagedContinuousStore` owns a **new separate registry** whose format marker old #77 allocators reject. `archive.runner.ManagedMissionFactory` composes the birth/session operation. It neither launches a release nor owns a provider. Pilot supplies the bounded policy/choice adapter.

The release manifest has a distinct managed profile2. Legacy profile1 bytes and capabilities remain unchanged. The managed closure must include `versions` as well as the existing modules, all bin/lib hashes and an independently approved digest. `describe-managed` prepares the local proposal through the existing versions command; it does not build, approve, install or launch it. `CatalogReleaseAuthority` revalidates the installed full tree and approval allowlist. Birth/recovery and execution additionally require the exact installed JAR classpath, the matching own JAR, Java21 and a narrow VM-argument allowlist. A declared manifest alone proves no executable delivery. An embedding's `ManagedReleaseAuthority` is a trusted local verification capability, never an agent assertion.

Keep control, managed-runtime, release-catalog, outbox, spool, repository and role-workspace roots disjoint. They must be private, explicitly selected local supported storage; no home, installation or mission discovery is performed. Provision only empty roots. Root IDs and the exact fixed profile are immutable observations. Only the final complete Active record selects execution; an envelope origin, marker, capture or phase label does not select a release. Initial H0 remains historical after later legitimate writes.

The supported filesystem contract is Linux with secure no-follow directory handles, private owner namespace and verified OS locks. All legitimate writers cooperate with the stable locks. An equal-permission hostile Owner/admin is outside this guarantee. Native Windows and Docker operation remain unsupported/unverified; no permission, lock, containment, process-drain, power-loss or whole-application proof is inherited from P1/#77.

## Local operator integration

Opt in with a separate local Pilot configuration containing:

| Setting | Meaning |
| --- | --- |
| `managedControlRoot`, `managedControlId` | New private control root and UUID |
| `managedMissionRoot`, `managedMissionRootId` | New dedicated runtime parent and UUID |
| `managedMissionId` | New mission UUID, direct child of that parent |
| `runtimeDirectory` | Exactly that direct UUID child |
| `managedCatalogRoot`, `managedCatalogId` | Existing P1 catalog and its UUID |
| `managedApprovedReleases` | Comma-separated independently approved managed release digests |
| `managedRelease` | Optional explicit release; otherwise resolve approved default once |
| `managedArchive` | Explicit `OFF` or `REQUIRED` |
| `managedArchiveConfig` | Required only for REQUIRED; explicit #77-style local configuration for the **new** registry |
| `managedLocalPersistentConfirmed` | Explicit local persistent storage attestation |

Normal mission/execution, public authority, role-limit, instruction and executable settings still apply. The effective profile retains resolved paths, public policy/authority, bounded instruction bytes and executable hashes, not secret values. Model/provider/effort choices and their reason remain per-dispatch inputs, checked against existing role limits; the existing one-turn above-limit restriction, including its signed-mode prohibition, is preserved.

Owner-local commands are `pilot CONFIG managed-provision`, `managed-default RELEASE EXPECTED_PREVIOUS_DIGEST_OR_NONE`, and `managed-create REQUEST_UUID`. Retry the **same request UUID** with the same mission/profile; it stays bound to its first resolved release/default receipt. A conflict or incomplete plan is recovery-required, never a new default lookup or foreign-path adoption. Provisioning is not automatic recovery after a failed partial provision. Calling these commands against real infrastructure requires the operator's separate authorization; they are not run by the tests or this implementation assignment.

For READY missions the existing Pilot run/human commands use the bound context. `status` and `wake-at` decode read-only without initializing a store. Owner stop/recovery uses the retained known-good policy/auth/codec instead of a drifted caller's execution settings. Missing or corrupt authority/codec remains recovery-required. Stop does not prove child processes ended or undo external effects. MCP and Lab direct stores explicitly refuse managed paths until a guarded integration is supplied. No new AI tools expose control records, journals, inventories or archive metadata.

A trusted library can use `ManagedMissionFactory.create`, then `open(...).use { session -> ... }`; the session owns admission until all synchronous outcome and supplemental callbacks finish. Use its store, context-bound frozen choices and rejected-reply sink together. Never retain a store/callback after closing the session. Provider execution holds shared admission and the existing turn handle, with producer/journal/supplemental/capture locks released. Short write boundaries reacquire in admission → producer → appropriate writer → capture order. No catalog lock is acquired there.

## Recovery and resource limits

The birth has one stage and one journal lock inode. A durable private birth receipt binds admission/producer/journal Linux lock identities before enrollment; READY retains those identities. Missing/replaced lock files fail closed, including same-JVM shared reuse, and are not recreated after READY. Incomplete payloads stay in bounded sibling scratch, complete verified files alone are promoted. Every managed capture reserves its sequence before blob/descriptor/Prepared publication. Reserved and abandoned sequences are never reused; a corrupt published Prepared record blocks, and cannot be hidden by choosing another capture. Before READY, even a COMMITTED initial capture is `BOOTSTRAP_PENDING` to the worker. After READY, the existing explicit content approval/encryption/delivery boundaries remain required. The archive destination remains configurable, including a localhost folder; provisioning/capture grants no transfer authorization.

Canonical and pending request identities consume the birth quota even if their mission home was never created. Fixed setup metadata has a separate1MiB control/4KiB runtime allowance before reserving per-mission quotas. Selection is immutable before turnlock/claim. One outer journal commit contains the inner claim/STARTED, selection reference and producing context. A lost claim acknowledgement never causes automatic provider relaunch. Readable rejected text reuses the legacy description and is retained privately as `.txt`, after a bounded real-codec precheck. Required capture is enforced from the immutable plan even at direct store/recovery boundaries; a null adapter cannot downgrade it. Required rejected-output sources and before/after anchors are persisted before the outcome; every later shared caller reconciles or blocks pending required evidence before another effect. Supplemental recovery never guesses a missing report or clears a claim.

This initial implementation deliberately lowers the wire ceilings: managed journal/report images are at most **1MiB**, retained profiles **512KiB**, and each instruction **192KiB**. These bounds keep simultaneous codec/capture buffers below the plan ceiling. Limits otherwise remain finite: at most128 retained births,1024 selection attempts and64 normal payload attempts per mission, with four separate Owner recovery payload/capture attempts. Orphans and failed scratch writes stay charged. Ordinary work cannot consume the Owner reserve. Exhaustion blocks; it neither deletes evidence nor promises progress against foreign disk usage. Conservative per-mission metadata/runtime/capture ceilings and pre-reservations may reject sooner than the maximum counts; they are logical budgets, not physical disk allocation or a capacity recommendation.

Metadata promotion uses the same retained-directory/cooperative-owner exclusion as P1, plus an in-lock absence check. A complete pending file is moved to its canonical name, rather than hard-linked: this preserves P1's existing single-link reader invariant without teaching source readers to accept aliases. Failed pending files remain retained. `SecureDirectoryStream.move` itself may replace; the private namespace and exclusion establish the absence prerequisite. Per-file sync is used, not a general directory-fsync/power-loss claim.

## Focused evidence

Named opt-in tasks are `:versions:managedReleaseTest`, `:archive:managedArchiveTest`, and `:pilot:managedPilotConfigurationTest`. They use invented files, fake release authority/executors and in-process storage/configuration contracts; no release fixture, Pilot CLI, provider, cipher process or delivery is launched. The archive test uses an internal disposable-root fixture capability which is unavailable through operator configuration; it is not production installation evidence. Existing P1, role-limit and M2 helper/component checks characterize preserved behavior. Historical or fake receipts never attest to an actual managed release or host.

Native multiprocess, Windows, provider/container/CLI bootstrap, process-crash/power-loss, real data, real restore/RPO/RTO, E2E and NAS transfer require separate evidence and authorization. Private implementation/review evidence stays outside Git. Human review/acceptance follows the repository policies; passing component tests does not close #78.
