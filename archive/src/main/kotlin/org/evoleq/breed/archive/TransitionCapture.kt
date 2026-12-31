package org.evoleq.breed.archive

import org.evoleq.breed.versions.*
import java.io.DataInputStream
import java.io.DataOutputStream
import java.nio.file.Path
import java.time.Instant
import java.util.UUID

/** Provenance distinguishes the payload's old producer from the copying actor and new activation. */
data class CaptureBaseline(val transition: UUID, val template: String, val fromReady: String,
    val fromRelease: String, val fromGeneration: Long, val payloadOrigin: String,
    val checkpointRelease: String, val targetRelease: String, val targetGeneration: Long,
    val selectionId: String, val selectionHash: String, val selectionReady: String) {
    internal fun write(o: DataOutputStream) {
        listOf(transition.toString(), template, fromReady, fromRelease).forEach(o::writeUTF); o.writeLong(fromGeneration)
        listOf(payloadOrigin, checkpointRelease, targetRelease).forEach(o::writeUTF); o.writeLong(targetGeneration)
        listOf(selectionId, selectionHash, selectionReady).forEach(o::writeUTF)
    }
    companion object {
        internal fun read(i: DataInputStream) = CaptureBaseline(UUID.fromString(i.readUTF()), i.readUTF(), i.readUTF(), i.readUTF(), i.readLong(),
            i.readUTF(), i.readUTF(), i.readUTF(), i.readLong(), i.readUTF(), i.readUTF(), i.readUTF())
        internal fun from(k: TransitionTemplate) = CaptureBaseline(k.transition, k.hash, k.from, k.source.release, k.source.generation,
            managedHash(k.producer.encode()), k.target, k.target, k.generation, k.selectionId, k.selectionHash, k.selectionReady)
    }
}

