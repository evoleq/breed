package org.evoleq.breed.runner

import org.evoleq.breed.core.Cooperation
import org.evoleq.breed.versions.*
import java.nio.file.Path

/** Authenticated local supervisor boundary. Implementations cover the exact mission's children,
 * callbacks, services and scheduler isolation. There is deliberately no PID/lock-based default. */
interface TransitionDrainAuthority {
    fun evidence(binding: ReadyBinding, journalHash: String): ByteArray
    /** Pure verification only. No process/catalog/network work inside mission exclusions. */
    fun verify(binding: ReadyBinding, journalHash: String, evidence: ByteArray)
}

/** Reuses the real journal decoder and kernel encoder; no duplicate replay engine or Store constructor. */
class ManagedTransitionSource(private val control: ManagedControl, private val genesis: Cooperation,
    private val drainAuthority: TransitionDrainAuthority, private val namespace: TransitionNamespace) : TransitionSource {
    override fun validateNamespaces(binding: ReadyBinding, transitionRoot: Path, captureRoot: Path?) =
        namespace.validate(binding, control, transitionRoot, captureRoot)
    override fun ownerKey(binding: ReadyBinding): ByteArray? {
        managedRequire(namespace.profile == binding.plan.profile, ManagedCode.DENIED)
        return namespace.ownerKey()
    }
    override fun drain(binding: ReadyBinding, journalHash: String) = drainAuthority.evidence(binding, journalHash)
    override fun verifyDrain(binding: ReadyBinding, journalHash: String, evidence: ByteArray) = drainAuthority.verify(binding, journalHash, evidence)
    override fun inspect(binding: ReadyBinding, journal: ByteArray): TransitionInspection {
        val p = binding.plan
        managedRequire(ManagedJournal.genesisHash(genesis) == p.genesis)
        val decoded = ManagedJournal.decode(journal, genesis, p.mission, p.birth)
        managedRequire(decoded.origin.selection == decoded.selectionHash)
        val snapshot = decoded.snapshot
        managedRequire(snapshot.state.phase.name in SAFE_TRANSITION_PHASES && snapshot.claim == null && snapshot.quotaWait == null, ManagedCode.BUSY)
        val latest = snapshot.usage.groupBy { it.dispatchId }.values.map { it.last() }
        managedRequire(latest.none { it.outcome in setOf(DispatchOutcome.STARTED, DispatchOutcome.UNCERTAIN, DispatchOutcome.REJECTED) }, ManagedCode.BUSY)
        val history = control.history(binding)
        managedRequire(history.any { it.generation == decoded.origin.generation && it.release == decoded.origin.release &&
            it.plan.mission == decoded.origin.mission && it.plan.birth == decoded.origin.birth && it.plan.profile == decoded.origin.profile })
        val pendingCandidates = ManagedFiles.names(control.scratch(p), 129).filter {
            it.matches(Regex("(?:g[2-9]-)?(?:write|owner)-[0-9]+\\.bin"))
        }
        managedRequire(pendingCandidates.isEmpty(), ManagedCode.BUSY)
        val supplemental = control.home(p.mission).resolve("supplemental")
        for (name in ManagedFiles.names(supplemental, control.limits.selections * 18 + 1).filter { it.endsWith(".required") }) {
            val prefix = name.removeSuffix(".required")
            val closed = listOf("done", "not-committed").filter { ManagedFiles.exists(supplemental.resolve("$prefix.$it")) }
            managedRequire(closed.size == 1 && ManagedFiles.read(supplemental.resolve("$prefix.${closed.single()}"))
                .contentEquals(ManagedFiles.read(supplemental.resolve(name))), ManagedCode.BUSY)
        }
        val folder = control.home(p.mission).resolve("selections")
        val names = ManagedFiles.names(folder, control.limits.selections * 9 + 1).filter { it.endsWith(".selection") }.sorted()
        managedRequire(names.size <= control.limits.selections, ManagedCode.CAPACITY)
        var last: ByteArray? = null; var selectedReady = "NONE"
        // Bounded references, no whole Selection body copy. Chunked below when the index exceeds one record.
        val refs = names.map { name ->
            val bytes = ManagedFiles.read(folder.resolve(name))
            val magic = ManagedFiles.magic(bytes)
            managedRequire(magic in setOf("breed-dispatch-selection-1", "breed-dispatch-selection-2"))
            var readyHash = ""; var generation = 0L
            ManagedFiles.decode(bytes, magic) { i ->
                val id = i.readUTF(); managedRequire(name == "$id.selection" && id.matches(Regex("[A-Za-z0-9-]{1,128}")))
                readyHash = i.readUTF(); val epoch = history.single { managedHash(it.encode()) == readyHash }; generation = epoch.generation
                managedRequire((generation == 1L) == (magic == "breed-dispatch-selection-1"))
                managedRequire(i.readUTF() in setOf("REVIEWER", "IMPLEMENTOR") && i.readLong() >= 0 && i.readUTF().isNotBlank())
                DispatchChoice(i.readUTF(), i.readUTF(), i.readUTF(), i.readUTF(), i.readUTF(), i.readUTF(), i.readUTF())
                if (id == decoded.selectionId) { managedRequire(managedHash(bytes) == decoded.selectionHash); last = bytes; selectedReady = readyHash }
            }
            ManagedFiles.encode("breed-selection-reference-1") { o ->
                o.writeUTF(control.roots.controlId.toString()); o.writeUTF(p.mission.toString()); o.writeLong(generation)
                o.writeUTF(name.removeSuffix(".selection")); o.writeUTF(readyHash); o.writeUTF(managedHash(bytes)); o.writeInt(bytes.size)
                o.writeUTF(if (name == "${decoded.selectionId}.selection") "CURRENT_LAST" else if (snapshot.usage.any { it.dispatchId == name.removeSuffix(".selection") }) "RECORDED_DISPATCH" else "UNREFERENCED_RETAINED")
            }.also { managedRequire(it.size <= 512) }
        }
        managedRequire(decoded.selectionId == "NONE" || last != null)
        val chunks = refs.chunked(64).map { chunk -> ManagedFiles.encode("breed-selection-index-chunk-1") { o ->
            o.writeInt(chunk.size); chunk.forEach { o.writeInt(it.size); o.write(it) }
        } }
        val manifest = ManagedFiles.encode("breed-selection-index-1") { o ->
            o.writeInt(refs.size); o.writeInt(chunks.size); chunks.forEach { o.writeUTF(managedHash(it)) }
        }
        val readiness = ManagedFiles.encode("breed-transition-readiness-1") { o ->
            o.writeUTF(p.mission.toString()); o.writeUTF(managedHash(journal)); o.writeUTF(snapshot.state.phase.name); o.writeLong(snapshot.state.revision)
            o.writeInt(snapshot.usage.size); o.writeInt(names.size)
        }
        return TransitionInspection(snapshot.state.revision, snapshot.state.phase.name, decoded.origin, decoded.selectionId,
            decoded.selectionHash, selectedReady, ManagedJournal.inner(snapshot, genesis), readiness, manifest, last, chunks)
    }
}

