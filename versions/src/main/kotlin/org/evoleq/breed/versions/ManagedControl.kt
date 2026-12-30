package org.evoleq.breed.versions

import java.nio.file.Path
import java.util.UUID

/** Trusted local integration supplies review/build approval; a manifest's own declaration is insufficient. */
fun interface ManagedReleaseAuthority {
    fun verify(release: String, executing: Boolean): ReleaseManifest
}
class CatalogReleaseAuthority(private val service: ReleaseService, private val catalog: ReleaseCatalog,
    approved: Set<String>) : ManagedReleaseAuthority {
    private val approved = approved.toSet()
    override fun verify(release: String, executing: Boolean): ReleaseManifest {
        managedRequire(release in approved, ManagedCode.DENIED)
        val manifest = service.manifest(catalog, release)
        managedRequire(manifest.profile != ReleaseProfile.LEGACY, ManagedCode.UNSUPPORTED)
        if (executing) {
            val expected = manifest.files.filter { it.path.startsWith("lib/") }
                .map { catalog.root.resolve(release).resolve(it.path).toString() }.toSet()
            val actual = System.getProperty("java.class.path").split(java.io.File.pathSeparator)
                .map { Path.of(it).toAbsolutePath().normalize().toString() }.toSet()
            managedRequire(actual == expected && Runtime.version().feature() == 21, ManagedCode.DENIED)
            val vm = java.lang.management.ManagementFactory.getRuntimeMXBean().inputArguments
            managedRequire(vm.size <= 16 && vm.all { it.matches(Regex("-Xm[xs][0-9]+[mMgG]")) ||
                it in setOf("-Dfile.encoding=UTF-8", "-Dorg.gradle.appname=pilot") }, ManagedCode.DENIED)
            val own = Path.of(ManagedControl::class.java.protectionDomain.codeSource.location.toURI())
            managedRequire(own.toString() in expected, ManagedCode.DENIED)
        }
        return manifest
    }
}