/** Target-scoped local bridge. Source is read-only, target is a fresh floor2 root for exactly one T. */
class ManagedTransitionArchive internal constructor(private val control: ManagedControl,
    private val sourceConfig: ContinuousConfiguration, private val targetConfig: ContinuousConfiguration,
    private val synthetic: Boolean, private val checkpoint: (String) -> Unit = {}) : TransitionArchive {
    constructor(control: ManagedControl, source: ContinuousConfiguration, target: ContinuousConfiguration) : this(control, source, target, false)
    override fun validateNamespace(transitionRoot: Path) {
        val protected = listOf(sourceConfig, targetConfig).flatMap { cfg ->
            val rescue = requireNotNull(cfg.archive.rescue)
            listOfNotNull(cfg.stateRoot, cfg.source, cfg.archive.source, cfg.archive.destination, cfg.archive.delivery?.directory,
                rescue.spool, rescue.age.executable, rescue.age.recipients)
        }.map { it.toAbsolutePath().normalize() }
        managedRequire(protected.none { transitionRoot.startsWith(it) || it.startsWith(transitionRoot) }, ManagedCode.UNSAFE)
    }
    private val maxImage = minOf(targetConfig.limits.maxSnapshotBytes, MANAGED_JOURNAL_BYTES.toLong()).toInt()
    private fun policy(config: ContinuousConfiguration) = managedHash(("managed-capture-1:${config.policyHash()}:${control.roots.controlId}:${control.roots.missionsId}").toByteArray())
    private fun floor(config: ContinuousConfiguration): Int {
        val marker = ManagedFiles.read(config.stateRoot.resolve(".breed-continuous-id"), 128).toString(Charsets.UTF_8)
        return when (marker) {
            "breed-managed-capture-root-1:${config.installationId}\n" -> 1
            "breed-managed-capture-root-2:${config.installationId}\n" -> 2
            else -> throw ManagedFailure(ManagedCode.RECOVERY_REQUIRED)
        }
    }
    private fun history(config: ContinuousConfiguration) = ContinuousStore(config, synthetic, managedControl = control,
        managedFloor = floor(config), readOnlyHistory = true)
    override fun prepare(source: ReadyBinding, journal: ByteArray): ArchiveTransitionPlan {
        requireBoundCaptureSemantics(sourceConfig, control, source)
        managedRequire(source.archivePolicy == policy(sourceConfig) && journal.size <= maxImage, ManagedCode.DENIED)
        managedRequire(sourceConfig.copy(stateRoot = targetConfig.stateRoot, installationId = targetConfig.installationId) == targetConfig,
            ManagedCode.UNSUPPORTED) // Only the two storage coordinates may change.
        managedRequire(sourceConfig.stateRoot != targetConfig.stateRoot && sourceConfig.installationId != targetConfig.installationId)
        ManagedFiles.localRoot(targetConfig.stateRoot, targetConfig.localPersistentConfirmed)
        managedRequire(ManagedFiles.names(targetConfig.stateRoot, 1).isEmpty(), ManagedCode.CONFLICT)
        val external = listOfNotNull(control.roots.control, control.roots.missions, sourceConfig.stateRoot,
            targetConfig.archive.destination, targetConfig.archive.delivery?.directory, targetConfig.archive.rescue?.spool)
        managedRequire(external.none { targetConfig.stateRoot.startsWith(it) || it.startsWith(targetConfig.stateRoot) }, ManagedCode.UNSAFE)
        managedRequire(control.history(source).none { it.activation?.archiveRoute == targetConfig.stateRoot.toString() })
        val old = history(sourceConfig)
        val reg = old.historicalRegistration(source.plan.registration)
        old.validateEnrollment(reg)
        val tail = old.lockedReadOnly { sourceTail(old, reg, journal, source) }
        val targetReg = ArchiveRegistration(reg.id, reg.runtime, reg.project, reg.mission, targetConfig.policyHash())
        val route = ManagedFiles.encode("breed-transition-capture-route-1", MANAGED_PROFILE_BYTES) { o ->
            listOf(sourceConfig.stateRoot.toString(), sourceConfig.installationId.toString(), targetConfig.stateRoot.toString(),
                targetConfig.installationId.toString(), source.archivePolicy, policy(targetConfig), targetConfig.policyHash(),
                reg.project, reg.mission, semanticPolicy(sourceConfig), semanticPolicy(targetConfig)).forEach(o::writeUTF)
        }
        return ArchiveTransitionPlan(policy(targetConfig), targetConfig.stateRoot.toString(), route,
            old.marker(reg), targetMarker(targetReg), tail)
    }
    override fun recheck(template: TransitionTemplate, plan: ArchiveTransitionPlan, journal: ByteArray) {
        verifyRoute(template, plan)
        managedRequire(ManagedFiles.names(targetConfig.stateRoot, 1).isEmpty(), ManagedCode.RECOVERY_REQUIRED)
        val old = history(sourceConfig)
        val reg = old.historicalRegistration(template.source.plan.registration)
        old.validateEnrollment(reg)
        managedRequire(old.lockedReadOnly { sourceTail(old, reg, journal, template.source) }.contentEquals(plan.sourceTail), ManagedCode.STALE)
        managedRequire(ManagedFiles.read(reg.runtime.resolve(".breed-capture-required"), 4096).contentEquals(plan.sourceMarker))
        markerCapacity(template)
    }
    private fun verifyRoute(k: TransitionTemplate, plan: ArchiveTransitionPlan) {
        requireBoundCaptureSemantics(sourceConfig, control, k.source)
        managedRequire(sourceConfig.copy(stateRoot = targetConfig.stateRoot, installationId = targetConfig.installationId) == targetConfig)
        managedRequire(k.archivePolicy == policy(targetConfig) && k.source.archivePolicy == policy(sourceConfig) && k.archiveRoute == targetConfig.stateRoot.toString())
        val fields = ManagedFiles.decode(plan.description, "breed-transition-capture-route-1", MANAGED_PROFILE_BYTES) { i -> List(11) { i.readUTF() } }
        managedRequire(fields.take(7) == listOf(sourceConfig.stateRoot.toString(), sourceConfig.installationId.toString(), targetConfig.stateRoot.toString(),
            targetConfig.installationId.toString(), k.source.archivePolicy, k.archivePolicy, targetConfig.policyHash()))
        managedRequire(fields[9] == semanticPolicy(sourceConfig) && fields[10] == semanticPolicy(targetConfig))
        val reg = ArchiveRegistration(k.source.plan.registration, control.runtime(k.source.plan), fields[7], fields[8], targetConfig.policyHash())
        managedRequire(plan.policy == k.archivePolicy && plan.route == k.archiveRoute && plan.targetMarker.contentEquals(targetMarker(reg)))
    }
    private fun targetMarker(reg: ArchiveRegistration) = ("breed-capture-required-1\ninstallation=${targetConfig.installationId}\nregistration=${reg.id}\nEND\n").toByteArray()
    private fun markerCapacity(k: TransitionTemplate) {
        val scratch = control.scratch(k.source.plan)
        val names = ManagedFiles.names(scratch, 129)
        managedRequire(names.size + 64 <= 128 && names.sumOf { ManagedFiles.size(scratch.resolve(it)) } + 1_048_576 <= 160L * 1024 * 1024, ManagedCode.CAPACITY)
    }
    private fun sourceTail(store: ContinuousStore, reg: ArchiveRegistration, journal: ByteArray, binding: ReadyBinding): ByteArray {
        val records = store.files("captures").filter { it.fileName.toString().contains("-${reg.id}-") && it.toString().endsWith(".reserved") }.map { store.decode(it, true) }.sortedBy { it.sequence }
        managedRequire(records.size <= sourceConfig.limits.maxCapturesPerMission)
        for (c in records) {
            val abandoned = store.root.resolve("captures/${c.id}.ABANDONED")
            if (ManagedFiles.exists(abandoned)) { managedRequire(!ManagedFiles.exists(store.recordPath(c))); continue }
            managedRequire(ManagedFiles.exists(store.recordPath(c)) && store.decode(store.recordPath(c)) == c)
            managedRequire(store.state(c) in setOf(CaptureState.COMMITTED, CaptureState.NO_CHANGE, CaptureState.NOT_COMMITTED), ManagedCode.BUSY)
            verifyCapture(store, c)
        }
        val last = records.lastOrNull { it.name == "mission.bin" && ManagedFiles.exists(store.recordPath(it)) }
            ?: throw ManagedFailure(ManagedCode.RECOVERY_REQUIRED)
        managedRequire((if (store.state(last) == CaptureState.NOT_COMMITTED) last.before else last.after) == managedHash(journal))
        val old = if (store.managedFloor == 2) validatedTransitionCaptureBudget(store, binding) else Triple(0L, 0L, 0L)
        val slots = old.first + records.size
        val owner = old.second + records.count { it.baseline == null && it.origin?.kind in setOf("OWNER", "RECOVERY") }
        val sourceSlot = (if (store.managedFloor == 1) sourceConfig.limits.maxSnapshotBytes else minOf(sourceConfig.limits.maxSnapshotBytes, MANAGED_JOURNAL_BYTES.toLong())) * 2 + 2_097_152
        val bytes = old.third + records.size * sourceSlot
        requireTransitionHeadroom(targetConfig, slots, owner, bytes)
        return ManagedFiles.encode("breed-transition-source-tail-1") { o ->
            o.writeLong(slots); o.writeLong(owner); o.writeLong(bytes)
            o.writeUTF(managedHash(ManagedFiles.encode("breed-transition-tail-records-1", MANAGED_JOURNAL_BYTES) { x ->
                records.forEach { x.writeUTF(managedHash(store.encode(it))); x.writeUTF(if (ManagedFiles.exists(store.recordPath(it))) store.state(it).name else "ABANDONED") }
            }))
        }
    }
    override fun complete(template: TransitionTemplate, plan: ArchiveTransitionPlan, journal: ByteArray): ByteArray {
        val k = template; verifyRoute(k, plan)
        managedRequire(managedHash(journal) == k.journal && journal.size == k.journalBytes && journal.size <= maxImage)
        val markerPath = targetConfig.stateRoot.resolve(".breed-continuous-id")
        val rootMarker = "breed-managed-capture-root-2:${targetConfig.installationId}\n".toByteArray()
        if (!ManagedFiles.exists(markerPath)) {
            managedRequire(ManagedFiles.names(targetConfig.stateRoot, 1).isEmpty())
            ManagedFiles.write(markerPath, rootMarker)
        } else managedRequire(ManagedFiles.read(markerPath, 128).contentEquals(rootMarker))
        val store = ContinuousStore(targetConfig, synthetic, managedControl = control, managedFloor = 2)
        return store.locked {
            val fields = ManagedFiles.decode(plan.description, "breed-transition-capture-route-1", MANAGED_PROFILE_BYTES) { i -> List(11) { i.readUTF() } }
            val reg = ArchiveRegistration(k.source.plan.registration, control.runtime(k.source.plan), fields[7], fields[8], targetConfig.policyHash())
            val key = store.registrationKey(reg.runtime)
            val enrollment = ManagedFiles.encode("breed-transition-enrollment-1") { o ->
                o.writeUTF(k.transition.toString()); o.writeUTF(k.hash); o.writeUTF(k.from); o.writeUTF(k.journal)
                o.writeUTF(k.source.plan.mission.toString()); o.writeUTF(k.source.plan.birth.toString()); o.writeUTF(reg.id.toString())
            }
            store.publish("enrollments", "transition-owner", enrollment)
            val known = store.lookup(reg.runtime)
            managedRequire(known == null || known == reg)
            managedRequire(store.files("enrollments").none { it.toString().endsWith(".registration") && it != store.root.resolve("enrollments/$key.registration") })
            store.publish("enrollments", "$key.registration", store.registrationBytes(reg))
            store.publish("enrollments", "$key.transition", enrollment)
            store.publish("enrollments", "$key.managed", k.source.plan.encode())
            val budgets = ManagedFiles.decode(plan.sourceTail, "breed-transition-source-tail-1") { i ->
                Triple(i.readLong(), i.readLong(), i.readLong()).also { i.readUTF() }
            }
            store.publish("enrollments", "transition-budget", ManagedFiles.encode("breed-transition-capture-budget-1") { o ->
                o.writeLong(budgets.first); o.writeLong(budgets.second); o.writeLong(budgets.third)
            })
            checkpoint("REGISTERED")
            val marker = reg.runtime.resolve(".breed-capture-required")
            val live = ManagedFiles.read(marker, 4096)
            managedRequire(live.contentEquals(plan.sourceMarker) || live.contentEquals(plan.targetMarker))
            if (live.contentEquals(plan.sourceMarker)) {
                // No target seed may have advanced while the old marker is still observed.
                managedRequire(store.files("captures").isEmpty())
                ManagedFiles.compareCaptureMarker(marker, live, plan.targetMarker, control.scratch(k.source.plan), k.transition)
            }
            checkpoint("MARKER")
            store.publish("enrollments", "$key.enrolled", plan.targetMarker); store.validateEnrollment(reg)
            checkpoint("ENROLLED")
            requireTransitionHeadroom(targetConfig, budgets.first, budgets.second, budgets.third)
            val seed = seed(store, reg, k, journal, budgets)
            val proof = ManagedFiles.encode("breed-transition-seed-witness-1") { o ->
                o.writeUTF(k.hash); o.writeUTF(targetConfig.installationId.toString()); o.writeUTF(k.archivePolicy); o.writeUTF(managedHash(store.encode(seed)))
                o.writeLong(seed.sequence); o.writeUTF(seed.id.toString()); o.writeUTF(seed.preparedAt)
            }
            store.publish("enrollments", "transition-seed", proof)
            proof
        }
    }
    private fun seed(store: ContinuousStore, reg: ArchiveRegistration, k: TransitionTemplate, journal: ByteArray, budget: Triple<Long, Long, Long>): QueuedCapture {
        val records = store.files("captures").filter { it.toString().endsWith(".reserved") }.map { store.decode(it, true) }
        managedRequire(records.size <= 8 && records.all { it.id in k.captureAttempts && it.registration == reg.id && it.baseline == CaptureBaseline.from(k) })
        val prepared = records.filter { ManagedFiles.exists(store.recordPath(it)) }
        managedRequire(prepared.size <= 1)
        if (prepared.isNotEmpty()) return confirmSeed(store, reg, k, prepared.single())
        for (id in k.captureAttempts) {
            val abandoned = store.root.resolve("captures/$id.ABANDONED")
            if (ManagedFiles.exists(abandoned)) continue
            var c = records.singleOrNull { it.id == id }
            if (c == null) {
                val inherited = ManagedFiles.decode(ManagedFiles.read(store.root.resolve("enrollments/transition-budget")), "breed-transition-capture-budget-1") { i ->
                    Triple(i.readLong(), i.readLong(), i.readLong())
                }
                managedRequire(inherited == budget)
                requireTransitionHeadroom(targetConfig, budget.first, budget.second, budget.third)
                managedRequire(store.files("captures").count { it.toString().endsWith(".reserved") } < 8, ManagedCode.CAPACITY)
                store.capacity(journal.size * 2L + 131_072)
                val seq = (store.files("captures").filter { it.toString().endsWith(".reserved") }.map { store.decode(it, true) }.maxOfOrNull { it.sequence } ?: 0) + 1
                c = QueuedCapture(seq, reg.id, id, "mission.bin", null, k.journal, journal.size.toLong(), Instant.now().toString(), k.revision,
                    "TRANSITION_BASELINE", k.producer.label, k.producer, CaptureBaseline.from(k))
                ManagedFiles.publish(store.root.resolve("captures/$seq-${reg.id}-$id.reserved"), store.encode(c)); checkpoint("RESERVED")
            }
            managedRequire(c.after == k.journal && c.bytes == journal.size.toLong() && c.origin == k.producer)
            val payload = store.payload(c)
            if (!ManagedFiles.exists(payload)) { ManagedFiles.write(payload, journal); checkpoint("BLOB") }
            val descriptor = captureDescriptor(store, c)
            if (!ManagedFiles.read(payload, maxImage).contentEquals(journal) ||
                ManagedFiles.exists(store.descriptor(c)) && !ManagedFiles.read(store.descriptor(c)).contentEquals(descriptor)) {
                ManagedFiles.publish(abandoned, "ABANDONED".toByteArray()); continue
            }
            ManagedFiles.publish(store.descriptor(c), descriptor); checkpoint("DESCRIPTOR")
            ManagedFiles.publish(store.recordPath(c), store.encode(c)); checkpoint("PREPARED")
            return confirmSeed(store, reg, k, c)
        }
        throw ManagedFailure(ManagedCode.CAPACITY)
    }
    private fun confirmSeed(store: ContinuousStore, reg: ArchiveRegistration, k: TransitionTemplate, c: QueuedCapture): QueuedCapture {
        managedRequire(c.baseline == CaptureBaseline.from(k) && c.origin == k.producer && c.after == k.journal && c.before == null)
        verifyCapture(store, c)
        managedRequire(store.observe(reg, "mission.bin") == k.journal && ManagedFiles.read(reg.runtime.resolve(".breed-capture-required"), 4096).contentEquals(store.marker(reg)))
        managedRequire(store.state(c) in setOf(CaptureState.PREPARED, CaptureState.COMMITTED))
        store.finish(c, CaptureState.COMMITTED); checkpoint("COMMITTED"); return c
    }
    override fun validateActivated(binding: ReadyBinding, seed: ByteArray) {
        managedRequire(binding.archivePolicy == policy(targetConfig) && binding.activation?.archiveRoute == targetConfig.stateRoot.toString())
        val activation = requireNotNull(binding.activation)
        val store = history(targetConfig)
        val reg = store.historicalRegistration(binding.plan.registration)
        val c = store.captures(reg).single { it.baseline?.transition == activation.transition }
        managedRequire(c.baseline?.targetRelease == binding.release && c.baseline.targetGeneration == binding.generation && store.state(c) == CaptureState.COMMITTED)
        verifyCapture(store, c)
        managedRequire(ManagedFiles.read(store.root.resolve("enrollments/transition-seed")).contentEquals(seed) && managedHash(seed) == activation.seed)
        managedRequire(ManagedFiles.read(reg.runtime.resolve(".breed-capture-required"), 4096).contentEquals(store.marker(reg)))
    }
}

