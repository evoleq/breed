package org.evoleq.breed.versions

import java.nio.file.Path
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.UUID

/** Owns pure journal semantics and local effect-drain evidence. Never constructs a Store or provider. */
interface TransitionSource {
    /** Bound-profile namespace validation is pure and must precede all transition/capture effects. */
    fun validateNamespaces(binding: ReadyBinding, transitionRoot: Path, captureRoot: Path?)
    /** Extracted from the unchanged profile. Null means explicitly local unsigned mode. */
    fun ownerKey(binding: ReadyBinding): ByteArray?
    fun inspect(binding: ReadyBinding, journal: ByteArray): TransitionInspection
    fun drain(binding: ReadyBinding, journalHash: String): ByteArray
    fun verifyDrain(binding: ReadyBinding, journalHash: String, evidence: ByteArray)
}
class ArchiveTransitionPlan(val policy: String, val route: String, val description: ByteArray,
    val sourceMarker: ByteArray, val targetMarker: ByteArray, val sourceTail: ByteArray)
/** Narrow local capture bridge. No delivery, cipher, worker/scheduler or old-root mutation capability. */
interface TransitionArchive {
    fun validateNamespace(transitionRoot: Path)
    fun prepare(source: ReadyBinding, journal: ByteArray): ArchiveTransitionPlan
    fun recheck(template: TransitionTemplate, plan: ArchiveTransitionPlan, journal: ByteArray)
    fun complete(template: TransitionTemplate, plan: ArchiveTransitionPlan, journal: ByteArray): ByteArray
    fun validateActivated(binding: ReadyBinding, seed: ByteArray)
}

/** A signed switch has a different domain from kernel Approve/Close/Verify.
 * Unsigned mode is only for the existing authenticated local Owner namespace. */
class TransitionOwnerAuthority(humanKey: ByteArray?) {
    private val encodedHuman = humanKey?.copyOf()
    fun requirePolicy(expectedHuman: ByteArray?) {
        managedRequire(if (expectedHuman == null) encodedHuman == null else encodedHuman?.contentEquals(expectedHuman) == true, ManagedCode.DENIED)
    }
    private val human = humanKey?.let { KeyFactory.getInstance("Ed25519").generatePublic(X509EncodedKeySpec(it)) }
    fun verify(template: TransitionTemplate, grant: ByteArray) {
        ManagedFiles.decode(grant, "breed.version-transition.grant.1") { i ->
            val payload = i.boundedBytes(MANAGED_RECORD_BYTES)
            ManagedFiles.decode(payload, "breed.version-transition.owner.1") { p ->
                val fields = List(5) { p.readUTF() }
                managedRequire(fields.take(4) == listOf(template.transition.toString(), template.from, template.hash, managedHash(template.proposal())), ManagedCode.DENIED)
                managedRequire(UUID.fromString(fields[4]).toString() == fields[4], ManagedCode.DENIED)
            }
            val n = i.readInt(); managedRequire(n == if (human == null) 0 else 64, ManagedCode.DENIED)
            val signature = ByteArray(n); i.readFully(signature)
            if (human != null) {
                val verifier = Signature.getInstance("Ed25519"); verifier.initVerify(human); verifier.update(payload)
                managedRequire(verifier.verify(signature), ManagedCode.DENIED)
            }
        }
    }
    companion object {
        fun signingBytes(template: TransitionTemplate, nonce: UUID): ByteArray = transitionRecord("breed.version-transition.owner.1",
            template.transition.toString(), template.from, template.hash, managedHash(template.proposal()), nonce.toString())
        fun grant(payload: ByteArray, signature: ByteArray): ByteArray = ManagedFiles.encode("breed.version-transition.grant.1") {
            it.bytes(payload); it.writeInt(signature.size); it.write(signature)
        }
    }
}