data class ManagedRoots(val control: Path, val missions: Path, val controlId: UUID, val missionsId: UUID,
    val localPersistentConfirmed: Boolean) {
    init {
        require(listOf(control, missions).all { it.isAbsolute && it == it.normalize() })
        require(!control.startsWith(missions) && !missions.startsWith(control) && controlId != missionsId)
    }
}
/** Limits may be lowered. Exhaustion preserves evidence rather than cleaning or silently widening them. */
data class ManagedLimits(val births: Int = 128, val selections: Int = 1024, val writes: Int = 64,
    val controlBytes: Long = 85_899_345_920, val runtimeBytes: Long = 412_316_860_416) {
    init { require(births in 1..128 && selections in 1..1024 && writes in 1..64 && controlBytes >= 1_048_576 && runtimeBytes >= 4096) }
}
enum class ManagedAccess { EXECUTE, OWNER_RECOVERY }
data class BirthPlan(val request: UUID, val mission: UUID, val birth: UUID, val registration: UUID,
    val release: String, val profile: String, val genesis: String, val initial: String, val initialBytes: Int,
    val archivePolicy: String, val defaultRef: String, val captureAttempts: List<UUID>) {
    init {
        require(listOf(release, profile, genesis, initial).all(::isHash))
        require(archivePolicy == "OFF" || isHash(archivePolicy))
        require(initialBytes in 1..MANAGED_OBJECT_BYTES && captureAttempts.size == 8 && captureAttempts.distinct().size == 8)
    }
    fun encode(): ByteArray = ManagedFiles.encode("breed-birth-plan-1") { out ->
        listOf(request, mission, birth, registration).forEach { out.writeUTF(it.toString()) }
        listOf(release, profile, genesis, initial).forEach(out::writeUTF)
        out.writeInt(initialBytes); out.writeUTF(archivePolicy); out.writeUTF(defaultRef)
        captureAttempts.forEach { out.writeUTF(it.toString()) }
    }
    companion object {
        fun decode(bytes: ByteArray): BirthPlan = ManagedFiles.decode(bytes, "breed-birth-plan-1") { i ->
            BirthPlan(UUID.fromString(i.readUTF()), UUID.fromString(i.readUTF()), UUID.fromString(i.readUTF()), UUID.fromString(i.readUTF()),
                i.readUTF(), i.readUTF(), i.readUTF(), i.readUTF(), i.readInt(), i.readUTF(), i.readUTF(), List(8) { UUID.fromString(i.readUTF()) })
        }
    }
}
data class ReadyBinding(val plan: BirthPlan, val controlId: UUID, val missionsId: UUID, val initialCapture: String,
    val admissionIdentity: String, val producerIdentity: String, val journalIdentity: String,
    val activation: ManagedActivation? = null) {
    val generation: Long get() = activation?.generation ?: 1
    val release: String get() = activation?.release ?: plan.release
    val archivePolicy: String get() = activation?.archivePolicy ?: plan.archivePolicy
    fun encode(): ByteArray = if (activation != null) ManagedFiles.encode("breed-managed-ready-2") { out ->
        val base = copy(activation = null).encode(); out.writeInt(base.size); out.write(base)
        activation.write(out)
    } else ManagedFiles.encode("breed-managed-ready-1") { out ->
        val p = plan.encode(); out.writeInt(p.size); out.write(p)
        out.writeUTF(controlId.toString()); out.writeUTF(missionsId.toString()); out.writeLong(generation); out.writeUTF(initialCapture)
        listOf(admissionIdentity, producerIdentity, journalIdentity).forEach(out::writeUTF)
    }
    companion object {
        fun decode(bytes: ByteArray): ReadyBinding {
            if (ManagedFiles.magic(bytes) == "breed-managed-ready-2") return ManagedFiles.decode(bytes, "breed-managed-ready-2") { i ->
                val original = i.boundedBytes(MANAGED_RECORD_BYTES)
                managedRequire(ManagedFiles.magic(original) == "breed-managed-ready-1")
                val base = decode(original); managedRequire(base.activation == null)
                base.copy(activation = ManagedActivation.read(i))
            }
            return ManagedFiles.decode(bytes, "breed-managed-ready-1") { i ->
            val n = i.readInt(); managedRequire(n in 1..MANAGED_RECORD_BYTES)
            val p = ByteArray(n); i.readFully(p)
            val control = UUID.fromString(i.readUTF()); val missions = UUID.fromString(i.readUTF())
            managedRequire(i.readLong() == 1L)
            ReadyBinding(BirthPlan.decode(p), control, missions, i.readUTF(), i.readUTF(), i.readUTF(), i.readUTF())
            }
        }
    }
}
data class ManagedOrigin(val mission: UUID, val birth: UUID, val release: String, val profile: String,
    val generation: Long = 1, val kind: String, val selection: String = "NONE") {
    init {
        require(isHash(release) && isHash(profile) && generation in 1..9)
        require(kind in setOf("BIRTH", "DISPATCH", "OWNER", "SUPPLEMENTAL", "RECOVERY"))
        require(selection == "NONE" || isHash(selection))
    }
    fun encode(): ByteArray = ManagedFiles.encode(if (generation == 1L) "breed-managed-origin-1" else "breed-managed-origin-2") { o ->
        listOf(mission.toString(), birth.toString(), release, profile).forEach(o::writeUTF)
        o.writeLong(generation); o.writeUTF(kind); o.writeUTF(selection)
    }
    val label: String get() = "verified:$release:g$generation:${kind.lowercase()}"
    companion object {
        fun decode(bytes: ByteArray): ManagedOrigin = ManagedFiles.decode(bytes, ManagedFiles.magic(bytes).also { managedRequire(it in setOf("breed-managed-origin-1", "breed-managed-origin-2")) }) { i ->
            ManagedOrigin(UUID.fromString(i.readUTF()), UUID.fromString(i.readUTF()), i.readUTF(), i.readUTF(), i.readLong(), i.readUTF(), i.readUTF()).also {
                managedRequire((it.generation == 1L) == (ManagedFiles.magic(bytes) == "breed-managed-origin-1"))
            }
        }
    }
}