internal fun captureDescriptor(store: ContinuousStore, c: QueuedCapture) = ManagedFiles.encode(if (store.managedFloor == 1) "breed-managed-capture-descriptor-1" else "breed-managed-capture-descriptor-2") { o ->
    val bytes = store.encode(c); o.writeInt(bytes.size); o.write(bytes)
}
internal fun verifyCapture(store: ContinuousStore, c: QueuedCapture) {
    managedRequire(ManagedFiles.read(store.root.resolve("captures/${c.sequence}-${c.registration}-${c.id}.reserved")).contentEquals(store.encode(c)))
    managedRequire(ManagedFiles.read(store.recordPath(c)).contentEquals(store.encode(c)))
    managedRequire(ManagedFiles.read(store.payload(c), MANAGED_JOURNAL_BYTES).let { it.size.toLong() == c.bytes && managedHash(it) == c.after })
    managedRequire(ManagedFiles.read(store.descriptor(c)).contentEquals(captureDescriptor(store, c)))
    managedRequire(c.breedVersion == c.origin?.label)
}
/** Local historical reader. Does not create locks/directories or require the current live capture marker. */
class ManagedCaptureHistory internal constructor(config: ContinuousConfiguration, private val control: ManagedControl, synthetic: Boolean) {
    constructor(config: ContinuousConfiguration, control: ManagedControl) : this(config, control, false)
    private val marker = ManagedFiles.read(config.stateRoot.resolve(".breed-continuous-id"), 128).toString(Charsets.UTF_8)
    private val floor = if (marker == "breed-managed-capture-root-1:${config.installationId}\n") 1 else 2
    private val store = ContinuousStore(config, synthetic, managedControl = control, managedFloor = floor, readOnlyHistory = true)
    /** Optional local projection only; it neither changes worker selections nor grants export. */
    fun provenance(registration: UUID, capture: UUID, boundary: ManagedProvenanceBoundary,
        originalProducerManifest: ByteArray? = null): ProvenanceRequest =
        captureProvenanceRequest(store, control, registration, capture, boundary, originalProducerManifest)
    fun eligible(registration: UUID): List<QueuedCapture> {
        val reg = store.historicalRegistration(registration)
        return store.captures(reg).filter { store.state(it) == CaptureState.COMMITTED && store.exportEligible(it) }.onEach { verifyCapture(store, it) }
    }
}