/** The embedding layer extracts these coordinates from retained P0, not caller overrides. */
class TransitionNamespace(val profile: String, val catalog: Path, val repository: Path, val workspaces: Path, humanKey: ByteArray?,
    protectedPaths: List<Path> = emptyList()) {
    private val human = humanKey?.copyOf()
    fun ownerKey(): ByteArray? = human?.copyOf()
    private val protected = (listOf(catalog, repository, workspaces) + protectedPaths).toList()
    init { require(profile.matches(Regex("[0-9a-f]{64}")) && protected.all { it.isAbsolute && it == it.normalize() }) }
    fun validate(binding: ReadyBinding, control: ManagedControl, transition: Path, capture: Path?) {
        managedRequire(profile == binding.plan.profile, ManagedCode.DENIED)
        val lineage = control.history(binding)
        val priorArchiveRoots = lineage.mapNotNull { it.activation?.archiveRoute?.takeUnless { route -> route == "OFF" }?.let(Path::of) }
        val roots = protected + listOf(control.roots.control, control.roots.missions) + priorArchiveRoots
        binding.activation?.let { active -> managedRequire(transition == active.root, ManagedCode.UNSUPPORTED) }
        val owned = listOfNotNull(transition, capture)
        managedRequire(owned.all { p -> p.isAbsolute && p == p.normalize() && roots.none { p.startsWith(it) || it.startsWith(p) } }, ManagedCode.UNSAFE)
        if (capture != null) managedRequire(!transition.startsWith(capture) && !capture.startsWith(transition), ManagedCode.UNSAFE)
    }
}