/** Owns only local immutable bindings/leases/budgets, never a runner, provider or migration. */
class ManagedControl(val roots: ManagedRoots, private val authority: ManagedReleaseAuthority,
    val limits: ManagedLimits = ManagedLimits()) {
    init { validateRoots() }
    private fun validateRoots() {
        ManagedFiles.localRoot(roots.control, roots.localPersistentConfirmed)
        ManagedFiles.localRoot(roots.missions, roots.localPersistentConfirmed)
        managedRequire(ManagedFiles.read(roots.control.resolve(".breed-managed-control"), 256)
            .contentEquals(rootMarker("control", roots.controlId)))
        managedRequire(ManagedFiles.read(roots.missions.resolve(".breed-managed-root"), 256)
            .contentEquals(rootMarker("missions", roots.missionsId)))
        listOf("requests", "missions", "defaults").forEach { ManagedFiles.directory(roots.control.resolve(it)) }
    }
    fun runtime(plan: BirthPlan): Path = roots.missions.resolve(plan.mission.toString())
    fun stage(plan: BirthPlan): Path = roots.missions.resolve(".enrolling-${plan.registration}")
    fun scratch(plan: BirthPlan): Path = roots.missions.resolve(".scratch-${plan.birth}")
    fun home(mission: UUID): Path = roots.control.resolve("missions/$mission")
    fun profile(plan: BirthPlan): ByteArray = ManagedFiles.read(home(plan.mission).resolve("profile"), MANAGED_PROFILE_BYTES).also {
        managedRequire(managedHash(it) == plan.profile)
    }
    fun plan(request: UUID): BirthPlan? {
        val path = roots.control.resolve("requests/$request.plan")
        return if (!ManagedFiles.exists(path)) null else BirthPlan.decode(ManagedFiles.read(path)).also { managedRequire(it.request == request) }
    }
    /** Resolve once. Existing request always wins over a changed default. Caller provides exact stable genesis/profile. */
    fun reserve(request: UUID, mission: UUID, profile: ByteArray, genesisHash: String, initial: (UUID, String) -> ByteArray,
        archivePolicy: String, explicitRelease: String? = null): BirthPlan {
        managedRequire(profile.size in 1..MANAGED_PROFILE_BYTES && isHash(genesisHash), ManagedCode.INVALID)
        plan(request)?.let { old ->
            checkRequest(old, mission, profile, genesisHash, archivePolicy, explicitRelease)
            authority.verify(old.release, true).also { managedRequire(it.id == old.release && it.profile != ReleaseProfile.LEGACY, ManagedCode.DENIED) }
            return old
        }
        val resolvedDefault = if (explicitRelease == null) default() else null
        val chosen = explicitRelease ?: requireNotNull(resolvedDefault).first
        val release = authority.verify(chosen, true)
        managedRequire(release.id == chosen && release.profile != ReleaseProfile.LEGACY, ManagedCode.DENIED)
        return ManagedLocks.exclusive(roots.control.resolve(".allocation.lock")) {
            validateRoots()
            plan(request)?.let { old ->
                checkRequest(old, mission, profile, genesisHash, archivePolicy, explicitRelease); managedRequire(old.release == chosen, ManagedCode.STALE); return@exclusive old
            }
            val requests = ManagedFiles.names(roots.control.resolve("requests"), limits.births * 9 + 1)
            managedRequire(requests.none { it.startsWith("$request.plan.pending-") }, ManagedCode.RECOVERY_REQUIRED)
            managedRequire(requests.all { it.matches(Regex("[0-9a-f-]{36}\\.plan(?:\\.pending-[0-7])?")) })
            val reserved = requests.map { it.substringBefore(".plan") }.distinct().size
            managedRequire(reserved < limits.births, ManagedCode.CAPACITY)
            val missions = ManagedFiles.names(roots.control.resolve("missions"), limits.births + 1)
            managedRequire(mission.toString() !in missions && missions.size < limits.births, ManagedCode.CONFLICT)
            // Reserve worst-case per-mission metadata and payload capacity before first per-mission entry.
            managedRequire((reserved + 1L) * (16L * 1024 * 1024 + 640L * 1024 * 1024 + 8L * 1024 * 1024) + 1_048_576 <= limits.controlBytes, ManagedCode.CAPACITY)
            managedRequire((reserved + 1L) * (160L * 1024 * 1024 + 3L * 1024 * 1024 * 1024 + 160L * 1024 * 1024) + 4096 <= limits.runtimeBytes, ManagedCode.CAPACITY)
            managedRequire(!ManagedFiles.exists(roots.missions.resolve(mission.toString())), ManagedCode.CONFLICT)
            if (resolvedDefault != null) managedRequire(default() == resolvedDefault, ManagedCode.STALE)
            val birth = UUID.randomUUID(); val image = initial(birth, chosen)
            managedRequire(image.size in 1..MANAGED_OBJECT_BYTES, ManagedCode.CAPACITY)
            val p = BirthPlan(request, mission, birth, UUID.randomUUID(), chosen, managedHash(profile), genesisHash,
                managedHash(image), image.size, archivePolicy, resolvedDefault?.second ?: "explicit", List(8) { UUID.randomUUID() })
            ManagedFiles.publish(roots.control.resolve("requests/$request.plan"), p.encode())
            ensureReservationLocked(p, profile)
            p
        }
    }
    private fun checkRequest(p: BirthPlan, mission: UUID, profile: ByteArray, genesis: String, archive: String, release: String?) {
        managedRequire(p.mission == mission && p.profile == managedHash(profile) && p.genesis == genesis && p.archivePolicy == archive &&
            (release == null || p.release == release), ManagedCode.CONFLICT)
    }
    fun ensureReservation(p: BirthPlan, profile: ByteArray) = ManagedLocks.exclusive(roots.control.resolve(".allocation.lock")) {
        ensureReservationLocked(p, profile)
    }
    private fun ensureReservationLocked(p: BirthPlan, profile: ByteArray) {
        managedRequire(plan(p.request) == p && managedHash(profile) == p.profile)
        if (ManagedFiles.exists(home(p.mission)) && ManagedFiles.exists(home(p.mission).resolve("active"))) binding(p.mission)
        val h = home(p.mission)
        ManagedFiles.mkdir(h)
        ManagedFiles.publish(h.resolve("reservation"), p.encode())
        ManagedFiles.publish(h.resolve("profile"), profile, MANAGED_PROFILE_BYTES)
        for (dir in listOf("selections", "writes", "owner", "supplemental")) ManagedFiles.mkdir(h.resolve(dir))
    }
    fun binding(mission: UUID): ReadyBinding? {
        val h = home(mission)
        if (!ManagedFiles.exists(h)) return null
        val p = h.resolve("active")
        return if (!ManagedFiles.exists(p)) null else ReadyBinding.decode(ManagedFiles.read(p)).also {
            managedRequire(it.plan.mission == mission && it.controlId == roots.controlId && it.missionsId == roots.missionsId)
            managedRequire(plan(it.plan.request) == it.plan)
            managedRequire(ManagedFiles.read(home(mission).resolve("reservation")).contentEquals(it.plan.encode()))
            managedRequire(if (it.plan.archivePolicy == "OFF") it.initialCapture == "OFF" else isHash(it.initialCapture))
            profile(it.plan)
            it.activation?.let { _ -> TransitionHistory(this).validate(it) }
            managedRequire(ManagedFiles.exists(home(mission).resolve("birth-locks")))
            checkBirthLocks(it.plan)
            managedRequire(ManagedFiles.lockIdentity(home(mission).resolve("admission.lock")) == it.admissionIdentity &&
                ManagedFiles.lockIdentity(home(mission).resolve("producer.lock")) == it.producerIdentity &&
                ManagedFiles.lockIdentity(runtime(it.plan).resolve("mission.lock")) == it.journalIdentity, ManagedCode.STALE)
        }
    }
    private fun activate(p: BirthPlan, initialCapture: String): ReadyBinding {
        managedRequire(plan(p.request) == p)
        profile(p); validateRuntime(p, true)
        managedRequire(ManagedFiles.exists(home(p.mission).resolve("birth-locks"))); checkBirthLocks(p)
        managedRequire(initialCapture == "OFF" && p.archivePolicy == "OFF" || isHash(initialCapture) && p.archivePolicy != "OFF")
        val b = ReadyBinding(p, roots.controlId, roots.missionsId, initialCapture,
            ManagedFiles.lockIdentity(home(p.mission).resolve("admission.lock")),
            ManagedFiles.lockIdentity(home(p.mission).resolve("producer.lock")),
            ManagedFiles.lockIdentity(runtime(p).resolve("mission.lock")))
        ManagedFiles.publish(home(p.mission).resolve("active"), b.encode())
        return b
    }
    fun birthMarker(p: BirthPlan): ByteArray = ManagedFiles.encode("breed-managed-required-1") { o ->
        listOf(p.mission.toString(), p.birth.toString(), managedHash(p.encode()), p.genesis, p.initial).forEach(o::writeUTF)
    }
    fun validateRuntime(p: BirthPlan, initial: Boolean = false) {
        val dir = runtime(p); ManagedFiles.directory(dir)
        managedRequire(ManagedFiles.read(dir.resolve(".breed-managed-required")).contentEquals(birthMarker(p)))
        val bytes = ManagedFiles.read(dir.resolve("mission.bin"), MANAGED_JOURNAL_BYTES)
        managedRequire(bytes.isNotEmpty())
        val input = java.io.DataInputStream(bytes.inputStream())
        managedRequire(input.readUTF() in setOf("breed-managed-journal-1", "breed-managed-journal-2") && input.readUTF() == p.mission.toString() &&
            input.readUTF() == p.birth.toString() && input.readUTF() == p.genesis)
        if (initial) managedRequire(bytes.size == p.initialBytes && managedHash(bytes) == p.initial)
    }
    fun origin(p: BirthPlan, kind: String, selection: String = "NONE") = ManagedOrigin(p.mission, p.birth, p.release, p.profile, 1, kind, selection)
    private fun birthLocks(p: BirthPlan): ByteArray = ManagedFiles.encode("breed-birth-locks-1") { o ->
        val current = if (ManagedFiles.exists(runtime(p))) runtime(p) else stage(p)
        listOf(home(p.mission).resolve("admission.lock"), home(p.mission).resolve("producer.lock"), current.resolve("mission.lock"))
            .forEach { o.writeUTF(ManagedFiles.lockIdentity(it)) }
    }
    fun checkBirthLocks(p: BirthPlan) {
        val receipt = home(p.mission).resolve("birth-locks")
        if (ManagedFiles.exists(receipt)) managedRequire(ManagedFiles.read(receipt).contentEquals(birthLocks(p)), ManagedCode.STALE)
    }
    /** Called with the existing exclusive admission/producer/journal handles, before any archive enrollment. */
    fun recordBirthLocks(p: BirthPlan) {
        ManagedFiles.publish(home(p.mission).resolve("birth-locks"), birthLocks(p))
    }
    fun exclusiveBirth(p: BirthPlan, action: (ManagedBirthActivation) -> ReadyBinding): ReadyBinding {
        if (ManagedFiles.exists(home(p.mission).resolve("active"))) binding(p.mission)
        checkBirthLocks(p)
        return ManagedLocks.exclusive(home(p.mission).resolve("admission.lock")) {
            ManagedLocks.exclusive(home(p.mission).resolve("producer.lock")) {
                checkBirthLocks(p)
                val cap = ManagedBirthActivation { witness -> activate(p, witness) }
                try { action(cap) } finally { cap.open = false }
            }
        }
    }
    fun lease(mission: UUID, access: ManagedAccess, expectedProfile: String? = null): ManagedLease {
        val b = binding(mission) ?: throw ManagedFailure(ManagedCode.RECOVERY_REQUIRED)
        verifyRelease(b.release, true, b.activation != null)
        if (access == ManagedAccess.EXECUTE) managedRequire(expectedProfile == b.plan.profile, ManagedCode.DENIED)
        profile(b.plan)
        val lock = ManagedLocks.acquire(home(mission).resolve("admission.lock"), true)
        return try { ManagedLease(this, b, access, lock).also { it.validate() } } catch (e: Throwable) { lock.close(); throw e }
    }
    internal fun verifyRelease(release: String, executing: Boolean, switching: Boolean = false): ReleaseManifest =
        authority.verify(release, executing).also {
            managedRequire(it.id == release && it.profile != ReleaseProfile.LEGACY, ManagedCode.DENIED)
            if (switching) managedRequire(it.profile == ReleaseProfile.MANAGED_SWITCH, ManagedCode.UNSUPPORTED)
        }
    fun history(binding: ReadyBinding): List<ReadyBinding> = TransitionHistory(this).bindings(binding)
    /** Verified immutable input for local archive/history embedding; no arbitrary filename/path API. */
    fun transitionInput(binding: ReadyBinding, kind: TransitionInputKind): ByteArray {
        TransitionHistory(this).validate(binding)
        val a = requireNotNull(binding.activation)
        val store = TransitionStore(TransitionRoot(a.root, a.rootId, true), this)
        val k = TransitionTemplate.decode(ManagedFiles.read(store.home(binding.plan.mission, a.transition).resolve("template")))
        val expected = k.inputs.single { it.kind == kind }
        return store.get(k, kind.name, kind.maxBytes).also { managedRequire(it.size == expected.bytes && managedHash(it) == expected.hash) }
    }
    /** Pure Owner observation: no store constructor and no lockfile creation. */
    fun observe(mission: UUID): String = when {
        !ManagedFiles.exists(home(mission)) -> "UNKNOWN"
        ManagedFiles.exists(home(mission).resolve("active")) && ManagedFiles.magic(ManagedFiles.read(home(mission).resolve("active"))) == "breed-managed-fence-2" -> {
            transitionFields(ManagedFiles.read(home(mission).resolve("active")), "breed-managed-fence-2", 7); "FENCED"
        }
        binding(mission) == null -> "BOOTSTRAP_PENDING"
        else -> { val b = requireNotNull(binding(mission)); profile(b.plan); validateRuntime(b.plan); "READY" }
    }
    fun default(): Pair<String, String> {
        val names = ManagedFiles.names(roots.control.resolve("defaults"), 1025).filter { it.matches(Regex("[0-9]{4}.default")) }.sorted()
        managedRequire(names.isNotEmpty(), ManagedCode.DENIED)
        var previous = "NONE"; var result = ""
        for ((index, name) in names.withIndex()) {
            managedRequire(name == "%04d.default".format(index))
            val bytes = ManagedFiles.read(roots.control.resolve("defaults/$name"))
            ManagedFiles.decode(bytes, "breed-managed-default-1") { i ->
                managedRequire(i.readUTF() == previous); result = i.readUTF(); managedRequire(isHash(result))
            }
            previous = managedHash(bytes)
        }
        return result to previous
    }
    /** Local trusted Owner operation. Default affects future requests only, never bindings. */
    fun setDefault(release: String, expected: String?) {
        authority.verify(release, false).also { managedRequire(it.id == release && it.profile != ReleaseProfile.LEGACY, ManagedCode.DENIED) }
        ManagedLocks.exclusive(roots.control.resolve(".allocation.lock")) {
            val names = ManagedFiles.names(roots.control.resolve("defaults"), 1025).filter { it.endsWith(".default") }
            managedRequire(names.size < 128, ManagedCode.CAPACITY)
            val previous = if (names.isEmpty()) "NONE" else default().second
            managedRequire(previous == (expected ?: "NONE"), ManagedCode.CONFLICT)
            ManagedFiles.publish(roots.control.resolve("defaults/%04d.default".format(names.size)),
                ManagedFiles.encode("breed-managed-default-1") { it.writeUTF(previous); it.writeUTF(release) })
        }
    }
    companion object {
        private fun rootMarker(kind: String, id: UUID) = "breed-managed-$kind-1\n$id\n".toByteArray()
        /** Explicit setup for EMPTY owner-selected roots; never adopts or scans an existing mission. */
        fun provision(roots: ManagedRoots) {
            listOf(roots.control, roots.missions).forEach {
                ManagedFiles.localRoot(it, roots.localPersistentConfirmed)
                managedRequire(ManagedFiles.names(it, 1).isEmpty(), ManagedCode.CONFLICT)
            }
            ManagedFiles.write(roots.control.resolve(".breed-managed-control"), rootMarker("control", roots.controlId))
            ManagedFiles.write(roots.missions.resolve(".breed-managed-root"), rootMarker("missions", roots.missionsId))
            for (name in listOf("requests", "missions", "defaults")) ManagedFiles.mkdir(roots.control.resolve(name))
        }
    }
}