/** Caller holds target admission→producer→journal and this capture-root lock. */
private fun ManagedFiles.compareCaptureMarker(path: Path, expected: ByteArray, replacement: ByteArray, scratch: Path, t: UUID) {
    managedRequire(read(path, 4096).contentEquals(expected))
    for (slot in 0 until 8) {
        val stage = scratch.resolve("capture-marker-$t.pending-$slot")
        if (exists(stage)) { if (!read(stage, 4096).contentEquals(replacement)) continue } else write(stage, replacement)
        managedRequire(read(stage, 4096).contentEquals(replacement) && read(path, 4096).contentEquals(expected))
        replace(stage, path); managedRequire(read(path, 4096).contentEquals(replacement)); return
    }
    throw ManagedFailure(ManagedCode.CAPACITY)
}
internal fun ManagedContinuousStore.validateTransitionReady(binding: ReadyBinding) {
    val a = requireNotNull(binding.activation)
    managedRequire(a.archiveRoute == config.stateRoot.toString())
    validatedTransitionCaptureBudget(store, binding)
    val reg = store.historicalRegistration(binding.plan.registration)
    val seed = store.captures(reg).single { it.baseline?.transition == a.transition }
    managedRequire(seed.baseline?.targetRelease == binding.release && seed.baseline.targetGeneration == binding.generation &&
        store.state(seed) == CaptureState.COMMITTED)
    verifyCapture(store, seed)
    managedRequire(managedHash(ManagedFiles.read(store.root.resolve("enrollments/transition-seed"))) == a.seed)
    store.validateEnrollment(reg)
}

