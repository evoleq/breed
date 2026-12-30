package org.evoleq.breed.archive

import java.io.*
import org.evoleq.breed.versions.*
import java.nio.channels.FileChannel
import java.nio.channels.OverlappingFileLockException
import java.nio.file.*
import java.nio.file.attribute.PosixFilePermissions
import java.util.UUID
import java.util.concurrent.locks.ReentrantLock

data class ArchiveRegistration(val id: UUID, val runtime: Path, val project: String, val mission: String, val policyHash: String)
enum class CaptureState { PREPARED, COMMITTED, NOT_COMMITTED, NO_CHANGE, AMBIGUOUS }
data class QueuedCapture(val sequence: Long, val registration: UUID, val id: UUID, val name: String,
    val before: String?, val after: String, val bytes: Long, val preparedAt: String, val revision: Long?, val phase: String?, val breedVersion: String, val origin: ManagedOrigin? = null, val baseline: CaptureBaseline? = null)

private val continuousWriter = ReentrantLock()
private val privateDirectoryMode = PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------"))
internal fun binaryDocument(magic: String, write: (DataOutputStream) -> Unit): ByteArray = ByteArrayOutputStream().also {
    DataOutputStream(it).use { out -> out.writeUTF(magic); write(out) }
}.toByteArray().also { continuousRequire(it.size <= 65_536, ContinuousCode.CAPACITY) }
internal fun <T> readDocument(path: Path, magic: String, read: (DataInputStream) -> T): T {
    val data = readRegular(path, 65_536, 65_536).prefix
    return DataInputStream(data.inputStream()).use { input ->
        continuousRequire(input.readUTF() == magic, ContinuousCode.CONFLICT)
        read(input).also { continuousRequire(input.read() == -1, ContinuousCode.CONFLICT) }
    }
}