class ManagedLease internal constructor(val control: ManagedControl, val binding: ReadyBinding, val access: ManagedAccess,
    private val lock: AutoCloseable) : AutoCloseable {
    @Volatile private var open = true
    private val lifecycle = java.util.concurrent.locks.ReentrantReadWriteLock(true)
    private val turnMonitor = Any()
    private var turns = 0
    val plan get() = binding.plan
    val runtime get() = control.runtime(plan)
    fun validate() {
        managedRequire(open, ManagedCode.STALE)
        managedRequire(control.binding(plan.mission)?.encode()?.contentEquals(binding.encode()) == true, ManagedCode.STALE)
        managedRequire(ManagedFiles.lockIdentity(control.home(plan.mission).resolve("admission.lock")) == binding.admissionIdentity &&
            ManagedFiles.lockIdentity(control.home(plan.mission).resolve("producer.lock")) == binding.producerIdentity &&
            ManagedFiles.lockIdentity(runtime.resolve("mission.lock")) == binding.journalIdentity, ManagedCode.STALE)
        control.profile(plan); control.validateRuntime(plan)
    }
    fun <T> producer(action: () -> T): T {
        val read = lifecycle.readLock(); read.lock()
        try { validate(); return ManagedLocks.exclusive(control.home(plan.mission).resolve("producer.lock")) { validate(); action() } }
        finally { read.unlock() }
    }
    /** A prematurely closed session cannot drop admission while its claimed external turn still runs. */
    fun retainTurn(): AutoCloseable {
        val read = lifecycle.readLock(); read.lock()
        try {
            validate()
            val names = ManagedFiles.names(runtime, 128)
            managedRequire(names.count { it.startsWith("turn-") && it.endsWith(".lock") } < 64, ManagedCode.CAPACITY)
            synchronized(turnMonitor) { turns++ }
        } finally { read.unlock() }
        var held = true
        return AutoCloseable { synchronized(turnMonitor) {
            if (held) { held = false; turns--; if (!open && turns == 0) lock.close() }
        } }
    }
    fun origin(kind: String, selection: String = "NONE") = ManagedOrigin(plan.mission, plan.birth, binding.release, plan.profile, binding.generation, kind, selection)
    fun historical(origin: ManagedOrigin): ReadyBinding = control.history(binding).single {
        it.generation == origin.generation && it.release == origin.release && it.plan.profile == origin.profile &&
            it.plan.mission == origin.mission && it.plan.birth == origin.birth
    }
    /** Reservations are charged forever, including successful writes. No hidden scratch cleanup/reclaim. */
    fun reserveWrite(owner: Boolean = access == ManagedAccess.OWNER_RECOVERY): Path {
        validate()
        val dir = control.home(plan.mission).resolve(if (owner) "owner" else "writes")
        val max = if (owner) 4 else control.limits.writes
        val slots = ManagedFiles.names(dir, max * 9 + 1).filter { it.matches(Regex("[0-9]+.intent")) }
        managedRequire(slots.size < max, ManagedCode.CAPACITY)
        val index = slots.size
        val intent = dir.resolve("$index.intent")
        ManagedFiles.publish(intent, ManagedFiles.encode("breed-managed-write-intent-1") { it.writeInt(index); it.writeUTF(managedHash(binding.encode())) })
        val scratch = control.scratch(plan)
        ManagedFiles.directory(scratch)
        return scratch.resolve("${if (binding.generation == 1L) "" else "g${binding.generation}-"}${if (owner) "owner" else "write"}-$index.bin")
    }
    fun selection(id: String, bytes: ByteArray): String {
        validate(); managedRequire(access == ManagedAccess.EXECUTE, ManagedCode.DENIED)
        managedRequire(id.matches(Regex("[A-Za-z0-9-]{1,128}")) && bytes.size <= MANAGED_RECORD_BYTES, ManagedCode.INVALID)
        val dir = control.home(plan.mission).resolve("selections")
        val path = dir.resolve("$id.selection")
        if (!ManagedFiles.exists(path)) managedRequire(ManagedFiles.names(dir, control.limits.selections * 9 + 1)
            .map { it.substringBefore(".selection") }.distinct().size < control.limits.selections, ManagedCode.CAPACITY)
        ManagedFiles.publish(path, bytes)
        return managedHash(bytes)
    }
    fun readSelection(id: String, hash: String): ByteArray {
        managedRequire(id.matches(Regex("[A-Za-z0-9-]{1,128}")) && isHash(hash))
        return ManagedFiles.read(control.home(plan.mission).resolve("selections/$id.selection")).also { managedRequire(managedHash(it) == hash) }
    }
    override fun close() {
        val write = lifecycle.writeLock(); write.lock()
        try { synchronized(turnMonitor) { if (open) { open = false; if (turns == 0) lock.close() } } }
        finally { write.unlock() }
    }
}

/** Valid only within the exclusive birth resource owner. Archive proof is supplied by its trusted adapter. */
class ManagedBirthActivation internal constructor(private val activate: (String) -> ReadyBinding) {
    @Volatile internal var open = true
    fun ready(initialCaptureWitness: String): ReadyBinding { managedRequire(open, ManagedCode.STALE); return activate(initialCaptureWitness) }
}
