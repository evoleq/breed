package org.evoleq.breed.archive.runner

import org.evoleq.breed.archive.*
import org.evoleq.breed.core.Cooperation
import org.evoleq.breed.runner.*
import org.evoleq.breed.versions.*
import java.nio.file.Path
import java.util.UUID

enum class ManagedBirthStep { RESERVED, STAGE, REGISTERED, ENVELOPE, RUNTIME_PUBLISHED, ENROLLED, INITIAL_CONFIRMED, BEFORE_READY, READY }

/** Single composition for NEW managed missions. Never opens a legacy store to discover/create birth state. */
class ManagedMissionFactory(private val control: ManagedControl, private val archive: ManagedContinuousStore? = null,
    private val checkpoint: (ManagedBirthStep) -> Unit = {}) {
    fun create(request: UUID, mission: UUID, genesis: Cooperation, fixedProfile: ByteArray, project: String,
        release: String? = null, archiveRequired: Boolean): ReadyBinding {
        managedRequire((archive != null) == archiveRequired, ManagedCode.INVALID)
        val profile = managedHash(fixedProfile)
        val p = control.reserve(request, mission, fixedProfile, ManagedJournal.genesisHash(genesis), { birth, selected ->
            ManagedJournal.encode(Snapshot(genesis), genesis, mission, birth, ManagedOrigin(mission, birth, selected, profile, kind = "BIRTH"))
        }, if (archiveRequired) requireNotNull(archive).policy else "OFF", release)
        control.ensureReservation(p, fixedProfile)
        checkpoint(ManagedBirthStep.RESERVED)
        return control.exclusiveBirth(p) { activation ->
            control.binding(mission)?.let { ready ->
                managedRequire(ready.plan == p)
                control.validateRuntime(p)
                val bytes = ManagedFiles.read(control.runtime(p).resolve("mission.bin"), MANAGED_OBJECT_BYTES)
                ManagedJournal.decode(bytes, genesis, p.mission, p.birth)
                archive?.validateReady(ready)
                return@exclusiveBirth ready
            }
            val runtime = control.runtime(p); val stage = control.stage(p); val scratch = control.scratch(p)
            ManagedFiles.mkdir(scratch)
            val published = ManagedFiles.exists(runtime)
            managedRequire(!(published && ManagedFiles.exists(stage)))
            if (!published) ManagedFiles.mkdir(stage)
            val source = if (published) runtime else stage
            ManagedFiles.directory(source)
            val allowed = setOf("mission.lock", "mission.bin", ".breed-managed-required") + if (archiveRequired) setOf(".breed-capture-required") else emptySet()
            val names = ManagedFiles.names(source, allowed.size + 1)
            managedRequire(names.all { it in allowed } && (!published || names.toSet() == allowed))
            ManagedLocks.exclusive(source.resolve("mission.lock")) {
                control.recordBirthLocks(p)
                checkpoint(ManagedBirthStep.STAGE)
                val payload = ManagedJournal.encode(Snapshot(genesis), genesis, mission, p.birth, control.origin(p, "BIRTH"))
                managedRequire(managedHash(payload) == p.initial && payload.size == p.initialBytes)
                fun stageComplete() {
                    if (!published) {
                        ManagedFiles.publish(stage.resolve(".breed-managed-required"), control.birthMarker(p), scratch = scratch)
                        ManagedFiles.publish(stage.resolve("mission.bin"), payload, MANAGED_OBJECT_BYTES, scratch)
                        if (archiveRequired) ManagedFiles.publish(stage.resolve(".breed-capture-required"), requireNotNull(archive).captureMarker(p), scratch = scratch)
                        managedRequire(ManagedFiles.names(stage, allowed.size + 1).toSet() == allowed)
                        managedRequire(ManagedFiles.read(stage.resolve("mission.bin"), MANAGED_OBJECT_BYTES).contentEquals(payload))
                        checkpoint(ManagedBirthStep.ENVELOPE)
                        val inode = ManagedFiles.key(stage.resolve("mission.lock"))
                        ManagedFiles.moveAbsent(stage, runtime)
                        managedRequire(ManagedFiles.key(runtime.resolve("mission.lock")) == inode)
                        checkpoint(ManagedBirthStep.RUNTIME_PUBLISHED)
                    }
                    control.validateRuntime(p, true)
                }
                val witness = if (archiveRequired) requireNotNull(archive).birth(p) { capture ->
                    val reg = capture.register(project, genesis.mission)
                    checkpoint(ManagedBirthStep.REGISTERED)
                    stageComplete()
                    capture.enrolled(reg); checkpoint(ManagedBirthStep.ENROLLED)
                    val initial = capture.initial(reg)
                    val proof = capture.witness(initial)
                    checkpoint(ManagedBirthStep.INITIAL_CONFIRMED)
                    proof
                } else { stageComplete(); "OFF" }
                // Capture lock has ended. Exclusive admission + same retained journal inode still held.
                control.validateRuntime(p, true)
                checkpoint(ManagedBirthStep.BEFORE_READY)
                activation.ready(witness).also { checkpoint(ManagedBirthStep.READY) }
            }
        }
    }
    /** A session owns admission until all synchronous outcome/supplemental callbacks finish. */
    fun open(mission: UUID, genesis: Cooperation, access: ManagedAccess, expectedProfile: String?,
        choose: (Claim) -> DispatchChoice): ManagedMissionSession {
        val lease = control.lease(mission, access, expectedProfile)
        return try {
            managedRequire((archive != null) == (lease.plan.archivePolicy != "OFF"), ManagedCode.DENIED)
            archive?.validateReady(lease.binding)
            val context = ManagedStoreContext(lease, choose) { archive?.reconcileSupplemental(lease) }
            val capture = archive?.let { registry -> object : LocalFileCapture {
                override fun recover(name: String, currentSha256: String?) = registry.recover(lease, name, currentSha256)
                override fun prepare(name: String, beforeSha256: String?, candidate: Path, revision: Long?, phase: String?): CaptureToken =
                    CaptureToken(registry.prepare(lease, name, beforeSha256, candidate, context.origin(name), revision, phase).id.toString())
                override fun committed(token: CaptureToken) { registry.committed(lease, UUID.fromString(token.id)) }
            } }
            val protected = listOf(control.roots.control, control.roots.missions) +
                control.history(lease.binding).mapNotNull { it.activation?.root }.distinct() +
                managedCaptureLineagePaths(control, lease.binding) + archive?.config?.let { cfg ->
                val rescue = requireNotNull(cfg.archive.rescue)
                listOfNotNull(cfg.stateRoot, cfg.source, cfg.archive.source, rescue.spool, rescue.age.executable,
                    rescue.age.recipients, cfg.archive.destination, cfg.archive.delivery?.directory)
            }.orEmpty()
            ManagedMissionSession(lease, FileMissionStore(lease.runtime, genesis, capture, context), context, capture, protected)
        } catch (e: Throwable) { lease.close(); throw e }
    }
}
class ManagedMissionSession internal constructor(val lease: ManagedLease, val store: FileMissionStore,
    val context: ManagedStoreContext, val capture: LocalFileCapture?, val protectedPaths: List<Path>) : AutoCloseable {
    val rejectedReplies: RejectedReplies = RejectedReplies { claim, _, _ -> context.completeRejected(claim.id, capture) }
    override fun close() = lease.close()
}
