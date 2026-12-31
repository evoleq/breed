package org.evoleq.breed.archive

import org.evoleq.breed.versions.*
import java.nio.file.Path
import java.util.UUID

/** No paths, IDs, hashes or document contents in public results/exceptions. */
enum class ProvenanceCode { INVALID_INPUT, SOURCE_CHANGED, UNSAFE_OUTPUT, CONFLICT, CAPACITY, BUSY, UNSUPPORTED, IO }
class ProvenanceFailure(val code: ProvenanceCode) : IllegalStateException("Provenance: ${code.name}")
enum class ProvenanceResult { PROVENANCE_READY }
internal enum class ProvenanceStep { PREFLIGHT, LOCKED, BEFORE_REUSE_FORCE, AFTER_REUSE_FORCE, BEFORE_PUBLISH, PUBLISHED, BEFORE_FINAL_FORCE, READY }

/** Explicit local materialization. A resulting file must still be separately selected/approved in M1. */
class ProvenanceReporter internal constructor(private val checkpoint: (ProvenanceStep) -> Unit) {
    constructor() : this({})
    fun write(request: ProvenanceRequest, directory: Path, localPersistentConfirmed: Boolean): ProvenanceResult {
        return provenanceGuard {
            require(directory.isAbsolute && directory == directory.normalize())
            if (request.protected.any { directory.startsWith(it) || it.startsWith(directory) })
                throw ProvenanceFailure(ProvenanceCode.UNSAFE_OUTPUT)
            request.recheck()
            val bytes = request.bytes()
            publishProvenance(directory, localPersistentConfirmed, bytes, { request.recheck() }, checkpoint)
            ProvenanceResult.PROVENANCE_READY
        }
    }
}

/** Bounded data-file publication, also characterized with opaque >4096-byte test records.
 * This internal primitive is not a provenance-authority constructor. */
internal fun publishProvenance(directory: Path, confirmed: Boolean, provided: ByteArray,
    recheck: () -> Unit = {}, checkpoint: (ProvenanceStep) -> Unit = {}) {
    require(provided.size in 1..ArchiveProvenance.LIMIT)
    val bytes = provided.copyOf()
    ManagedFiles.localRoot(directory, confirmed)
    validateReportDirectory(directory) // Closed names reserve ONE fixed zero-byte first lock before CREATE.
    checkpoint(ProvenanceStep.PREFLIGHT)
    val lock = directory.resolve(".provenance.lock")
    ManagedLocks.exclusive(lock) {
        checkpoint(ProvenanceStep.LOCKED)
        validateReportDirectory(directory)
        recheck() // Bounded immutable witnesses only; never acquires mission/capture/catalog locks.
        val canonical = directory.resolve("provenance.bin")
        if (ManagedFiles.exists(canonical)) {
            if (!ManagedFiles.read(canonical).contentEquals(bytes)) throw ProvenanceFailure(ProvenanceCode.CONFLICT)
        } else {
            for (slot in 0 until 8) {
                val pending = directory.resolve("provenance.bin.pending-$slot")
                if (ManagedFiles.exists(pending) && ManagedFiles.read(pending).contentEquals(bytes)) {
                    checkpoint(ProvenanceStep.BEFORE_REUSE_FORCE)
                    ManagedFiles.forceRecord(pending)
                    require(ManagedFiles.read(pending).contentEquals(bytes))
                    checkpoint(ProvenanceStep.AFTER_REUSE_FORCE)
                }
            }
            // At most one new deterministic stage and conservative canonical capacity before first CREATE.
            val names = validateReportDirectory(directory)
            val size = names.sumOf { ManagedFiles.size(directory.resolve(it)) }
            if (names.size + 2 > 16 || size + 2L * bytes.size > 1_048_576)
                throw ProvenanceFailure(ProvenanceCode.CAPACITY)
            checkpoint(ProvenanceStep.BEFORE_PUBLISH)
            ManagedFiles.publish(canonical, bytes, ArchiveProvenance.LIMIT)
            checkpoint(ProvenanceStep.PUBLISHED)
        }
        validateReportDirectory(directory)
        checkpoint(ProvenanceStep.BEFORE_FINAL_FORCE)
        ManagedFiles.forceRecord(canonical) // Includes matching canonical after a lost force/ACK.
        if (!ManagedFiles.read(canonical).contentEquals(bytes)) throw ProvenanceFailure(ProvenanceCode.CONFLICT)
        recheck()
        checkpoint(ProvenanceStep.READY)
    }
}
private fun validateReportDirectory(directory: Path): List<String> {
    ManagedFiles.directory(directory)
    val allowed = setOf(".provenance.lock", "provenance.bin") + (0 until 8).map { "provenance.bin.pending-$it" }
    val names = ManagedFiles.names(directory, 17)
    if (names.any { it !in allowed }) throw ProvenanceFailure(ProvenanceCode.UNSAFE_OUTPUT)
    var size = 0L
    for (name in names) {
        val path = directory.resolve(name)
        val n = ManagedFiles.size(path) // Rejects directories/aliases without opening a locked inode.
        if (name == ".provenance.lock") {
            if (n != 0L) throw ProvenanceFailure(ProvenanceCode.UNSAFE_OUTPUT)
            ManagedFiles.lockIdentity(path) // Metadata only: never read/force/close another descriptor on lock.
        } else {
            if (n > ArchiveProvenance.LIMIT) throw ProvenanceFailure(ProvenanceCode.CAPACITY)
            ManagedFiles.read(path, ArchiveProvenance.LIMIT)
        }
        size += n
    }
    // Closed ten-name grammar guarantees the first lock's reserved slot under cold races too.
    if (names.size + (if (".provenance.lock" in names) 0 else 1) > 16 || size > 1_048_576)
        throw ProvenanceFailure(ProvenanceCode.CAPACITY)
    return names
}
private fun <T> provenanceGuard(action: () -> T): T = try { action() } catch (e: Exception) {
    throw when (e) {
        is ProvenanceFailure -> e
        is ManagedFailure -> ProvenanceFailure(when (e.code) {
            ManagedCode.BUSY -> ProvenanceCode.BUSY
            ManagedCode.CAPACITY -> ProvenanceCode.CAPACITY
            ManagedCode.UNSUPPORTED -> ProvenanceCode.UNSUPPORTED
            else -> ProvenanceCode.CONFLICT
        })
        is ReleaseFailure -> ProvenanceFailure(if (e.code == ReleaseCode.UNSUPPORTED) ProvenanceCode.UNSUPPORTED else ProvenanceCode.UNSAFE_OUTPUT)
        is InventoryFailure -> ProvenanceFailure(ProvenanceCode.SOURCE_CHANGED)
        is IllegalArgumentException -> ProvenanceFailure(ProvenanceCode.INVALID_INPUT)
        else -> ProvenanceFailure(ProvenanceCode.IO)
    }
}