/** Frozen bytes cross the approval boundary. Mutable caller buffers cannot change an approved template. */
class TransitionProposal internal constructor(template: TransitionTemplate, values: Map<TransitionInputKind, ByteArray>) {
    private val encoded = template.encode()
    private val originals = values.mapValues { it.value.copyOf() }
    val template get() = TransitionTemplate.decode(encoded.copyOf())
    fun proposalBytes(): ByteArray = template.proposal()
    /** Owner-local review only. No transport/model callback exists here. */
    fun reviewInputs() = originals.mapValues { it.value.copyOf() }
    internal fun inputs() = reviewInputs()
}
enum class TransitionStep { INTENT_RESERVED, EXCLUSIVE_RECHECKED, ORIGINALS_RETAINED, FENCE_PUBLISHED, SEED_COMMITTED, READY_MATERIALIZED, READY_PUBLISHED, ACK }
enum class TransitionResult { APPLIED, ALREADY_APPLIED }
sealed interface TransitionPreparation {
    data class Unchanged(val readyHash: String) : TransitionPreparation
    data class Change(val proposal: TransitionProposal) : TransitionPreparation
}

/** Forward-only composition. The single active address, not these step observations, owns authority. */
class ManagedTransitionController(private val control: ManagedControl, private val root: TransitionRoot,
    private val source: TransitionSource, private val compatibility: TransitionCompatibility,
    private val owner: TransitionOwnerAuthority, private val archive: TransitionArchive? = null,
    private val checkpoint: (TransitionStep) -> Unit = {}) {
    private val store = TransitionStore(root, control)

    /** Same target and bound frame: no allocation, new generation, grant or budget reset. */
    fun prepare(mission: UUID, target: String, transition: UUID): TransitionPreparation {
        val current = control.binding(mission) ?: throw ManagedFailure(ManagedCode.RECOVERY_REQUIRED)
        if (current.release == target) {
            control.validateRuntime(current.plan)
            return TransitionPreparation.Unchanged(managedHash(current.encode()))
        }
        return TransitionPreparation.Change(propose(mission, target, transition))
    }
    fun propose(mission: UUID, target: String, transition: UUID): TransitionProposal {
        val binding = control.binding(mission) ?: throw ManagedFailure(ManagedCode.RECOVERY_REQUIRED)
        managedRequire(binding.release != target, ManagedCode.INVALID) // Same-release no-op is a separate read-only observation.
        source.validateNamespaces(binding, root.path, null)
        archive?.validateNamespace(root.path)
        val before = control.verifyRelease(binding.release, false)
        val after = control.verifyRelease(target, true, true)
        managedRequire((archive != null) == (binding.archivePolicy != "OFF"), ManagedCode.DENIED)
        val journal = journal(binding)
        val inspection = source.inspect(binding, journal)
        val evidence = compatibility.evidence(before, after, journal.copyOf(), inspection)
        managedRequire(inspection.projection.contentEquals(evidence.sourceProjection) && evidence.sourceProjection.contentEquals(evidence.targetProjection), ManagedCode.DENIED)
        val drain = source.drain(binding, managedHash(journal))
        source.verifyDrain(binding, managedHash(journal), drain)
        val route = archive?.prepare(binding, journal) ?: off(binding)
        source.validateNamespaces(binding, root.path, route.route.takeUnless { it == "OFF" }?.let(Path::of))
        val values = linkedMapOf(
            TransitionInputKind.SOURCE_READY to binding.encode(), TransitionInputKind.PROFILE to control.profile(binding.plan),
            TransitionInputKind.JOURNAL to journal, TransitionInputKind.SOURCE_PROJECTION to evidence.sourceProjection,
            TransitionInputKind.TARGET_PROJECTION to evidence.targetProjection, TransitionInputKind.SOURCE_PROBE to evidence.sourceProbe,
            TransitionInputKind.TARGET_PROBE to evidence.targetProbe, TransitionInputKind.PAIR_CERT to evidence.pairCertificate,
            TransitionInputKind.DRAIN to drain, TransitionInputKind.SOURCE_MARKER to route.sourceMarker, TransitionInputKind.TARGET_MARKER to route.targetMarker,
            TransitionInputKind.SOURCE_TAIL to route.sourceTail, TransitionInputKind.ARCHIVE_ROUTE to route.description,
            TransitionInputKind.SELECTION_INDEX to inspection.selectionIndex, TransitionInputKind.READINESS to inspection.readiness,
            TransitionInputKind.BUDGET to budget(binding))
        inspection.selectionChunks.forEachIndexed { index, bytes -> values[TransitionInputKind.valueOf("INDEX_$index")] = bytes }
        inspection.lastSelection?.let { values[TransitionInputKind.LAST_SELECTION] = it }
        val k = TransitionTemplate(transition, root.path, root.id, binding, target, managedHash(journal), journal.size,
            inspection.revision, inspection.phase, inspection.producer, inspection.selectionId, inspection.selectionHash, inspection.selectionReady,
            binding.plan.profile, route.policy, route.route, List(8) { UUID.randomUUID() },
            values.map { (kind, bytes) -> TransitionInput(kind, bytes.size, managedHash(bytes)) })
        compatibility.recheck(k, inspection, evidence)
        validateRoots(k)
        return TransitionProposal(k, values)
    }

    /** Recovery accepts the exact originally approved proposal, never a new target or reconstructed missing journal. */
    fun apply(proposal: TransitionProposal, grant: ByteArray): TransitionResult {
        val k = proposal.template; val values = proposal.inputs(); val signed = grant.copyOf()
        validateRoots(k); owner.requirePolicy(source.ownerKey(k.source)); owner.verify(k, signed)
        val observedAtEntry = ManagedFiles.read(control.home(k.source.plan.mission).resolve("active"))
        if (ManagedFiles.magic(observedAtEntry) == "breed-managed-ready-2") {
            val observed = requireNotNull(control.binding(k.source.plan.mission))
            if (observed.activation?.transition == k.transition) {
                managedRequire(observed.activation.template == k.hash && store.get(k, "grant").contentEquals(signed))
                return TransitionResult.ALREADY_APPLIED // Current H may already legitimately differ.
            }
            if (observed.generation > k.generation) throw ManagedFailure(ManagedCode.STALE)
        }
        control.verifyRelease(k.source.release, false); control.verifyRelease(k.target, true, true)
        val execution = executionStamp()
        val inspection = source.inspect(k.source, requireNotNull(values[TransitionInputKind.JOURNAL]))
        val evidence = CompatibilityEvidence(values.getValue(TransitionInputKind.SOURCE_PROBE), values.getValue(TransitionInputKind.TARGET_PROBE),
            values.getValue(TransitionInputKind.PAIR_CERT), values.getValue(TransitionInputKind.SOURCE_PROJECTION), values.getValue(TransitionInputKind.TARGET_PROJECTION))
        compatibility.recheck(k, inspection, evidence)
        source.verifyDrain(k.source, k.journal, values.getValue(TransitionInputKind.DRAIN))
        val route = ArchiveTransitionPlan(k.archivePolicy, k.archiveRoute, values.getValue(TransitionInputKind.ARCHIVE_ROUTE),
            values.getValue(TransitionInputKind.SOURCE_MARKER), values.getValue(TransitionInputKind.TARGET_MARKER), values.getValue(TransitionInputKind.SOURCE_TAIL))
        val intent = transitionRecord("breed-transition-intent-1", k.transition.toString(), k.from, k.hash,
            managedHash(k.proposal()), managedHash(signed), k.retainSet)
        val ft = fence(k, managedHash(signed), managedHash(intent))
        store.reserve(k, k.proposal(), signed, intent, ft)
        checkpoint(TransitionStep.INTENT_RESERVED)
        val h = control.home(k.source.plan.mission); val active = h.resolve("active")
        // Existing stable inodes only; never manufacture a replacement lock as a recovery shortcut.
        checkLocks(k.source)
        return ManagedLocks.exclusive(h.resolve("admission.lock")) {
            ManagedLocks.exclusive(h.resolve("producer.lock")) {
                ManagedLocks.exclusive(control.runtime(k.source.plan).resolve("mission.lock")) {
                    checkLocks(k.source); managedRequire(executionStamp() == execution, ManagedCode.DENIED)
                    val observed = ManagedFiles.read(active)
                    val currentHash = managedHash(observed)
                    if (currentHash != k.from && currentHash != managedHash(ft)) {
                        val ready = ReadyBinding.decode(observed)
                        if (ready.activation?.transition == k.transition) {
                            TransitionHistory(control).validate(ready)
                            managedRequire(ready.activation.template == k.hash)
                            return@exclusive TransitionResult.ALREADY_APPLIED
                        }
                        throw ManagedFailure(ManagedCode.STALE)
                    }
                    val current = journal(k.source)
                    managedRequire(current.size == k.journalBytes && managedHash(current) == k.journal, ManagedCode.STALE)
                    val fresh = source.inspect(k.source, current)
                    managedRequire(fresh.projection.contentEquals(values.getValue(TransitionInputKind.SOURCE_PROJECTION)) &&
                        fresh.readiness.contentEquals(values.getValue(TransitionInputKind.READINESS)) &&
                        fresh.selectionIndex.contentEquals(values.getValue(TransitionInputKind.SELECTION_INDEX)), ManagedCode.STALE)
                    managedRequire(budget(k.source).contentEquals(values.getValue(TransitionInputKind.BUDGET)), ManagedCode.STALE)
                    source.verifyDrain(k.source, k.journal, values.getValue(TransitionInputKind.DRAIN))
                    checkpoint(TransitionStep.EXCLUSIVE_RECHECKED)
                    if (currentHash == k.from) {
                        managedRequire(control.binding(k.source.plan.mission)?.encode()?.contentEquals(k.source.encode()) == true, ManagedCode.STALE)
                        if (archive != null) archive.recheck(k, route, current) else off(k.source)
                        store.retain(k, values); checkpoint(TransitionStep.ORIGINALS_RETAINED)
                        legacyMetadataCapacity(k.source)
                        ManagedFiles.compareReplace(active, k.from, ft, "${k.transition}-fence")
                        checkpoint(TransitionStep.FENCE_PUBLISHED)
                    } else {
                        store.verifyInputs(k)
                        managedRequire(store.get(k, "retained").contentEquals(retainReceipt(k)))
                    }
                    val seed = if (archive != null) {
                        val proof = archive.complete(k, route, current)
                        store.put(k, "seed", proof); checkpoint(TransitionStep.SEED_COMMITTED); managedHash(proof)
                    } else { off(k.source); "OFF" }
                    store.put(k, "budget-realized", values.getValue(TransitionInputKind.BUDGET))
                    val l = seal(k, managedHash(signed), managedHash(intent), managedHash(ft), managedHash(retainReceipt(k)), seed,
                        managedHash(values.getValue(TransitionInputKind.BUDGET)))
                    store.put(k, "seal", l)
                    val ready = realizedReady(k, managedHash(l), seed)
                    store.put(k, "ready", ready.encode()); checkpoint(TransitionStep.READY_MATERIALIZED)
                    TransitionHistory(control).validate(ready)
                    archive?.validateActivated(ready, store.get(k, "seed"))
                    managedRequire(executionStamp() == execution)
                    ManagedFiles.compareReplace(active, managedHash(ft), ready.encode(), "${k.transition}-ready")
                    checkpoint(TransitionStep.READY_PUBLISHED)
                    store.put(k, "ack", transitionRecord("breed-transition-ack-1", managedHash(ready.encode())))
                    checkpoint(TransitionStep.ACK)
                    TransitionResult.APPLIED
                }
            }
        }
    }

    fun resume(mission: UUID, transition: UUID, grant: ByteArray): TransitionResult {
        val k = TransitionTemplate.decode(ManagedFiles.read(store.home(mission, transition).resolve("template")))
        managedRequire(k.source.plan.mission == mission && k.transition == transition)
        val values = k.inputs.associate { it.kind to store.get(k, it.kind.name, it.kind.maxBytes) }
        return apply(TransitionProposal(k, values), grant)
    }
    private fun validateRoots(k: TransitionTemplate) {
        source.validateNamespaces(k.source, root.path, k.archiveRoute.takeUnless { it == "OFF" }?.let(Path::of))
        archive?.validateNamespace(root.path)
        managedRequire(k.root == root.path && k.rootId == root.id && k.effectFrame == k.source.plan.profile)
        managedRequire(k.source.controlId == control.roots.controlId && k.source.missionsId == control.roots.missionsId)
        managedRequire((archive != null) == (k.archivePolicy != "OFF"), ManagedCode.DENIED)
    }
    private fun journal(b: ReadyBinding) = ManagedFiles.read(control.runtime(b.plan).resolve("mission.bin"), MANAGED_JOURNAL_BYTES)
    private fun checkLocks(b: ReadyBinding) {
        control.checkBirthLocks(b.plan)
        managedRequire(ManagedFiles.lockIdentity(control.home(b.plan.mission).resolve("admission.lock")) == b.admissionIdentity &&
            ManagedFiles.lockIdentity(control.home(b.plan.mission).resolve("producer.lock")) == b.producerIdentity &&
            ManagedFiles.lockIdentity(control.runtime(b.plan).resolve("mission.lock")) == b.journalIdentity, ManagedCode.STALE)
    }
    private fun budget(b: ReadyBinding): ByteArray = ManagedFiles.encode("breed-transition-budget-1") { o ->
        o.writeInt(root.maxMissions); o.writeInt(root.maxAttempts); o.writeLong(root.bytesPerAttempt)
        o.writeInt(control.limits.births); o.writeInt(control.limits.selections); o.writeInt(control.limits.writes)
        o.writeLong(control.limits.controlBytes); o.writeLong(control.limits.runtimeBytes)
        for (bucket in listOf("selections", "writes", "owner", "supplemental")) {
            val dir = control.home(b.plan.mission).resolve(bucket)
            val names = ManagedFiles.names(dir, 20_000).sorted()
            o.writeUTF(bucket); o.writeInt(names.size)
            // Names and metadata digest, not a second potentially unbounded snapshot of Selection bodies.
            o.writeUTF(managedHash(ManagedFiles.encode("breed-budget-bucket-1", MANAGED_JOURNAL_BYTES) { x ->
                for (n in names) { x.writeUTF(n); x.writeLong(ManagedFiles.size(dir.resolve(n))) }
            }))
        }
    }
    private fun legacyMetadataCapacity(b: ReadyBinding) {
        val names = ManagedFiles.names(control.home(b.plan.mission), 1025)
        val simple = names.filter { it !in setOf("selections", "writes", "owner", "supplemental") }
        val bytes = simple.sumOf { ManagedFiles.size(control.home(b.plan.mission).resolve(it)) }
        managedRequire(simple.size + 128 + 9 <= 1024 && bytes + 9L * MANAGED_RECORD_BYTES + 8L * 1024 * 1024 <= 16L * 1024 * 1024, ManagedCode.CAPACITY)
    }
    private fun off(b: ReadyBinding): ArchiveTransitionPlan {
        managedRequire(b.archivePolicy == "OFF" && !ManagedFiles.exists(control.runtime(b.plan).resolve(".breed-capture-required")))
        return ArchiveTransitionPlan("OFF", "OFF", byteArrayOf(), byteArrayOf(), byteArrayOf(), byteArrayOf())
    }
    private fun executionStamp() = managedHash((System.getProperty("java.class.path") + "\n" + Runtime.version() + "\n" +
        java.lang.management.ManagementFactory.getRuntimeMXBean().inputArguments.joinToString("\n")).toByteArray())
}