internal fun transitionSeedMatches(proof: ByteArray, store: ContinuousStore, seed: QueuedCapture): Boolean =
    ManagedFiles.decode(proof, "breed-transition-seed-witness-1") { i ->
        val template = i.readUTF(); val root = i.readUTF(); val policy = i.readUTF(); val record = i.readUTF()
        val sequence = i.readLong(); val id = i.readUTF(); val time = i.readUTF()
        template == seed.baseline?.template && root == store.config.installationId.toString() &&
            policy == managedHash(("managed-capture-1:${store.config.policyHash()}:${store.managedControl!!.roots.controlId}:${store.managedControl.roots.missionsId}").toByteArray()) &&
            record == managedHash(store.encode(seed)) && sequence == seed.sequence && id == seed.id.toString() && time == seed.preparedAt
    }

/** Full semantic declaration, including destination and limits omitted from the older capture policy hash. */
internal fun semanticPolicy(config: ContinuousConfiguration): String = managedHash(ManagedFiles.encode("breed-transition-capture-semantics-1", MANAGED_PROFILE_BYTES) { o ->
    val a = config.archive; val r = requireNotNull(a.rescue)
    listOf(config.missionRoot.toString(), config.classification.name, config.classificationReason, config.breedVersion,
        config.localPersistentConfirmed.toString(), config.limits.toString(), a.destination?.toString() ?: "NONE", a.source?.toString() ?: "NONE",
        config.source?.toString() ?: "NONE", a.delivery?.toString() ?: "NONE", r.spool.toString(), r.spoolId,
        r.localPersistentConfirmed.toString(), r.age.toString(), r.limits.toString(), a.request.limits.toString()).forEach(o::writeUTF)
    o.writeInt(a.request.roots.size)
    a.request.roots.forEach { o.writeUTF(it.path.toString()); o.writeInt(it.priority); o.writeUTF(it.classification.name); o.writeUTF(it.reason) }
    for (names in listOf(a.request.configurationNames, a.request.evidenceNames)) { o.writeInt(names.size); names.sorted().forEach(o::writeUTF) }
})