internal fun captureProvenanceRequest(store: ContinuousStore, control: ManagedControl, registration: UUID, id: UUID,
    boundary: ManagedProvenanceBoundary, manifest: ByteArray?): ProvenanceRequest {
    val reg = store.historicalRegistration(registration)
    val record = store.captures(reg).single { it.id == id }
    require(store.state(record) == CaptureState.COMMITTED && store.exportEligible(record))
    verifyCapture(store, record)
    val origin = requireNotNull(record.origin)
    val current = requireNotNull(control.binding(origin.mission))
    require(boundary.profile == current.plan.profile)
    val document = ArchiveProvenance.captured(ProvenanceImage(record.name, record.bytes, record.after),
        ProvenanceCapture(store.config.installationId, reg.id, record.id, origin, managedHash(store.encode(record)), managedHash(captureDescriptor(store, record))), record.baseline, manifest)
    val cfg = store.config; val rescue = requireNotNull(cfg.archive.rescue)
    val recordBytes = store.encode(record)
    fun witness(path: Path, bytes: ByteArray) = ProvenanceWitness(path, bytes.size.toLong(), managedHash(bytes))
    val witnesses = listOf(
        ProvenanceWitness(store.payload(record), record.bytes, record.after),
        witness(store.recordPath(record), recordBytes), witness(store.descriptor(record), captureDescriptor(store, record)),
        witness(store.root.resolve("captures/${record.sequence}-${record.registration}-${record.id}.reserved"), recordBytes),
        witness(store.root.resolve("captures/${record.id}.COMMITTED"), CaptureState.COMMITTED.name.toByteArray()),
        witness(store.root.resolve(".breed-continuous-id"), "breed-managed-capture-root-${store.managedFloor}:${cfg.installationId}\n".toByteArray()),
        witness(store.root.resolve("enrollments/${store.registrationKey(reg.runtime)}.registration"), store.registrationBytes(reg)),
        witness(store.root.resolve("enrollments/${store.registrationKey(reg.runtime)}.enrolled"), store.marker(reg)))
    witnesses.forEach { it.validate() } // Recheck expected bytes, never rebind to later observed drift.
    val sources = witnesses.map { it.path }
    val protected = boundary.paths + sources + listOf(control.roots.control, control.roots.missions, cfg.stateRoot, cfg.missionRoot) +
        control.history(current).mapNotNull { it.activation?.root } + managedCaptureLineagePaths(control, current) +
        listOfNotNull(cfg.source, cfg.archive.source, cfg.archive.destination, cfg.archive.delivery?.directory,
            rescue.spool, rescue.age.executable, rescue.age.recipients)
    return ProvenanceRequest.validatedCapture(document, protected, witnesses)
}
