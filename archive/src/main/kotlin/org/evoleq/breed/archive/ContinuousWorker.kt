package org.evoleq.breed.archive

import java.nio.channels.FileChannel
import java.nio.channels.OverlappingFileLockException
import java.nio.file.*
import java.util.UUID
import java.util.concurrent.locks.ReentrantLock

private val workerWriter = ReentrantLock()
data class ContinuousStatus(val capture: UUID, val state: CaptureState, val archival: String,
    val sequence: Long, val revision: Long?, val phase: String?, val preparedAt: String,
    val attempts: Int, val attemptLimit: Int, val packageId: UUID?)
private data class ArchiveIntent(val packageId: UUID, val captureId: UUID, val registration: UUID,
    val selection: String, val policy: String)

/** Explicit bounded worker. Raw local capture grants no content/export approval. Never called by Runner. */
class ContinuousWorker internal constructor(private val store: ContinuousStore,
    private val rescue: RescueService, private val afterReady: () -> Unit = {},
    private val delivery: (InventoryConfiguration, UUID) -> DeliveryResult = { config, id -> DeliveryService().deliver(config, id) }) {
    constructor(store: ContinuousStore) : this(store, RescueService())
    private val settings = requireNotNull(store.config.archive.rescue)
    private fun record(reg: ArchiveRegistration, id: UUID): QueuedCapture {
        store.validateExportEnrollment(reg)
        return store.captures(reg).single { it.id == id }.also {
            continuousRequire(store.state(it) == CaptureState.COMMITTED && store.exportEligible(it), ContinuousCode.RECOVERY_REQUIRED)
        }
    }

    /** Local exact-byte approval proposal. Only immutable captured files are selected, never live missions. */
    fun plan(reg: ArchiveRegistration, id: UUID): RescueSelection = continuousGuard {
        val capture = record(reg, id)
        RescuePolicy.checkPath(reg.runtime.resolve(capture.name))
        val payload = readRegular(store.payload(capture), capture.bytes, 0).observation
        continuousRequire(payload.bytes == capture.bytes && payload.sha256 == capture.after, ContinuousCode.CONFLICT)
        val metadata = readRegular(store.descriptor(capture), 65_536, 0).observation
        RescueSelection(reg.project, reg.mission, store.config.classification, store.config.classificationReason,
            "Immutable local outbox image ${capture.id}; controlled producer publication confirmed", true, true,
            listOf(SelectedFile(store.payload(capture), capture.bytes, capture.after),
                SelectedFile(store.descriptor(capture), metadata.bytes, metadata.sha256)),
            listOf("Per-file capture; no joint multi-file snapshot", "Only registered instrumented writers; no external or legacy writer coverage"),
            settings.spoolId, settings.age.recipientsSha256, breedVersion = capture.breedVersion,
            revision = capture.revision?.toString() ?: "unknown", missionIdentity = reg.id.toString())
    }

    private fun intents(id: UUID): List<ArchiveIntent> = store.files("worker")
        .filter { it.fileName.toString().startsWith("$id.") && it.toString().endsWith(".intent") }
        .map { path -> readDocument(path, "breed-worker-intent-1") {
            ArchiveIntent(canonicalUuid(it.readUTF()), canonicalUuid(it.readUTF()), canonicalUuid(it.readUTF()), it.readUTF(), it.readUTF())
        }.also { continuousRequire(it.captureId == id && path.fileName.toString() == "$id.${it.packageId}.intent", ContinuousCode.CONFLICT) } }
        .sortedBy { it.packageId.toString() }

    private fun verified(intent: ArchiveIntent): SpoolReceipt? {
        store.validateSpool()
        if (!existsRegular(settings.spool.resolve("${intent.packageId}.ready"))) return null
        val receipt = readReceipt(settings.spool, intent.packageId)
        continuousRequire(receipt.captureId == intent.captureId, ContinuousCode.CONFLICT)
        verifyCipher(settings.spool, receipt)
        return receipt
    }
    private fun requireBinding(intent: ArchiveIntent, reg: ArchiveRegistration, selection: RescueSelection) {
        continuousRequire(intent.registration == reg.id && intent.selection == selection.digest() &&
            intent.policy == store.config.policyHash(), ContinuousCode.CONFLICT)
    }
    private fun acknowledge(receipt: SpoolReceipt) = store.locked {
        store.publish("worker", "${receipt.captureId}.${receipt.packageId}.archived", receipt.encode())
    }

    fun status(reg: ArchiveRegistration): List<ContinuousStatus> = continuousGuard {
        store.validateExportEnrollment(reg)
        store.captures(reg).map { capture ->
            val state = store.state(capture)
            var attemptCount = 0
            var readyPackage: UUID? = null
            val archival = if (!store.exportEligible(capture)) "BOOTSTRAP_PENDING" else if (state != CaptureState.COMMITTED) "NOT_ELIGIBLE" else {
                val selection = plan(reg, capture.id)
                val attempts = intents(capture.id)
                attemptCount = attempts.size
                attempts.forEach { requireBinding(it, reg, selection) }
                val receipts = attempts.mapNotNull(::verified)
                continuousRequire(receipts.size <= 1, ContinuousCode.CONFLICT)
                val receipt = receipts.singleOrNull()
                readyPackage = receipt?.packageId
                if (receipt == null) "POLICY_BLOCKED" else {
                    val destination = store.config.archive.delivery
                    val ack = destination?.let { settings.spool.resolve("${it.expectedId}.${receipt.packageId}.delivered") }
                    if (ack != null && existsRegular(ack)) {
                        continuousRequire(readRegular(ack, 1024, 1024).prefix.contentEquals(receipt.encode()), ContinuousCode.CONFLICT)
                        "DELIVERED_LOCAL_ACK"
                    } else "LOCAL_READY"
                }
            }
            ContinuousStatus(capture.id, state, archival, capture.sequence, capture.revision, capture.phase, capture.preparedAt, attemptCount, store.config.limits.maxArchiveAttempts, readyPackage)
        }
    }

    /** One new encryption attempt per call; uncertain older ciphertext is retained. No delivery here. */
    fun archive(reg: ArchiveRegistration, id: UUID, approvalSha256: String): SpoolReceipt = workerLock {
        store.validateSpool()
        val selection = plan(reg, id)
        continuousRequire(hashValue(approvalSha256) && selection.digest() == approvalSha256, ContinuousCode.POLICY_BLOCKED)
        val attempts = intents(id)
        attempts.forEach { requireBinding(it, reg, selection) }
        val ready = attempts.mapNotNull(::verified)
        continuousRequire(ready.size <= 1, ContinuousCode.CONFLICT)
        if (ready.isNotEmpty()) return@workerLock ready.single().also { acknowledge(it) }
        // Bound both attempts and reserved spool bytes, including abandoned ciphertext. Never delete automatically.
        continuousRequire(attempts.size < store.config.limits.maxArchiveAttempts, ContinuousCode.CAPACITY)
        privateLocalDirectory(settings.spool) { dir ->
            var bytes = 0L
            var entries = 0
            for (entry in dir) {
                continuousRequire(++entries <= 100_000, ContinuousCode.CAPACITY)
                bytes += regularAttributes(dir, entry.fileName).size()
                continuousRequire(bytes <= store.config.limits.maxSpoolBytes, ContinuousCode.CAPACITY)
            }
            continuousRequire(settings.limits.maxCiphertextBytes + 4096 <= store.config.limits.maxSpoolBytes - bytes, ContinuousCode.CAPACITY)
        }
        val intent = ArchiveIntent(UUID.randomUUID(), id, reg.id, selection.digest(), store.config.policyHash())
        store.locked {
            store.publish("worker", "$id.${intent.packageId}.intent", binaryDocument("breed-worker-intent-1") {
                it.writeUTF(intent.packageId.toString()); it.writeUTF(id.toString()); it.writeUTF(reg.id.toString())
                it.writeUTF(intent.selection); it.writeUTF(intent.policy)
            })
        }
        val receipt = rescue.rescueIdentified(store.config.archive.copy(request = InventoryRequest(listOf(SearchRoot(store.root)))),
            selection.copy(approvalSha256 = approvalSha256), id, intent.packageId)
        afterReady()
        continuousRequire(verified(intent) == receipt, ContinuousCode.CONFLICT)
        acknowledge(receipt)
        receipt
    }

    /** Explicit separate delivery capability; calling status/archive never touches the destination. */
    fun deliver(reg: ArchiveRegistration, id: UUID): DeliveryResult = workerLock {
        val selection = plan(reg, id)
        val attempts = intents(id)
        attempts.forEach { requireBinding(it, reg, selection) }
        val receipts = attempts.mapNotNull(::verified)
        continuousRequire(receipts.size == 1, ContinuousCode.POLICY_BLOCKED)
        val receipt = receipts.single()
        // A ready package's bound intent is durable approval evidence, including after post-ready crashes.
        delivery(store.config.archive, receipt.packageId)
    }

    private fun <T> workerLock(action: () -> T): T = continuousGuard {
        continuousRequire(!workerWriter.isHeldByCurrentThread && workerWriter.tryLock(), ContinuousCode.BUSY)
        try {
            privateLocalDirectory(store.root) { dir ->
                val name = store.root.fileSystem.getPath(".worker.lock")
                val channel = try { createPrivateFile(dir, name) } catch (_: FileAlreadyExistsException) {
                    regularAttributes(dir, name)
                    dir.newByteChannel(name, setOf(StandardOpenOption.READ, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS))
                }
                channel.use {
                    val file = it as? FileChannel ?: throw ContinuousFailure(ContinuousCode.CONFIGURATION)
                    val lock = try { file.tryLock() } catch (_: OverlappingFileLockException) { null }
                    continuousRequire(lock != null, ContinuousCode.BUSY)
                    lock!!.use { action() }
                }
            }
        } finally { workerWriter.unlock() }
    }
}

/** Private local report only, create-only. Callers must never forward its contents to an AI system. */
fun writeContinuousReport(directory: Path, config: ContinuousConfiguration, name: String, bytes: ByteArray) {
    continuousGuard {
        continuousRequire(name in setOf("queue-status.txt", "selection.sha256"), ContinuousCode.CONFIGURATION)
        val rescue = requireNotNull(config.archive.rescue)
        val target = directory.toAbsolutePath().normalize()
        val protected = listOfNotNull(config.stateRoot, config.missionRoot, rescue.spool, config.archive.destination, config.archive.delivery?.directory,
            config.source, config.archive.source, rescue.age.executable, rescue.age.recipients).map { it.toAbsolutePath().normalize() }
        continuousRequire(protected.none { target.startsWith(it) || it.startsWith(target) }, ContinuousCode.CONFIGURATION)
        privateLocalDirectory(target) { writeBytes(it, target.fileSystem.getPath(name), bytes) }
    }
}
