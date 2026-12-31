# Optional local archive provenance

P5 reuses the existing default CAS and compatible current-journal P4 transition
for rollback. No rollback engine, backward journal copy or quota reset is added.
A reverse release label needs a fresh directed P4 proposal, current H and higher
generation. Default changes affect future unreserved requests only.

`ProvenanceRequest.legacy` describes one explicitly selected opaque file with a
local declared version or unknown. It never needs a catalog/managed runtime and
never decodes a journal. Inventory's managed1/2 header hints remain unvalidated.
`ManagedCaptureHistory.provenance` instead obtains an immutable committed capture
through the existing readonly validator. Its required ManagedProvenanceBoundary
comes from trusted retained-profile embedding, not defaults. ManagedPilotProvenance
supplies that embedding for Pilot profiles. Normal producer R/g and all four
transition-baseline roles remain distinct; absent normal Selection IDs stay absent.

An optional canonical original manifest must hash to the actual captured producer
R. Its sourceCommit is a declaration in that bound manifest, not proof of a build,
source authenticity, executing image or compatible release pair. Missing input
is SOURCE_UNRESOLVED; supplied malformed/wrong-R input refuses this optional
request. Opaque M1 rescue remains available independently.

The metadata document has a closed bounded codec and no execution authority.
Parsing a document cannot create a validated ProvenanceRequest. No raw profiles,
instructions, grants, keys, secret values or new absolute paths are exported.
All real values stay local: never forward records, IDs, hashes, paths or reports
to models, prompts, MCP or other AI transports.

ProvenanceReporter writes only to an explicit existing private local directory
outside its known source/control/runtime/history/catalog/repository/workspace/
config/spool/tool/destination roots. It returns a fixed status. One stable zero-
byte lock, eight deterministic pending slots and one canonical provenance.bin
are allowed (ten names/589824 bytes, below16entries/1MiB). Unknown names,
multilinks, symlinks, foreign canonical and oversize inputs fail closed.
Nonblocking OS+JVM exclusion owns recheck/reserve/stage/force/promotion/readback.
An initializing loser may create the one already-accounted fixed lock, but no
report reservation outside ownership. No cleanup or random retries occur.
Matching old pending/canonical data is forced again before promotion/READY;
forceRecord never opens the zero-byte held lock as data. This does not certify
native directory-fsync/powerloss/Windows or hostile same-owner namespace safety.

A complete report grants no export rights. Explicitly add it as an ordinary M1
selected file/root, count it against existing limits and obtain a fresh selection
hash/content/coordination approval. Existing M2 worker two-file selections/intents,
ArchiveManifest1 keys and strict indexed Restore are unchanged. Restore preserves
evidence bytes; it never installs a release or changes/starts a mission. Local or
NAS destinations stay configurable declarations and are not opened by reporting.

`describe-switch` only describes MANAGED_SWITCH distribution metadata using the
existing release service and quiet launchers. It does not activate or switch.
The Docker source patch adds only archive/archive-runner/versions COPY closure;
no image/CI/provider/runtime claim follows. Named local Gradle artifact inspection
is code-closure evidence, not native execution or deployment.

Tests use invented files/keys/manifests and in-process fake decryption. No actual
CLI/bootstrap, provider/cipher/probe, image, live mission, E2E or NAS transfer is
part of those tasks. Existing P4 host/Windows/actual-pair/drain/containment limits,
fixed transition root, conservative REJECTED-readiness and gen1 partial policyhash
remain. This source/component delivery is not full operational #78 completion.