/** Private LOCAL append-only registry/outbox. Workers never hold this lock through processes or delivery. */
class ContinuousStore internal constructor(val config: ContinuousConfiguration, private val synthetic: Boolean,
    internal val managedControl: ManagedControl? = null,
    internal val managedFloor: Int = 1, internal val readOnlyHistory: Boolean = false,
    private val fileStoreType: (Path) -> String = { Files.getFileStore(it).type() }) {
    constructor(config: ContinuousConfiguration) : this(config, false)
    internal val root = config.stateRoot
    init {
        continuousGuard {
            continuousRequire(config.localPersistentConfirmed, ContinuousCode.CONFIGURATION)
            privateLocalDirectory(root) { }
            if (!synthetic) {
                continuousRequire(!root.startsWith(Path.of(System.getProperty("java.io.tmpdir"))) &&
                    !root.startsWith(Path.of("/var/tmp")), ContinuousCode.CONFIGURATION)
                val type = fileStoreType(root).lowercase()
                continuousRequire(listOf("nfs", "cifs", "smb", "tmpfs", "ramfs", "fuse").none { it in type }, ContinuousCode.CONFIGURATION)
            }
            val settings = requireNotNull(config.archive.rescue)
            val controls = listOfNotNull(settings.spool, config.archive.destination, config.archive.delivery?.directory,
                config.source, config.archive.source, settings.age.executable, settings.age.recipients)
                .map { it.toAbsolutePath().normalize() }
            val protected = controls + config.missionRoot
            continuousRequire(protected.none { root.startsWith(it) || it.startsWith(root) }, ContinuousCode.CONFIGURATION)
            continuousRequire(controls.none { config.missionRoot.startsWith(it) || it.startsWith(config.missionRoot) }, ContinuousCode.CONFIGURATION)
            privateLocalDirectory(config.missionRoot) { }
            // Operative journal/candidate I/O must also remain local while the producer holds its lock.
            val missionType = fileStoreType(config.missionRoot).lowercase()
            continuousRequire(listOf("nfs", "cifs", "smb", "fuse").none { it in missionType }, ContinuousCode.CONFIGURATION)
            continuousRequire(readRegular(root.resolve(".breed-continuous-id"), 128, 128).prefix.toString(Charsets.UTF_8).trim() ==
                (if (managedControl == null) config.installationId.toString() else "breed-managed-capture-root-$managedFloor:${config.installationId}"), ContinuousCode.CONFLICT)
            if (readOnlyHistory) {
                for (name in listOf("enrollments", "blobs", "captures", "worker")) privateLocalDirectory(root.resolve(name)) { }
            } else locked {
                for (name in listOf("enrollments", "blobs", "captures", "worker")) {
                    val directory = root.resolve(name)
                    try { Files.createDirectory(directory, privateDirectoryMode) } catch (_: FileAlreadyExistsException) { }
                    privateLocalDirectory(directory) { }
                }
            }
        }
    }

    internal fun validateSpool() = LocalSpool(requireNotNull(config.archive.rescue), synthetic).validate()

    internal fun <T> locked(action: () -> T): T {
        continuousRequire(!readOnlyHistory, ContinuousCode.CONFIGURATION)
        return captureLock(action)
    }
    internal fun <T> lockedReadOnly(action: () -> T): T = captureLock(action)
    private fun <T> captureLock(action: () -> T): T = continuousGuard {
        continuousRequire(!continuousWriter.isHeldByCurrentThread && continuousWriter.tryLock(), ContinuousCode.BUSY)
        try {
            privateLocalDirectory(root) { directory ->
                val name = root.fileSystem.getPath(".capture.lock")
                if (readOnlyHistory) continuousRequire(Files.exists(root.resolve(name), LinkOption.NOFOLLOW_LINKS), ContinuousCode.RECOVERY_REQUIRED)
                val channel = try {
                    if (readOnlyHistory) throw FileAlreadyExistsException(name.toString())
                    createPrivateFile(directory, name)
                } catch (_: FileAlreadyExistsException) {
                    regularAttributes(directory, name)
                    directory.newByteChannel(name, setOf(StandardOpenOption.READ, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS))
                }
                channel.use {
                    val file = it as? FileChannel ?: throw ContinuousFailure(ContinuousCode.CONFIGURATION)
                    val lock = try { file.tryLock() } catch (_: OverlappingFileLockException) { null }
                    continuousRequire(lock != null, ContinuousCode.BUSY)
                    lock!!.use { action() }
                }
            }
        } finally { continuousWriter.unlock() }
    }

    internal fun files(directory: String): List<Path> = privateLocalDirectory(root.resolve(directory)) { dir ->
        val result = mutableListOf<Path>()
        for (entry in dir) {
            continuousRequire(result.size < 100_000, ContinuousCode.CAPACITY)
            regularAttributes(dir, entry.fileName)
            result.add(root.resolve(directory).resolve(entry.fileName))
        }
        result
    }

    internal fun capacity(additionalBytes: Long) {
        var stored = 0L
        var entries = 0
        for (name in listOf("enrollments", "blobs", "captures", "worker")) {
            privateLocalDirectory(root.resolve(name)) { dir ->
                for (entry in dir) {
                    continuousRequire(++entries <= 100_000, ContinuousCode.CAPACITY)
                    stored += regularAttributes(dir, entry.fileName).size()
                    continuousRequire(stored <= config.limits.maxStoredBytes, ContinuousCode.CAPACITY)
                }
            }
        }
        continuousRequire(additionalBytes <= config.limits.maxStoredBytes - stored, ContinuousCode.CAPACITY)
    }

    internal fun publish(directory: String, name: String, bytes: ByteArray) {
        capacity(bytes.size.toLong() * 2)
        if (managedControl != null && managedFloor == 2) ManagedFiles.publish(root.resolve(directory).resolve(name), bytes)
        else publishBytes(root.resolve(directory), name, bytes)
    }

    internal fun registrationKey(runtime: Path) = sha256(runtime.toString().toByteArray())
    internal fun registrationBytes(reg: ArchiveRegistration) = binaryDocument("breed-registration-1") {
        it.writeUTF(reg.id.toString()); it.writeUTF(reg.runtime.toString()); it.writeUTF(reg.project); it.writeUTF(reg.mission); it.writeUTF(reg.policyHash)
    }
    internal fun readRegistration(path: Path): ArchiveRegistration = readDocument(path, "breed-registration-1") {
        ArchiveRegistration(canonicalUuid(it.readUTF()), Path.of(it.readUTF()), it.readUTF(), it.readUTF(), it.readUTF())
    }
    internal fun marker(reg: ArchiveRegistration): ByteArray =
        ("breed-capture-required-1\ninstallation=${config.installationId}\nregistration=${reg.id}\nEND\n").toByteArray()

    fun lookup(runtime: Path): ArchiveRegistration? = continuousGuard {
        val path = runtime.toAbsolutePath().normalize()
        val intent = root.resolve("enrollments/${registrationKey(path)}.registration")
        if (!existsRegular(intent)) null else readRegistration(intent).also {
            continuousRequire(it.runtime == path && it.policyHash == config.policyHash(), ContinuousCode.CONFLICT)
        }
    }

    fun registration(id: UUID): ArchiveRegistration = continuousGuard {
        files("enrollments").filter { it.toString().endsWith(".registration") }.map(::readRegistration)
            .single { it.id == id }.also { validateEnrollment(it) }
    }

    fun enrollNew(runtime: Path, project: String, mission: String): ArchiveRegistration = locked {
        continuousRequire(managedControl == null, ContinuousCode.CONFIGURATION)
        val path = runtime.toAbsolutePath().normalize()
        continuousRequire(path.startsWith(config.missionRoot) && path != config.missionRoot &&
            listOf(project, mission).all { it.isNotBlank() && it.length <= 1024 }, ContinuousCode.CONFIGURATION)
        val key = registrationKey(path)
        val known = lookup(path)
        val reg = known ?: run {
            continuousRequire(!Files.exists(path, LinkOption.NOFOLLOW_LINKS), ContinuousCode.CONFLICT)
            continuousRequire(files("enrollments").count { it.toString().endsWith(".registration") } < config.limits.maxRegistrations, ContinuousCode.CAPACITY)
            val created = ArchiveRegistration(UUID.randomUUID(), path, project, mission, config.policyHash())
            publish("enrollments", "$key.registration", registrationBytes(created))
            created
        }
        continuousRequire(reg.project == project && reg.mission == mission, ContinuousCode.CONFLICT)
        val complete = root.resolve("enrollments/$key.enrolled")
        if (existsRegular(complete)) {
            validateEnrollment(reg)
            return@locked reg
        }
        val staging = config.missionRoot.resolve(".enrolling-${reg.id}")
        if (!Files.exists(path, LinkOption.NOFOLLOW_LINKS)) {
            try { Files.createDirectory(staging, privateDirectoryMode) } catch (_: FileAlreadyExistsException) { }
            privateLocalDirectory(staging) { dir ->
                val entries = dir.map { it.fileName.toString() }
                continuousRequire(entries.all { it == ".breed-capture-required" || it.startsWith(".breed-capture-required.") }, ContinuousCode.CONFLICT)
            }
            publishBytes(staging, ".breed-capture-required", marker(reg))
            // Same operator owns this private namespace. Normal move is no-replace, never ATOMIC_MOVE.
            continuousRequire(!Files.exists(path, LinkOption.NOFOLLOW_LINKS), ContinuousCode.CONFLICT)
            Files.move(staging, path)
        }
        validateMarker(reg)
        publish("enrollments", "$key.enrolled", marker(reg))
        reg
    }

    private fun validateMarker(reg: ArchiveRegistration) {
        privateLocalDirectory(reg.runtime) { }
        continuousRequire(existsRegular(reg.runtime.resolve(".breed-capture-required")), ContinuousCode.RECOVERY_REQUIRED)
        continuousRequire(readRegular(reg.runtime.resolve(".breed-capture-required"), 1024, 1024).prefix.contentEquals(marker(reg)), ContinuousCode.RECOVERY_REQUIRED)
    }
    fun validateEnrollment(reg: ArchiveRegistration) = continuousGuard {
        continuousRequire(lookup(reg.runtime) == reg && readRegular(root.resolve("enrollments/${registrationKey(reg.runtime)}.enrolled"), 1024, 1024).prefix.contentEquals(marker(reg)), ContinuousCode.RECOVERY_REQUIRED)
        validateMarker(reg)
    }

    internal fun recordPath(record: QueuedCapture) = root.resolve("captures/${record.sequence}-${record.registration}-${record.id}.prepared")
    internal fun encode(record: QueuedCapture) = binaryDocument(if (record.origin == null) "breed-capture-1" else if (managedFloor == 1) "breed-capture-2" else "breed-capture-3") {
        it.writeLong(record.sequence); it.writeUTF(record.registration.toString()); it.writeUTF(record.id.toString()); it.writeUTF(record.name)
        it.writeUTF(record.before ?: "absent"); it.writeUTF(record.after); it.writeLong(record.bytes); it.writeUTF(record.preparedAt)
        it.writeUTF(record.revision?.toString() ?: "unknown"); it.writeUTF(record.phase ?: "unknown"); it.writeUTF(record.breedVersion)
        record.origin?.let { origin -> val bytes = origin.encode(); it.writeInt(bytes.size); it.write(bytes) }
        if (managedControl != null && managedFloor == 2) { it.writeBoolean(record.baseline != null); record.baseline?.write(it) }
    }
    internal fun decode(path: Path, reserved: Boolean = false): QueuedCapture = readDocument(path, if (managedControl == null) "breed-capture-1" else if (managedFloor == 1) "breed-capture-2" else "breed-capture-3") {
        QueuedCapture(it.readLong(), canonicalUuid(it.readUTF()), canonicalUuid(it.readUTF()), it.readUTF(),
            it.readUTF().takeUnless { value -> value == "absent" }, it.readUTF(), it.readLong(), java.time.Instant.parse(it.readUTF()).toString(),
            it.readUTF().takeUnless { value -> value == "unknown" }?.toLong(), it.readUTF().takeUnless { value -> value == "unknown" }, it.readUTF(),
            if (managedControl == null) null else {
                val n = it.readInt(); continuousRequire(n in 1..8192, ContinuousCode.CONFLICT)
                val bytes = ByteArray(n); it.readFully(bytes); ManagedOrigin.decode(bytes)
            }, if (managedControl != null && managedFloor == 2 && it.readBoolean()) CaptureBaseline.read(it) else null)
    }.also { continuousRequire((recordPath(it) == path || reserved && path == root.resolve("captures/${it.sequence}-${it.registration}-${it.id}.reserved")) && hashValue(it.after) && (it.before == null || hashValue(it.before)) &&
        it.bytes in 0..config.limits.maxSnapshotBytes, ContinuousCode.CONFLICT) }

    fun captures(reg: ArchiveRegistration): List<QueuedCapture> = continuousGuard {
        files("captures").filter { it.fileName.toString().contains("-${reg.id}-") && it.toString().endsWith(".prepared") }
            .map(::decode).sortedBy { it.sequence }
    }
    fun state(record: QueuedCapture): CaptureState = continuousGuard {
        val states = CaptureState.entries.filter { state ->
            if (state == CaptureState.PREPARED) false else {
                val path = root.resolve("captures/${record.id}.${state.name}")
                if (!existsRegular(path)) false else {
                    continuousRequire(readRegular(path, 64, 64).prefix.contentEquals(state.name.toByteArray()), ContinuousCode.CONFLICT)
                    true
                }
            }
        }
        continuousRequire(states.size <= 1, ContinuousCode.CONFLICT)
        states.singleOrNull() ?: CaptureState.PREPARED
    }
    internal fun finish(record: QueuedCapture, state: CaptureState) {
        if (managedControl == null) publish("captures", "${record.id}.${state.name}", state.name.toByteArray())
        else { capacity(1024); ManagedFiles.publish(root.resolve("captures/${record.id}.${state.name}"), state.name.toByteArray()) }
    }

    internal fun recoverLocked(reg: ArchiveRegistration, name: String, current: String?) {
        val records = captures(reg).filter { it.name == name }
        if (records.isEmpty() && current != null) continuousRequire(name == "role-settings.log" && current == sha256(byteArrayOf()), ContinuousCode.RECOVERY_REQUIRED)
        val pending = records.filter { state(it) == CaptureState.PREPARED }
        continuousRequire(pending.size <= 1 && records.none { state(it) == CaptureState.AMBIGUOUS }, ContinuousCode.RECOVERY_REQUIRED)
        for (record in pending) {
            val next = when {
                record.before == record.after -> CaptureState.NO_CHANGE
                record.after == current -> CaptureState.COMMITTED
                record.before == current -> CaptureState.NOT_COMMITTED
                else -> CaptureState.AMBIGUOUS
            }
            finish(record, next)
            continuousRequire(next != CaptureState.AMBIGUOUS, ContinuousCode.RECOVERY_REQUIRED)
        }
        val last = records.lastOrNull()
        if (last != null) {
            val expected = when (state(last)) {
                CaptureState.COMMITTED, CaptureState.NO_CHANGE -> last.after
                CaptureState.NOT_COMMITTED -> last.before
                else -> throw ContinuousFailure(ContinuousCode.RECOVERY_REQUIRED)
            }
            continuousRequire(expected == current, ContinuousCode.RECOVERY_REQUIRED)
        }
    }

    fun recover(reg: ArchiveRegistration, name: String, current: String?) = locked {
        validateEnrollment(reg); recoverLocked(reg, name, current)
    }
    fun prepare(reg: ArchiveRegistration, name: String, before: String?, candidate: Path, revision: Long? = null, phase: String? = null): QueuedCapture = locked {
        continuousRequire(managedControl == null, ContinuousCode.CONFIGURATION)
        validateEnrollment(reg)
        continuousRequire(name.length in 1..200 && name.split('/').all { it.matches(Regex("[A-Za-z0-9._-]+")) && it !in setOf(".", "..") }, ContinuousCode.CONFIGURATION)
        recoverLocked(reg, name, before)
        val all = files("captures").filter { it.toString().endsWith(".prepared") }
        continuousRequire(all.size < config.limits.maxCaptures && captures(reg).size < config.limits.maxCapturesPerMission, ContinuousCode.CAPACITY)
        val image = readRegular(candidate, config.limits.maxSnapshotBytes, config.limits.maxSnapshotBytes.toInt())
        capacity(image.observation.bytes + 131_072)
        val next = (all.maxOfOrNull { it.fileName.toString().substringBefore('-').toLong() } ?: 0) + 1
        val record = QueuedCapture(next, reg.id, UUID.randomUUID(), name, before, image.observation.sha256, image.observation.bytes, java.time.Instant.now().toString(), revision, phase, config.breedVersion)
        privateLocalDirectory(root.resolve("blobs")) { writeBytes(it, root.fileSystem.getPath("${record.id}.bin"), image.prefix) }
        val descriptor = ("registration=${reg.id}\ncapture=${record.id}\nsequence=${record.sequence}\npreparedAt=${record.preparedAt}\nlogicalName=$name\n" +
            "source=${reg.runtime.resolve(name)}\nbefore=${before ?: "absent"}\nafter=${record.after}\nrevision=${revision ?: "unknown"}\nphase=${phase ?: "unknown"}\n").toByteArray()
        publish("captures", "${record.id}.txt", descriptor)
        publish("captures", recordPath(record).fileName.toString(), encode(record))
        if (before == record.after) finish(record, CaptureState.NO_CHANGE)
        record
    }
    fun committed(reg: ArchiveRegistration, record: QueuedCapture) = locked {
        validateEnrollment(reg)
        continuousRequire(record.registration == reg.id && decode(recordPath(record)) == record, ContinuousCode.CONFLICT)
        if (state(record) == CaptureState.NO_CHANGE) return@locked
        continuousRequire(state(record) in setOf(CaptureState.PREPARED, CaptureState.COMMITTED), ContinuousCode.CONFLICT)
        finish(record, CaptureState.COMMITTED)
    }
    internal fun exportEligible(record: QueuedCapture): Boolean {
        val control = managedControl ?: return true
        val origin = record.origin ?: return false
        val current = control.binding(origin.mission) ?: return false
        val history = control.history(current)
        val epoch = if (record.baseline != null) history.singleOrNull { it.activation?.transition == record.baseline.transition }
            else history.singleOrNull { it.generation == origin.generation && it.release == origin.release }
        if (epoch == null || epoch.plan.birth != origin.birth || epoch.plan.profile != origin.profile) return false
        if (managedFloor == 1) {
            if (epoch.generation != 1L) return false
            return captures(historicalRegistration(record.registration)).any { it.origin?.kind == "BIRTH" &&
                managedHash(encode(it)) == epoch.initialCapture && state(it) == CaptureState.COMMITTED }
        }
        val activation = epoch.activation ?: return false
        requireBoundCaptureSemantics(config, control, epoch)
        return activation.archiveRoute == root.toString() && epoch.archivePolicy ==
            managedHash(("managed-capture-1:${config.policyHash()}:${control.roots.controlId}:${control.roots.missionsId}").toByteArray()) &&
            captures(historicalRegistration(record.registration)).any { seed -> seed.baseline?.transition == activation.transition &&
                state(seed) == CaptureState.COMMITTED && seed.baseline.targetRelease == epoch.release && seed.baseline.targetGeneration == epoch.generation &&
                managedHash(ManagedFiles.read(root.resolve("enrollments/transition-seed"))) == activation.seed &&
                transitionSeedMatches(ManagedFiles.read(root.resolve("enrollments/transition-seed")), this, seed) }
    }
    internal fun historicalRegistration(id: UUID): ArchiveRegistration = files("enrollments")
        .filter { it.toString().endsWith(".registration") }.map(::readRegistration).single { it.id == id }.also { validateHistoricalEnrollment(it) }
    internal fun validateHistoricalEnrollment(reg: ArchiveRegistration) {
        continuousRequire(lookup(reg.runtime) == reg && readRegular(root.resolve("enrollments/${registrationKey(reg.runtime)}.enrolled"), 1024, 1024)
            .prefix.contentEquals(marker(reg)), ContinuousCode.RECOVERY_REQUIRED)
    }
    internal fun validateExportEnrollment(reg: ArchiveRegistration) {
        if (managedControl == null) validateEnrollment(reg) else validateHistoricalEnrollment(reg)
    }
    fun payload(record: QueuedCapture): Path = root.resolve("blobs/${record.id}.bin")
    fun descriptor(record: QueuedCapture): Path = root.resolve("captures/${record.id}.txt")
    fun observe(reg: ArchiveRegistration, name: String): String? = continuousGuard {
        validateEnrollment(reg)
        continuousRequire(name.length in 1..200 && name.split('/').all { it.matches(Regex("[A-Za-z0-9._-]+")) && it !in setOf(".", "..") }, ContinuousCode.CONFIGURATION)
        val source = reg.runtime.resolve(name)
        try { readRegular(source, config.limits.maxSnapshotBytes, 0).observation.sha256 }
        catch (error: InventoryFailure) { if (error.code == GapCode.MISSING) null else throw error }
    }
}
