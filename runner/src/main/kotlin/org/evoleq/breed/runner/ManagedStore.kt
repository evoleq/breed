package org.evoleq.breed.runner

import org.evoleq.breed.core.*
import org.evoleq.breed.versions.*
import java.io.ByteArrayOutputStream
import java.nio.file.Path
import java.util.UUID

/** Private per-dispatch observation, never injected into Agent.Task or used as policy authority. */
data class DispatchChoice(val provider: String, val model: String, val effort: String, val executable: String,
    val instructions: String, val reason: String = "", val exception: String = "NONE") {
    init {
        require(listOf(provider, model, effort).all { it.length in 1..512 })
        require(executable.matches(Regex("[0-9a-f]{64}")) && instructions.matches(Regex("[0-9a-f]{64}")))
        require(reason.length <= 2048 && exception.length <= 1024)
    }
}
data class ManagedSnapshot(val snapshot: Snapshot, val selectionId: String, val selectionHash: String, val origin: ManagedOrigin)
object ManagedJournal {
    const val MAX_BYTES = MANAGED_JOURNAL_BYTES // Lower than the wire ceiling, bounding simultaneous codec/capture buffers.
    const val MAGIC = "breed-managed-journal-1"
    fun genesisHash(genesis: Cooperation): String = managedHash(inner(Snapshot(genesis), genesis))
    internal fun inner(snapshot: Snapshot, genesis: Cooperation): ByteArray {
        val out = object : ByteArrayOutputStream() {
            override fun write(b: Int) { managedRequire(count < MAX_BYTES, ManagedCode.CAPACITY); super.write(b) }
            override fun write(b: ByteArray, off: Int, len: Int) {
                managedRequire(len <= MAX_BYTES - count, ManagedCode.CAPACITY); super.write(b, off, len)
            }
        }
        encodeMissionSnapshot(snapshot, genesis, out); return out.toByteArray()
    }
    fun encode(snapshot: Snapshot, genesis: Cooperation, mission: UUID, birth: UUID, origin: ManagedOrigin,
        selectionId: String = "NONE", selectionHash: String = "NONE"): ByteArray {
        val payload = inner(snapshot, genesis)
        managedRequire(origin.mission == mission && origin.birth == birth)
        val provenance = origin.encode()
        return ManagedFiles.encode(if (origin.generation == 1L) MAGIC else "breed-managed-journal-2", MAX_BYTES) { o ->
            o.writeUTF(mission.toString()); o.writeUTF(birth.toString()); o.writeUTF(genesisHash(genesis))
            o.writeUTF(selectionId); o.writeUTF(selectionHash)
            o.writeInt(provenance.size); o.write(provenance); o.writeInt(payload.size); o.write(payload)
        }
    }
    fun decode(bytes: ByteArray, genesis: Cooperation, mission: UUID, birth: UUID): ManagedSnapshot =
        ManagedFiles.decode(bytes, ManagedFiles.magic(bytes).also { managedRequire(it in setOf(MAGIC, "breed-managed-journal-2")) }, MAX_BYTES) { i ->
            managedRequire(i.readUTF() == mission.toString() && i.readUTF() == birth.toString() && i.readUTF() == genesisHash(genesis))
            val id = i.readUTF(); val hash = i.readUTF()
            val n = i.readInt(); managedRequire(n in 1..MANAGED_RECORD_BYTES)
            val origin = ByteArray(n); i.readFully(origin)
            val size = i.readInt(); managedRequire(size in 1..MAX_BYTES && size <= i.available())
            val payload = ByteArray(size); i.readFully(payload)
            val snapshot = decodeMissionSnapshot(payload.inputStream(), genesis)
            val producer = ManagedOrigin.decode(origin)
            managedRequire((producer.generation == 1L) == (ManagedFiles.magic(bytes) == MAGIC))
            managedRequire(producer.mission == mission && producer.birth == birth)
            managedRequire((id == "NONE" && hash == "NONE" && snapshot.claim == null) ||
                (id.matches(Regex("[A-Za-z0-9-]{1,128}")) && hash.matches(Regex("[0-9a-f]{64}"))))
            if (snapshot.claim != null) managedRequire(id == snapshot.claim.id)
            ManagedSnapshot(snapshot, id, hash, producer)
        }
}

