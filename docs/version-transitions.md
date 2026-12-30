# Local managed mission version transitions

P4 adds a library composition for an explicitly approved compatible switch of
one already managed mission. It does not activate itself, change defaults or
install/stop services. There is no new implicit pilot/MCP switch command.
Existing new-mission bootstrap/default selection and legacy/M1 formats remain.
The first slice conservatively refuses any latest REJECTED dispatch outcome,
even if a supplemental closure exists; reconcile through the existing Owner
workflow before proposing a switch. It does not infer a provider outcome.

## Authority and effect order

`ManagedTransitionController` composes a `ManagedControl`, an explicitly
provisioned private `TransitionRoot`, the runner's `ManagedTransitionSource`,
trusted local `TransitionCompatibility` and `TransitionDrainAuthority` adapters,
`TransitionOwnerAuthority`, and (for REQUIRED) `ManagedTransitionArchive`.
`ManagedPilotTransitions` constructs the source namespace and Ownerauthority from
the unchanged retained profile. The generic component API requires an explicit
namespace and Ownerkey policy from its trusted embedding; unsigned mode is an
explicit null key and cannot override a signed source policy. Original catalog,
repository/workspace, config/tool/archive roots and every retained transition/
capture root stay protected from agent workspaces.
The caller is the authenticated local operator; these are not agent tools.
The configured managed release authority must independently approve and fully
verify the actual executing target artifact closure, with MANAGED_SWITCH
profile. Source commits, SemVer, profile declarations and caller flags do not
certify a release pair.

No production adapter supplies an affirmative compatibility or drain default.
The host integration must provide evidence of actual directed source/target
reader and writer compatibility on these exact journal bytes, tool closures
and sterile containment, and target-scoped scheduler/service/child/callback
isolation. If it cannot establish those facts, it must refuse, before effects.
`TransitionSource.inspect` uses the real pure journal decoder and kernel encoder;
it does not instantiate a store, invoke a provider or replay through a second
engine. Synthetic adapters in tests attest no real artifact or host capability.
Wiring these native host adapters and actual release-pair certification remain
operational prerequisites, not delivered runtime proofs.

The local caller first calls `prepare` (same-release read-only no-op), or
`propose` for an explicitly different target. Its frozen template and `reviewInputs`
are Owner-local review material: keep all real data, paths, hashes, profiles and
receipts out of model/AI transports. An external Owner signer uses
`TransitionOwnerAuthority.signingBytes`; signed mode must use the unchanged
retained profile's human key, not a verifier/model/caller-supplied replacement.
Unsigned mode is restricted to the pre-existing authenticated private local
Owner namespace. Proposal creation is not approval. `apply` verifies the exact
grant, artifacts and proofs before entering admission → producer → journal
exclusions. No catalog/probe/process work belongs inside those exclusions.
The source's capture lock is released before acquiring the target capture lock.

The source snapshot, profile, selection references and proofs are retained before
a new-format fence replaces the existing single `active` value. Both old and
new ordinary writers refuse that fence. The known strict predecessor reader
also refuses Ready2 after lock loss. A complete Ready2 publication commits the
binding and admits its target generation together. Step callbacks and ACK files
are observations, never a second selector. A missing ACK after a legitimate
subsequent write does not restore the old journal or repeat the switch.

After the durable fence recovery is forward-only to the same exact approved
transition. `resume` uses retained inputs; missing/corrupt original evidence
blocks it. Before retention is complete, the original frozen proposal can be
retried; missing proposal bytes are not reconstructed from model output.
A changed H before fence requires a fresh proposal/approval. A different target,
legacy adoption, policy change, journal transformation, automatic old-writer
fallback and backup restoration are outside this compatible path. A reverse
version label requires a fresh compatible directed switch and higher generation.
`prepare` returns Unchanged for the same release; there is no allocation or
counter reset. The lower-level `propose` accepts only a different target.

## History and REQUIRED capture

Original BirthPlan/P0/genesis, lock identities and historical provenance remain.
The next generation's current writer is distinct from the actual producer of
unchanged journal bytes and their historical selection. Historical references
never authorize a new claim. Normal selection IDs remain unique across all
generations and write/Owner budgets remain cumulative.

Every REQUIRED transition uses a fresh empty private local floor2 capture root,
with its own installation identity and root-qualified registration. Only
stateRoot/installationId may differ from the source configuration; all semantic
fields including destination, classification, tools, recipients and limits
are compared and frozen in the proposal. Each floor2 open/write/history read
and subsequent switch checks the current config against that retained complete
semantic seal, so changed destination/limits cannot become a new source policy.
The inherited gen1 policy hash covers only its original field set; P4 does not
invent a retrospective complete birth-time config seal. The first P4 proposal
freezes the full current declaration for subsequent activations. The archive destination can remain a
local directory or an explicitly configured NAS declaration. Switching never
opens it, encrypts or transfers data.

The transition enrollment and committed baseline preserve four separate roles:
previous active binding, actual payload producer, checkpoint actor, target
activation. The original shared root receives no new-format generation records.
Historical export eligibility uses immutable activation/enrollment/seed proof,
not the now-changed live marker. `ManagedCaptureHistory` is read-only and creates
no store/lock state. Export/encryption/delivery approvals remain separate.

## Bounds and verification limits

At most eight charged transitions per mission and 128 missions are supported;
even an orphan attempt counts. The selected transition root remains fixed after activation; moving/replacing it
is unsupported in this slice. The transition root caps retained bytes at
96 MiB/1024 entries per attempt, with bounded pending slots and no cleanup.
Old control-home/runtime scratch budgets are checked before fence. Before fence,
total/per-mission capture limits and aggregate bytes must accommodate inherited
charges, all eight approved seed attempts, retained unused Owner reserves and
enrollment/marker metadata; known shortage refuses without fencing. Historical
selections retain original payloads in place with at most sixteen bounded index
chunks; only the last selection is additionally copied. Normal 64-write,
1024-selection and four-Owner budgets are never reset by generation. Capture
lineage carries previous slot/Owner/byte charges and has a 512-MiB per-mission
aggregate ceiling. Tighter configured limits win. Logical reservations guarantee
no physical free space or recovery progress after disk/I/O failure.

The named `:archive:managedTransitionTest` uses invented in-process fixtures and
fake compatibility/drain/artifact authorities, never pilot(), a CLI, external
probe/provider/cipher, real missions or delivery. It covers the hash dependency
order, no-write multi-switch provenance, publication/capture interruptions,
signature scope, history, bounds and unrelated old-root writers. Characterized
predecessor code excerpts are not an old installed runtime test. Native Windows,
Docker, sterile-probe containment, actual release pairs/classpaths, supervisor
integration, multiprocess/powerloss/E2E, NAS/restore and RPO/RTO remain unverified.
The existing Windows host refusal remains before managed root mutation.
