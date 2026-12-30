package org.evoleq.breed.archive

import org.evoleq.breed.versions.*
import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant
import java.util.UUID

/** New registry floor. Never opens, upgrades or adopts a legacy #77 registry. */
class ManagedContinuousStore internal constructor(val config: ContinuousConfiguration, private val control: ManagedControl,
    synthetic: Boolean, private val checkpoint: (String) -> Unit = {}) {
    constructor(config: ContinuousConfiguration, control: ManagedControl) : this(config, control, false)
    private val imageLimit = minOf(config.limits.maxSnapshotBytes, MANAGED_JOURNAL_BYTES.toLong())
    val store: ContinuousStore
    internal val floor: Int
    init {
        managedRequire(config.missionRoot == control.roots.missions)
        managedRequire(listOf(control.roots.control, control.roots.missions).none {
            config.stateRoot.startsWith(it) || it.startsWith(config.stateRoot)
        }, ManagedCode.UNSAFE)
        val rescue = requireNotNull(config.archive.rescue)
        val external = listOfNotNull(config.stateRoot, rescue.spool, rescue.age.executable, rescue.age.recipients,
            config.archive.destination, config.archive.delivery?.directory, config.source, config.archive.source)
            .map { it.toAbsolutePath().normalize() }
        managedRequire(external.none { it.startsWith(control.roots.control) || control.roots.control.startsWith(it) }, ManagedCode.UNSAFE)
        val marker = ManagedFiles.read(config.stateRoot.resolve(".breed-continuous-id"), 128).toString(Charsets.UTF_8)
        floor = when (marker) {
            "breed-managed-capture-root-1:${config.installationId}\n" -> 1
            "breed-managed-capture-root-2:${config.installationId}\n" -> 2
            else -> throw ManagedFailure(ManagedCode.RECOVERY_REQUIRED)
        }
        store = ContinuousStore(config, synthetic, managedControl = control, managedFloor = floor)
    }
    val policy: String get() = managedHash(("managed-capture-1:${config.policyHash()}:${control.roots.controlId}:${control.roots.missionsId}").toByteArray())
    fun captureMarker(p: BirthPlan): ByteArray = store.marker(registration(p, "", ""))
    private fun registration(p: BirthPlan, project: String, mission: String) =
        ArchiveRegistration(p.registration, control.runtime(p), project, mission, config.policyHash())
    /** Resource owner holds admission→producer→journal BEFORE entering this global capture exclusion. */
    fun <T> birth(p: BirthPlan, action: (ManagedBirthCapture) -> T): T = store.locked {
        managedRequire(floor == 1 && p.archivePolicy == policy)
        val scope = ManagedBirthCapture(this, p)
        try { action(scope) } finally { scope.open = false }
    }
    internal fun context(p: BirthPlan) = store.root.resolve("enrollments/${store.registrationKey(control.runtime(p))}.managed")
    internal fun register(p: BirthPlan, project: String, mission: String): ArchiveRegistration {
        val reg = registration(p, project, mission)
        managedRequire(project.length in 1..1024 && mission.length in 1..1024)
        val known = store.lookup(reg.runtime)
        if (known == null) {
            managedRequire(!ManagedFiles.exists(reg.runtime), ManagedCode.CONFLICT)
            val count = store.files("enrollments").count { it.toString().endsWith(".registration") }
            managedRequire(count < config.limits.maxRegistrations, ManagedCode.CAPACITY)
            budget(extraRegistration = true)
            store.publish("enrollments", "${store.registrationKey(reg.runtime)}.registration", store.registrationBytes(reg))
        } else managedRequire(known == reg)
        publish(context(p), p.encode())
        return reg
    }
    internal fun enrolled(p: BirthPlan, reg: ArchiveRegistration) {
        managedRequire(ManagedFiles.read(context(p)).contentEquals(p.encode()))
        control.validateRuntime(p, true)
        managedRequire(ManagedFiles.read(reg.runtime.resolve(".breed-capture-required")).contentEquals(store.marker(reg)))
        publish(store.root.resolve("enrollments/${store.registrationKey(reg.runtime)}.enrolled"), store.marker(reg))
        store.validateEnrollment(reg)
    }
    private fun reservations(): List<QueuedCapture> = store.files("captures").filter { it.toString().endsWith(".reserved") }.map { store.decode(it, true) }
    private fun perSlot(): Long = (if (floor == 1) config.limits.maxSnapshotBytes else imageLimit) * 2 + 2_097_152
    /** Reserve unused four-slot Owner recovery budget at registration, independent of normal work. */
    private fun budget(extraRegistration: Boolean = false, extra: Int = 0, reg: UUID? = null, owner: Boolean = false, mission: UUID? = null) {
        val records = reservations()
        val inherited = if (floor == 2) validatedTransitionCaptureBudget(store,
            requireNotNull(control.binding(requireNotNull(mission)))) else Triple(0L, 0L, 0L)
        val registrations = store.files("enrollments").count { it.toString().endsWith(".registration") } + if (extraRegistration) 1 else 0
        val ownerUsed = inherited.second.toInt() + records.count { it.baseline == null && it.origin?.kind in setOf("OWNER", "RECOVERY") }
        val unusedOwner = registrations * 4 - ownerUsed
        val additional = if (owner) 0 else extra
        managedRequire(records.size.toLong() + inherited.first + unusedOwner + additional <= config.limits.maxCaptures, ManagedCode.CAPACITY)
        managedRequire(inherited.third + (records.size.toLong() + unusedOwner + additional) * perSlot() <= (if (floor == 1) config.limits.maxStoredBytes else minOf(config.limits.maxStoredBytes, 512L * 1024 * 1024)), ManagedCode.CAPACITY)
        if (reg != null) {
            val mine = records.filter { it.registration == reg }
            val ownUsed = inherited.second.toInt() + mine.count { it.baseline == null && it.origin?.kind in setOf("OWNER", "RECOVERY") }
            managedRequire(mine.size + inherited.first + 4 - ownUsed + additional <= config.limits.maxCapturesPerMission, ManagedCode.CAPACITY)
            if (owner) managedRequire(ownUsed < 4, ManagedCode.CAPACITY)
        }
        store.capacity(if (extraRegistration) 131_072 else 0)
    }
    private fun publish(path: Path, bytes: ByteArray) {
        store.capacity(bytes.size * 9L)
        ManagedFiles.publish(path, bytes)
    }
    internal fun initial(p: BirthPlan, reg: ArchiveRegistration): QueuedCapture {
        control.validateRuntime(p, true); store.validateEnrollment(reg)
        managedRequire(control.binding(p.mission) == null)
        val known = store.captures(reg)
        managedRequire(known.all { it.origin?.kind == "BIRTH" } && known.size <= 1)
        if (known.isNotEmpty()) {
            val c = known.single(); validate(p, c)
            managedRequire(c.after == p.initial && c.before == null && c.name == "mission.bin")
            confirm(p, reg, c); return c
        }
        val image = ManagedFiles.read(reg.runtime.resolve("mission.bin"), imageLimit.toInt())
        return prepareLocked(p, reg, "mission.bin", null, image, control.origin(p, "BIRTH"), 0, "BIRTH", p.captureAttempts).also { confirm(p, reg, it) }
    }
    internal fun validate(p: BirthPlan, record: QueuedCapture) {
        managedRequire(ManagedFiles.read(store.root.resolve("captures/${record.sequence}-${record.registration}-${record.id}.reserved")).contentEquals(store.encode(record)))
        managedRequire(record.breedVersion == record.origin?.label)
        managedRequire(record.registration == p.registration && record.origin?.mission == p.mission && record.origin.birth == p.birth &&
            record.origin.profile == p.profile)
        val origin = requireNotNull(record.origin)
        if (floor == 1) managedRequire(origin.release == p.release && origin.generation == 1L)
        else managedRequire(control.history(requireNotNull(control.binding(p.mission))).any {
            it.release == origin.release && it.generation == origin.generation
        })
        managedRequire(ManagedFiles.read(store.payload(record), imageLimit.toInt()).let { it.size.toLong() == record.bytes && managedHash(it) == record.after })
        managedRequire(ManagedFiles.read(store.descriptor(record)).contentEquals(descriptor(record)))
    }
    private fun descriptor(c: QueuedCapture): ByteArray = captureDescriptor(store, c)
    private fun prepareLocked(p: BirthPlan, reg: ArchiveRegistration, name: String, before: String?, image: ByteArray,
        origin: ManagedOrigin, revision: Long?, phase: String?, attempts: List<UUID>): QueuedCapture {
        managedRequire(image.size.toLong() <= imageLimit, ManagedCode.CAPACITY)
        val records = reservations()
        val current = records.filter { it.id in attempts }
        for (old in current) {
            managedRequire(old.registration == reg.id && old.name == name && old.before == before && old.after == managedHash(image) && old.origin == origin)
            if (ManagedFiles.exists(store.recordPath(old))) { validate(p, old); return old }
        }
        for (id in attempts) {
            val abandoned = store.root.resolve("captures/$id.ABANDONED")
            if (ManagedFiles.exists(abandoned)) { managedRequire(ManagedFiles.read(abandoned).contentEquals("ABANDONED".toByteArray())); continue }
            var record = current.singleOrNull { it.id == id }
            if (record == null) {
                budget(extra = 1, reg = reg.id, owner = origin.kind in setOf("OWNER", "RECOVERY"), mission = p.mission)
                val sequence = (reservations().maxOfOrNull { it.sequence } ?: 0) + 1
                record = QueuedCapture(sequence, reg.id, id, name, before, managedHash(image), image.size.toLong(), Instant.now().toString(), revision, phase, origin.label, origin)
                publish(store.root.resolve("captures/$sequence-${reg.id}-$id.reserved"), store.encode(record))
                checkpoint("RESERVED")
            }
            val blob = store.payload(record)
            if (!ManagedFiles.exists(blob)) { ManagedFiles.write(blob, image); checkpoint("BLOB") }
            if (!ManagedFiles.read(blob, imageLimit.toInt()).contentEquals(image)) {
                publish(abandoned, "ABANDONED".toByteArray()); continue
            }
            val desc = store.descriptor(record)
            if (ManagedFiles.exists(desc) && !ManagedFiles.read(desc).contentEquals(descriptor(record))) {
                publish(abandoned, "ABANDONED".toByteArray()); continue
            }
            publish(desc, descriptor(record)); checkpoint("DESCRIPTOR")
            publish(store.recordPath(record), store.encode(record)); checkpoint("PREPARED")
            validate(p, record)
            if (before == record.after) store.finish(record, CaptureState.NO_CHANGE)
            return record
        }
        throw ManagedFailure(ManagedCode.CAPACITY)
    }
    internal fun confirm(p: BirthPlan, reg: ArchiveRegistration, c: QueuedCapture) {
        validate(p, c); store.validateEnrollment(reg)
        val observed = store.observe(reg, c.name)
        managedRequire(observed == c.after)
        val state = store.state(c)
        managedRequire(state in setOf(CaptureState.PREPARED, CaptureState.COMMITTED, CaptureState.NO_CHANGE))
        if (state != CaptureState.NO_CHANGE) { publish(store.root.resolve("captures/${c.id}.COMMITTED"), CaptureState.COMMITTED.name.toByteArray()); checkpoint("COMMITTED") }
    }
    /** Immutable initial witness, checked without taking a mission/control lock. H0 stays historical. */
    fun validateReady(binding: ReadyBinding) {
        managedRequire(binding.archivePolicy == policy)
        if (floor == 2) {
            validateTransitionReady(binding); return
        }
        val reg = store.registration(binding.plan.registration)
        managedRequire(ManagedFiles.read(context(binding.plan)).contentEquals(binding.plan.encode()))
        val initial = store.captures(reg).filter { it.origin?.kind == "BIRTH" }
        managedRequire(initial.size == 1)
        val record = initial.single(); validate(binding.plan, record)
        managedRequire(record.after == binding.plan.initial && record.before == null &&
            store.state(record) == CaptureState.COMMITTED && managedHash(store.encode(record)) == binding.initialCapture)
    }
    /** Called under the producer exclusion BEFORE entering the journal lock; no nested writer locks. */
    fun reconcileSupplemental(lease: ManagedLease) {
        lease.validate()
        if (floor == 2) requireBoundCaptureSemantics(config, control, lease.binding)
        val reg = store.registration(lease.plan.registration)
        val pending = store.captures(reg).filter { store.state(it) == CaptureState.PREPARED && it.name != "mission.bin" }.map { it.name }.distinct()
        for (name in pending) {
            managedRequire(name == "role-settings.log" || name.matches(Regex("rejected-replies/[A-Za-z0-9._-]{1,180}")))
            val file = reg.runtime.resolve(name)
            val lock = if (name == "role-settings.log") file else reg.runtime.resolve(".rejected-capture.lock")
            ManagedLocks.file(lock) { channel ->
                val hash = if (name == "role-settings.log") {
                    managedRequire(channel.size() in 0..imageLimit)
                    val buffer = java.nio.ByteBuffer.allocate(channel.size().toInt()); channel.position(0)
                    while (buffer.hasRemaining()) managedRequire(channel.read(buffer) >= 0)
                    managedHash(buffer.array())
                } else if (ManagedFiles.exists(file)) managedHash(ManagedFiles.read(file, imageLimit.toInt())) else null
                recover(lease, name, hash)
            }
        }
        // Pre-Prepared attempts cannot have published their candidate. Any other state is a contradiction.
        store.locked {
            for (record in reservations().filter { it.registration == reg.id && !ManagedFiles.exists(store.recordPath(it)) }) {
                val marker = store.root.resolve("captures/${record.id}.ABANDONED")
                if (!ManagedFiles.exists(marker)) {
                    managedRequire(store.observe(reg, record.name) == record.before)
                    publish(marker, "ABANDONED".toByteArray())
                }
            }
        }
    }
    fun recover(lease: ManagedLease, name: String, current: String?) = store.locked {
        lease.validate()
        if (floor == 2) requireBoundCaptureSemantics(config, control, lease.binding)
        val reg = store.registration(lease.plan.registration)
        managedRequire(ManagedFiles.read(context(lease.plan)).contentEquals(lease.plan.encode()))
        store.recoverLocked(reg, name, current)
    }
    fun prepare(lease: ManagedLease, name: String, before: String?, candidate: Path, origin: ManagedOrigin,
        revision: Long?, phase: String?): QueuedCapture = store.locked {
        lease.validate()
        if (floor == 2) requireBoundCaptureSemantics(config, control, lease.binding)
        val p = lease.plan; val reg = store.registration(p.registration)
        managedRequire(if (lease.access == ManagedAccess.OWNER_RECOVERY) origin.kind in setOf("OWNER", "RECOVERY") else origin.kind in setOf("DISPATCH", "SUPPLEMENTAL"))
        managedRequire(origin.mission == p.mission && origin.birth == p.birth && origin.release == lease.binding.release && origin.profile == p.profile && origin.generation == lease.binding.generation)
        managedRequire(name == "mission.bin" || name == "role-settings.log" || name.matches(Regex("rejected-replies/[A-Za-z0-9._-]{1,180}")))
        store.recoverLocked(reg, name, before)
        val image = ManagedFiles.read(candidate, imageLimit.toInt())
        // A single call attempts one image; a durable writeintent fixes IDs before any archive bytes.
        val intentName = "${managedHash((p.mission.toString() + candidate.fileName.toString() + name + origin.kind).toByteArray())}.attempts"
        val intent = store.root.resolve("enrollments/$intentName")
        val attempts = if (ManagedFiles.exists(intent)) ManagedFiles.decode(ManagedFiles.read(intent), "breed-managed-capture-attempts-1") { i ->
            managedRequire(i.readUTF() == managedHash(image) && i.readUTF() == managedHash(origin.encode()))
            List(8) { UUID.fromString(i.readUTF()) }
        } else List(8) { UUID.randomUUID() }.also { ids -> publish(intent, ManagedFiles.encode("breed-managed-capture-attempts-1") { o ->
            o.writeUTF(managedHash(image)); o.writeUTF(managedHash(origin.encode())); ids.forEach { o.writeUTF(it.toString()) }
        }) }
        prepareLocked(p, reg, name, before, image, origin, revision, phase, attempts)
    }
    fun committed(lease: ManagedLease, id: UUID) = store.locked {
        lease.validate()
        if (floor == 2) requireBoundCaptureSemantics(config, control, lease.binding)
        val reg = store.registration(lease.plan.registration)
        confirm(lease.plan, reg, store.captures(reg).single { it.id == id })
    }
    companion object {
        /** Explicit new-root setup only, no legacy marker rewrite or delivery capability. */
        fun provision(root: Path, id: UUID, localPersistentConfirmed: Boolean) {
            ManagedFiles.localRoot(root, localPersistentConfirmed)
            managedRequire(ManagedFiles.names(root, 1).isEmpty(), ManagedCode.CONFLICT)
            ManagedFiles.write(root.resolve(".breed-continuous-id"), "breed-managed-capture-root-1:$id\n".toByteArray())
        }
    }
}
class ManagedBirthCapture internal constructor(private val owner: ManagedContinuousStore, private val plan: BirthPlan) {
    @Volatile internal var open = true
    private fun check() = managedRequire(open, ManagedCode.STALE)
    fun register(project: String, mission: String): ArchiveRegistration { check(); return owner.register(plan, project, mission) }
    fun enrolled(reg: ArchiveRegistration) { check(); owner.enrolled(plan, reg) }
    fun initial(reg: ArchiveRegistration): QueuedCapture { check(); return owner.initial(plan, reg) }
    fun witness(record: QueuedCapture): String { check(); owner.validate(plan, record); return managedHash(owner.store.encode(record)) }
}