/** A lease-scoped Store adapter, with no executable/provider construction or network capability. */
class ManagedStoreContext(val lease: ManagedLease, private val choose: (Claim) -> DispatchChoice,
    private val reconcile: () -> Unit = {}) {
    private var selectionId = "NONE"
    private var selectionHash = "NONE"
    private data class RequiredSource(val claim: Claim, val selection: String, val hash: String, val path: Path)
    private var required: RequiredSource? = null
    private var writingOrigin: ManagedOrigin? = null
    private var preparedId: String? = null
    private var preparedHash: String? = null
    @JvmSynthetic
    internal fun read(bytes: ByteArray, genesis: Cooperation): Snapshot {
        lease.validate()
        val p = lease.plan
        val decoded = ManagedJournal.decode(bytes, genesis, p.mission, p.birth)
        lease.historical(decoded.origin)
        managedRequire(decoded.origin.selection == decoded.selectionHash)
        selectionId = decoded.selectionId; selectionHash = decoded.selectionHash
        if (selectionId != "NONE") verifySelection(selectionId, selectionHash, current = decoded.snapshot.claim != null)
        decoded.snapshot.claim?.let { claim ->
            ManagedFiles.decode(lease.readSelection(claim.id, selectionHash), selectionMagic(lease.readSelection(claim.id, selectionHash))) { i ->
                managedRequire(i.readUTF() == claim.id && i.readUTF() == managedHash(lease.binding.encode()) &&
                    i.readUTF() == claim.participant.role.name && i.readLong() == claim.revision && i.readUTF() == claim.runnerId)
                while (i.available() > 0) i.readByte()
            }
        }
        return decoded.snapshot
    }
    private fun selectionMagic(bytes: ByteArray): String = ManagedFiles.magic(bytes).also {
        managedRequire(it in setOf("breed-dispatch-selection-1", "breed-dispatch-selection-2"))
    }
    private fun verifySelection(id: String, hash: String, current: Boolean = true): DispatchChoice =
        ManagedFiles.decode(lease.readSelection(id, hash), selectionMagic(lease.readSelection(id, hash))) { i ->
            managedRequire(i.readUTF() == id)
            val ready = i.readUTF()
            val bindings = if (current) listOf(lease.binding) else lease.control.history(lease.binding)
            val epoch = bindings.single { managedHash(it.encode()) == ready }
            managedRequire((epoch.generation == 1L) == (selectionMagic(lease.readSelection(id, hash)) == "breed-dispatch-selection-1"))
            val role = i.readUTF(); managedRequire(role in setOf("REVIEWER", "IMPLEMENTOR")); managedRequire(i.readLong() >= 0)
            managedRequire(i.readUTF().isNotBlank())
            DispatchChoice(i.readUTF(), i.readUTF(), i.readUTF(), i.readUTF(), i.readUTF(), i.readUTF(), i.readUTF())
        }
    @JvmSynthetic
    internal fun prepareClaim(claim: Claim) {
        managedRequire(lease.access == ManagedAccess.EXECUTE, ManagedCode.DENIED)
        val choice = choose(claim)
        val bytes = ManagedFiles.encode(if (lease.binding.generation == 1L) "breed-dispatch-selection-1" else "breed-dispatch-selection-2") { o ->
            listOf(claim.id, managedHash(lease.binding.encode()), claim.participant.role.name).forEach(o::writeUTF)
            o.writeLong(claim.revision); o.writeUTF(claim.runnerId)
            listOf(choice.provider, choice.model, choice.effort, choice.executable, choice.instructions, choice.reason, choice.exception).forEach(o::writeUTF)
        }
        preparedId = claim.id; preparedHash = lease.selection(claim.id, bytes)
    }
    /** Used by a trusted environment before launching with the SAME frozen choice. */
    fun choice(claimId: String): DispatchChoice {
        lease.validate(); managedRequire(selectionId == claimId)
        return verifySelection(selectionId, selectionHash)
    }
    fun currentChoice(role: String, revision: Long): DispatchChoice {
        lease.validate(); managedRequire(selectionId != "NONE")
        ManagedFiles.decode(lease.readSelection(selectionId, selectionHash), selectionMagic(lease.readSelection(selectionId, selectionHash))) { i ->
            managedRequire(i.readUTF() == selectionId && i.readUTF() == managedHash(lease.binding.encode()) && i.readUTF() == role && i.readLong() == revision)
            // Remaining values are checked by the full decoder below.
            while (i.available() > 0) i.readByte()
        }
        return verifySelection(selectionId, selectionHash)
    }
    @JvmSynthetic
    internal fun write(snapshot: Snapshot, genesis: Cooperation, target: Path, before: String?, capture: LocalFileCapture?) {
        lease.validate()
        managedRequire(capture != null || lease.plan.archivePolicy == "OFF", ManagedCode.DENIED)
        managedRequire(ManagedJournal.genesisHash(genesis) == lease.plan.genesis &&
            target == lease.runtime.resolve("mission.bin"), ManagedCode.DENIED)
        val claim = snapshot.claim
        val id = if (claim == null) selectionId else claim.id
        val hash = if (claim != null && preparedId == claim.id) requireNotNull(preparedHash) else selectionHash
        if (claim != null) { managedRequire(id != "NONE" && hash != "NONE"); verifySelection(id, hash) }
        val kind = if (lease.access == ManagedAccess.OWNER_RECOVERY) "OWNER" else "DISPATCH"
        val origin = lease.origin(kind, hash)
        writingOrigin = origin
        val bytes = ManagedJournal.encode(snapshot, genesis, lease.plan.mission, lease.plan.birth, origin, id, hash)
        val actualBefore = before ?: managedHash(ManagedFiles.read(target, ManagedJournal.MAX_BYTES))
        required?.let { source ->
            ManagedFiles.publish(supplementalRoot().resolve("${source.claim.id}.required"),
                ManagedFiles.encode("breed-managed-supplement-intent-1") { o ->
                    o.writeUTF(source.claim.id); o.writeUTF(source.selection); o.writeUTF(source.hash); o.writeUTF(source.path.fileName.toString())
                    o.writeUTF(actualBefore); o.writeUTF(managedHash(bytes))
                })
        }
        val temp = lease.reserveWrite()
        ManagedFiles.write(temp, bytes)
        val token = capture?.prepareLocally("mission.bin", before, temp, snapshot.state.revision, snapshot.state.phase.name)
        ManagedFiles.replace(temp, target)
        if (token != null) capture.confirmLocally(token)
        selectionId = id; selectionHash = hash; preparedId = null; preparedHash = null; required = null
    }
    fun origin(name: String): ManagedOrigin = if (name == "mission.bin") requireNotNull(writingOrigin)
        else lease.origin(if (lease.access == ManagedAccess.OWNER_RECOVERY) "RECOVERY" else "SUPPLEMENTAL", selectionHash)
    private fun supplementalRoot() = lease.control.home(lease.plan.mission).resolve("supplemental")
    /** Required rejected report is a deterministic bounded local observation, not an accepted event. */
    @JvmSynthetic
    internal fun prepareRejected(claim: Claim, reply: AgentOutput, reason: String) {
        // Check the real structured codec before formatting; no unbounded Command.toString on rejected input.
        encodeManagedRejected(claim, reply, reason, selectionHash)
        val bytes = describeRejectedReply(claim, reply, reason).toByteArray()
        managedRequire(bytes.size <= ManagedJournal.MAX_BYTES, ManagedCode.CAPACITY)
        val source = lease.reserveWrite()
        ManagedFiles.write(source, bytes)
        required = RequiredSource(claim, selectionHash, managedHash(bytes), source)
    }

    /** Guard before any subsequent shared caller's transaction. No missing report is guessed or regenerated. */
    @JvmSynthetic
    internal fun checkPending() {
        reconcile()
        val root = supplementalRoot()
        for (name in ManagedFiles.names(root, lease.control.limits.selections * 18 + 1).filter { it.endsWith(".required") }) {
            val intent = ManagedFiles.read(root.resolve(name))
            val id = name.removeSuffix(".required")
            val done = root.resolve("$id.done"); val notCommitted = root.resolve("$id.not-committed")
            managedRequire(!(ManagedFiles.exists(done) && ManagedFiles.exists(notCommitted)))
            if (ManagedFiles.exists(done) || ManagedFiles.exists(notCommitted)) {
                val closed = if (ManagedFiles.exists(done)) done else notCommitted
                managedRequire(ManagedFiles.read(closed).contentEquals(intent)); continue
            }
            val anchors = intentAnchors(intent, id)
            val current = managedHash(ManagedFiles.read(lease.runtime.resolve("mission.bin"), ManagedJournal.MAX_BYTES))
            if (current == anchors.first && current != anchors.second) ManagedFiles.publish(notCommitted, intent)
            else throw ManagedFailure(ManagedCode.RECOVERY_REQUIRED)
        }
    }
    private fun intentAnchors(intent: ByteArray, id: String): Pair<String, String> =
        ManagedFiles.decode(intent, "breed-managed-supplement-intent-1") { i ->
            managedRequire(i.readUTF() == id); val selection = i.readUTF(); lease.readSelection(id, selection)
            val payload = i.readUTF(); managedRequire(payload.matches(Regex("[0-9a-f]{64}")))
            managedRequire(i.readUTF().matches(Regex("(?:g[2-9]-)?(?:write|owner)-[0-9]+.bin")))
            i.readUTF() to i.readUTF()
        }
    /** Explicit trusted local persistence of a known pending source; never launches a provider or clears claim. */
    fun completeRejected(claimId: String, capture: LocalFileCapture?): String = lease.producer {
        managedRequire(capture != null || lease.plan.archivePolicy == "OFF", ManagedCode.DENIED)
        managedRequire(claimId.matches(Regex("[A-Za-z0-9-]{1,128}")))
        val root = supplementalRoot(); val intent = ManagedFiles.read(root.resolve("$claimId.required"))
        val done = root.resolve("$claimId.done")
        if (ManagedFiles.exists(done)) { managedRequire(ManagedFiles.read(done).contentEquals(intent)); return@producer "Rejected reply retained locally in rejected-replies/$claimId.txt" }
        managedRequire(!ManagedFiles.exists(root.resolve("$claimId.not-committed")))
        val anchors = intentAnchors(intent, claimId)
        managedRequire(managedHash(ManagedFiles.read(lease.runtime.resolve("mission.bin"), ManagedJournal.MAX_BYTES)) == anchors.second)
        val bound = ManagedFiles.decode(intent, "breed-managed-supplement-intent-1") { i ->
            managedRequire(i.readUTF() == claimId); val hash = i.readUTF(); lease.readSelection(claimId, hash)
            val payload = i.readUTF(); val name = i.readUTF(); managedRequire(name.matches(Regex("(?:g[2-9]-)?(?:write|owner)-[0-9]+.bin")))
            val before = i.readUTF(); val after = i.readUTF(); managedRequire(before == anchors.first && after == anchors.second)
            lease.control.scratch(lease.plan).resolve(name) to payload
        }
        val folder = lease.runtime.resolve("rejected-replies"); ManagedFiles.mkdir(folder)
        val name = "$claimId.txt"; val target = folder.resolve(name)
        val source = if (ManagedFiles.exists(bound.first)) bound.first else target
        managedRequire(managedHash(ManagedFiles.read(source, MANAGED_OBJECT_BYTES)) == bound.second)
        ManagedLocks.exclusive(lease.runtime.resolve(".rejected-capture.lock")) {
            val before = if (ManagedFiles.exists(target)) managedHash(ManagedFiles.read(target, MANAGED_OBJECT_BYTES)) else null
            capture?.recoverLocally("rejected-replies/$name", before)
            if (before == null) {
                val token = capture?.prepareLocally("rejected-replies/$name", null, source, null, "SUPPLEMENTAL")
                ManagedFiles.moveAbsent(source, target)
                if (token != null) capture.confirmLocally(token)
            } else managedRequire(before == managedHash(ManagedFiles.read(source, MANAGED_OBJECT_BYTES)))
            ManagedFiles.publish(root.resolve("$claimId.done"), intent)
        }
        "Rejected reply retained locally in rejected-replies/$claimId.txt"
    }
}
