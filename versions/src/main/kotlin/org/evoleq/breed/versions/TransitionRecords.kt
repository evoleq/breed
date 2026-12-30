package org.evoleq.breed.versions

import java.io.DataInputStream
import java.io.DataOutputStream
import java.nio.file.Path
import java.util.UUID

/** New additive local namespace. It never discovers or adopts mission directories. */
data class TransitionRoot(val path: Path, val id: UUID, val localPersistentConfirmed: Boolean,
    val maxMissions: Int = 128, val maxAttempts: Int = 8, val bytesPerAttempt: Long = 96L * 1024 * 1024) {
    init {
        require(path.isAbsolute && path == path.normalize())
        require(maxMissions in 1..128 && maxAttempts in 1..8 && bytesPerAttempt in 1..96L * 1024 * 1024)
    }
}

/** Ready2 contains a locator and hashes, never an embedded recursively growing history. */
data class ManagedActivation(val root: Path, val rootId: UUID, val transition: UUID, val generation: Long,
    val release: String, val template: String, val seal: String, val seed: String, val archivePolicy: String,
    val archiveRoute: String) {
    init {
        require(root.isAbsolute && root == root.normalize() && generation in 2..9)
        require(listOf(release, template, seal).all(::isHash))
        require(seed == "OFF" || isHash(seed)); require(archivePolicy == "OFF" || isHash(archivePolicy))
        require(archiveRoute.length <= 2048)
    }
    internal fun write(o: DataOutputStream) {
        listOf(root.toString(), rootId.toString(), transition.toString()).forEach(o::writeUTF)
        o.writeLong(generation)
        listOf(release, template, seal, seed, archivePolicy, archiveRoute).forEach(o::writeUTF)
    }
    companion object {
        internal fun read(i: DataInputStream) = ManagedActivation(Path.of(i.readUTF()), UUID.fromString(i.readUTF()),
            UUID.fromString(i.readUTF()), i.readLong(), i.readUTF(), i.readUTF(), i.readUTF(), i.readUTF(), i.readUTF(), i.readUTF())
    }
}

/** D0 is prior evidence. Current proposal/grant/fence/seal/ready records can never be members. */
enum class TransitionInputKind(val maxBytes: Int) {
    SOURCE_READY(MANAGED_RECORD_BYTES), PROFILE(MANAGED_PROFILE_BYTES), JOURNAL(MANAGED_JOURNAL_BYTES),
    SOURCE_PROJECTION(MANAGED_JOURNAL_BYTES), TARGET_PROJECTION(MANAGED_JOURNAL_BYTES),
    SOURCE_PROBE(MANAGED_RECORD_BYTES), TARGET_PROBE(MANAGED_RECORD_BYTES), PAIR_CERT(MANAGED_PROFILE_BYTES),
    DRAIN(MANAGED_RECORD_BYTES), SOURCE_MARKER(4096), TARGET_MARKER(4096), SOURCE_TAIL(MANAGED_RECORD_BYTES),
    ARCHIVE_ROUTE(MANAGED_PROFILE_BYTES), SELECTION_INDEX(MANAGED_RECORD_BYTES), LAST_SELECTION(MANAGED_RECORD_BYTES),
    READINESS(MANAGED_RECORD_BYTES), BUDGET(MANAGED_RECORD_BYTES),
    INDEX_0(MANAGED_RECORD_BYTES), INDEX_1(MANAGED_RECORD_BYTES), INDEX_2(MANAGED_RECORD_BYTES), INDEX_3(MANAGED_RECORD_BYTES), INDEX_4(MANAGED_RECORD_BYTES), INDEX_5(MANAGED_RECORD_BYTES), INDEX_6(MANAGED_RECORD_BYTES), INDEX_7(MANAGED_RECORD_BYTES), INDEX_8(MANAGED_RECORD_BYTES), INDEX_9(MANAGED_RECORD_BYTES), INDEX_10(MANAGED_RECORD_BYTES), INDEX_11(MANAGED_RECORD_BYTES), INDEX_12(MANAGED_RECORD_BYTES), INDEX_13(MANAGED_RECORD_BYTES), INDEX_14(MANAGED_RECORD_BYTES), INDEX_15(MANAGED_RECORD_BYTES)
}
data class TransitionInput(val kind: TransitionInputKind, val bytes: Int, val hash: String) {
    init { require(bytes in 0..kind.maxBytes && isHash(hash)) }
}