/** All old capture roots stay protected even after the active capture route changes again. */
fun managedCaptureLineagePaths(control: ManagedControl, binding: ReadyBinding): List<Path> = control.history(binding)
    .filter { it.activation != null && it.archivePolicy != "OFF" }.flatMap { epoch ->
        ManagedFiles.decode(control.transitionInput(epoch, TransitionInputKind.ARCHIVE_ROUTE), "breed-transition-capture-route-1", MANAGED_PROFILE_BYTES) { i ->
            val fields = List(11) { i.readUTF() }
            listOf(Path.of(fields[0]), Path.of(fields[2])).onEach { managedRequire(it.isAbsolute && it == it.normalize()) }
        }
    }.distinct()

/** Same closed ledger before Fence and before every seed reservation; no emergency-credit reset. */
private fun requireTransitionHeadroom(config: ContinuousConfiguration, slots: Long, owner: Long, bytes: Long) {
    val targetSlot = minOf(config.limits.maxSnapshotBytes, MANAGED_JOURNAL_BYTES.toLong()) * 2 + 2_097_152
    val reservedSlots = slots + 8 + 4 - owner
    val reservedBytes = bytes + (8 + 4 - owner) * targetSlot + 1_048_576
    managedRequire(slots >= 0 && bytes >= 0 && owner in 0..4 && reservedSlots <= config.limits.maxCaptures &&
        reservedSlots <= config.limits.maxCapturesPerMission && config.limits.maxRegistrations >= 1 &&
        reservedBytes <= minOf(config.limits.maxStoredBytes, 512L * 1024 * 1024), ManagedCode.CAPACITY)
}