data class TransitionTemplate(val transition: UUID, val root: Path, val rootId: UUID,
    val source: ReadyBinding, val target: String, val journal: String, val journalBytes: Int,
    val revision: Long, val phase: String, val producer: ManagedOrigin,
    val selectionId: String, val selectionHash: String, val selectionReady: String,
    val effectFrame: String, val archivePolicy: String, val archiveRoute: String,
    val captureAttempts: List<UUID>, val inputs: List<TransitionInput>) {
    init {
        require(root.isAbsolute && root == root.normalize())
        require(source.generation in 1..8 && target != source.release && listOf(target, journal, effectFrame).all(::isHash))
        require(journalBytes in 1..MANAGED_JOURNAL_BYTES && revision >= 0)
        require(phase in SAFE_TRANSITION_PHASES)
        require(producer.mission == source.plan.mission && producer.birth == source.plan.birth && producer.profile == source.plan.profile)
        require(producer.generation <= source.generation)
        require((selectionId == "NONE" && selectionHash == "NONE" && selectionReady == "NONE") ||
            (selectionId.matches(Regex("[A-Za-z0-9-]{1,128}")) && isHash(selectionHash) && isHash(selectionReady)))
        require((source.archivePolicy == "OFF") == (archivePolicy == "OFF"))
        require(archivePolicy == "OFF" || isHash(archivePolicy))
        require(archiveRoute.length <= 2048 && (archivePolicy != "OFF" || archiveRoute == "OFF"))
        require(captureAttempts.size == 8 && captureAttempts.distinct().size == 8)
        require(inputs.map { it.kind }.distinct().size == inputs.size && inputs.size <= TransitionInputKind.entries.size)
        require(TransitionInputKind.entries.filter { it != TransitionInputKind.LAST_SELECTION && !it.name.startsWith("INDEX_") }.all { k -> inputs.any { it.kind == k } })
    }
    val from: String get() = managedHash(source.encode())
    val generation: Long get() = source.generation + 1
    val retainSet: String get() = managedHash(ManagedFiles.encode("breed-transition-source-retain-1") { o ->
        inputs.sortedBy { it.kind.ordinal }.forEach { o.writeUTF(it.kind.name); o.writeInt(it.bytes); o.writeUTF(it.hash) }
    })
    fun encode(): ByteArray = ManagedFiles.encode("breed-transition-template-1") { o ->
        o.writeUTF(transition.toString()); o.writeUTF(root.toString()); o.writeUTF(rootId.toString()); o.bytes(source.encode())
        listOf(target, journal).forEach(o::writeUTF); o.writeInt(journalBytes); o.writeLong(revision); o.writeUTF(phase)
        o.bytes(producer.encode()); listOf(selectionId, selectionHash, selectionReady, effectFrame, archivePolicy, archiveRoute).forEach(o::writeUTF)
        captureAttempts.forEach { o.writeUTF(it.toString()) }
        o.writeInt(inputs.size); inputs.sortedBy { it.kind.ordinal }.forEach { o.writeUTF(it.kind.name); o.writeInt(it.bytes); o.writeUTF(it.hash) }
    }
    val hash: String get() = managedHash(encode())
    fun proposal(): ByteArray = ManagedFiles.encode("breed.version-transition.proposal.1") { it.bytes(encode()) }
    companion object {
        fun decode(bytes: ByteArray): TransitionTemplate = ManagedFiles.decode(bytes, "breed-transition-template-1") { i ->
            val t = UUID.fromString(i.readUTF()); val root = Path.of(i.readUTF()); val id = UUID.fromString(i.readUTF())
            val source = ReadyBinding.decode(i.boundedBytes(MANAGED_RECORD_BYTES)); val target = i.readUTF(); val journal = i.readUTF()
            val size = i.readInt(); val revision = i.readLong(); val phase = i.readUTF(); val producer = ManagedOrigin.decode(i.boundedBytes(MANAGED_RECORD_BYTES))
            val selection = i.readUTF(); val hash = i.readUTF(); val ready = i.readUTF(); val frame = i.readUTF(); val policy = i.readUTF(); val route = i.readUTF()
            val attempts = List(8) { UUID.fromString(i.readUTF()) }
            val n = i.readInt(); managedRequire(n in 1..TransitionInputKind.entries.size)
            TransitionTemplate(t, root, id, source, target, journal, size, revision, phase, producer, selection, hash, ready, frame, policy, route,
                attempts, List(n) { TransitionInput(TransitionInputKind.valueOf(i.readUTF()), i.readInt(), i.readUTF()) })
        }.also { managedRequire(it.encode().contentEquals(bytes)) }
    }
}
val SAFE_TRANSITION_PHASES = setOf("INITIAL_GATE", "PLAN_GATE", "FINAL_GATE", "DONE", "DONE_WITH_ACCEPTED_RISK", "HALTED")