internal fun validatedTransitionCaptureBudget(store: ContinuousStore, binding: ReadyBinding): Triple<Long, Long, Long> {
    requireBoundCaptureSemantics(store.config, requireNotNull(store.managedControl), binding)
    managedRequire(binding.activation?.archiveRoute == store.root.toString())
    val original = store.managedControl!!.transitionInput(binding, TransitionInputKind.SOURCE_TAIL)
    val expected = ManagedFiles.decode(original, "breed-transition-source-tail-1") { i ->
        Triple(i.readLong(), i.readLong(), i.readLong()).also { i.readUTF() }
    }
    val actual = ManagedFiles.decode(ManagedFiles.read(store.root.resolve("enrollments/transition-budget")), "breed-transition-capture-budget-1") { i ->
        Triple(i.readLong(), i.readLong(), i.readLong())
    }
    managedRequire(actual == expected)
    return expected
}

/** Gen1 has no complete historical config seal. Gen2+ must match the full semantics P4 actually froze. */
internal fun requireBoundCaptureSemantics(config: ContinuousConfiguration, control: ManagedControl, binding: ReadyBinding) {
    val a = binding.activation ?: return
    managedRequire(a.archiveRoute == config.stateRoot.toString(), ManagedCode.DENIED)
    val route = control.transitionInput(binding, TransitionInputKind.ARCHIVE_ROUTE)
    val fields = ManagedFiles.decode(route, "breed-transition-capture-route-1", MANAGED_PROFILE_BYTES) { i -> List(11) { i.readUTF() } }
    managedRequire(fields[2] == config.stateRoot.toString() && fields[3] == config.installationId.toString() &&
        fields[10] == semanticPolicy(config), ManagedCode.DENIED)
}