/** Pure observation. The runner adapter owns journal semantics, not this storage module. */
data class TransitionInspection(val revision: Long, val phase: String, val producer: ManagedOrigin,
    val selectionId: String, val selectionHash: String, val selectionReady: String,
    val projection: ByteArray, val readiness: ByteArray, val selectionIndex: ByteArray, val lastSelection: ByteArray?, val selectionChunks: List<ByteArray> = emptyList())

/** Concrete source/target reader+writer proof and containment belong to a trusted local adapter.
 * No default declares the host safe. A manifest/profile alone must never implement this authority. */
interface TransitionCompatibility {
    fun evidence(source: ReleaseManifest, target: ReleaseManifest, journal: ByteArray, inspection: TransitionInspection): CompatibilityEvidence
    fun recheck(template: TransitionTemplate, inspection: TransitionInspection, evidence: CompatibilityEvidence)
}
class CompatibilityEvidence(val sourceProbe: ByteArray, val targetProbe: ByteArray, val pairCertificate: ByteArray,
    val sourceProjection: ByteArray, val targetProjection: ByteArray) {
    init {
        require(listOf(sourceProbe, targetProbe).all { it.size in 1..MANAGED_RECORD_BYTES })
        require(pairCertificate.size in 1..MANAGED_PROFILE_BYTES)
        require(sourceProjection.size in 1..MANAGED_JOURNAL_BYTES && targetProjection.contentEquals(sourceProjection))
    }
}

/** Small strict codecs for the acyclic PH→GH→IH→FT→V/seed/budget→LH→BB chain. */
internal fun transitionRecord(domain: String, vararg fields: String): ByteArray = ManagedFiles.encode(domain) { o -> fields.forEach(o::writeUTF) }
internal fun transitionFields(bytes: ByteArray, domain: String, count: Int): List<String> = ManagedFiles.decode(bytes, domain) { i -> List(count) { i.readUTF() } }
internal fun fence(template: TransitionTemplate, grant: String, intent: String): ByteArray = transitionRecord("breed-managed-fence-2",
    template.transition.toString(), template.from, template.hash, managedHash(template.proposal()), grant, intent, template.retainSet)
internal fun retainReceipt(template: TransitionTemplate): ByteArray = transitionRecord("breed-transition-retain-1", template.transition.toString(), template.retainSet)
internal fun seal(template: TransitionTemplate, grant: String, intent: String, fence: String, retained: String, seed: String, budget: String): ByteArray =
    transitionRecord("breed-transition-seal-1", template.hash, managedHash(template.proposal()), grant, intent, fence, retained, seed, budget, template.from)
internal fun realizedReady(template: TransitionTemplate, seal: String, seed: String): ReadyBinding = template.source.copy(activation =
    ManagedActivation(template.root, template.rootId, template.transition, template.generation, template.target, template.hash, seal, seed,
        template.archivePolicy, template.archiveRoute))
