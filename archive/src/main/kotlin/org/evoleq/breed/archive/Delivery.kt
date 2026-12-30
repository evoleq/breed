package org.evoleq.breed.archive

import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.channels.OverlappingFileLockException
import java.nio.file.*
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.locks.ReentrantLock

enum class DeliveryState { DELIVERED, ALREADY_DELIVERED, OFFLINE, BUSY, CONFLICT,
    FOREIGN_RESERVATION, INTEGRITY_FAILURE, RECOVERY_REQUIRED, UNSAFE_PATH, INTERRUPTED }
data class DeliveryResult(val packageId: UUID, val state: DeliveryState, val attempts: Int)
internal enum class DeliveryStep { CONNECT, INTENT, RESERVATION, PAYLOAD, CIPHER, READY }

private data class TransferIntent(val target: UUID, val spool: String, val receipt: SpoolReceipt, val token: UUID) {
    fun encode(): ByteArray = ("breed-transfer-1\ntarget=$target\nspool=$spool\ntoken=$token\n" +
        receipt.encode().toString(Charsets.US_ASCII)).toByteArray(Charsets.US_ASCII)
    companion object {
        fun parse(bytes: ByteArray, target: UUID, spool: String, receipt: SpoolReceipt): TransferIntent = try {
            val lines = bytes.toString(Charsets.US_ASCII).split('\n')
            require(lines.size == 11 && lines[0] == "breed-transfer-1")
            val result = TransferIntent(canonicalUuid(lines[1].removePrefix("target=")),
                lines[2].removePrefix("spool="), receipt, canonicalUuid(lines[3].removePrefix("token=")))
            require(result.target == target && result.spool == spool && bytes.contentEquals(result.encode()))
            result
        } catch (_: Exception) { throw TransferFailure(TransferCode.CONFLICT) }
    }
}

/** One local publisher at a time also avoids closing another descriptor of a locked inode on Unix. */
private val publisher = ReentrantLock()

class DeliveryService internal constructor(private val syntheticSpool: Boolean = false,
    private val checkpoint: (DeliveryStep) -> Unit = {}) {
    constructor() : this(false, {})

    fun deliver(config: InventoryConfiguration, packageId: UUID): DeliveryResult {
        val source = config.rescue ?: throw TransferFailure(TransferCode.INVALID_CONFIGURATION)
        val target = config.delivery ?: throw TransferFailure(TransferCode.INVALID_CONFIGURATION)
        val protected = config.request.roots.map { it.path.toAbsolutePath().normalize() } +
            listOfNotNull(source.spool, config.source, source.age.executable, source.age.recipients)
        transferRequire(protected.none { target.directory.startsWith(it) || it.startsWith(target.directory) }, TransferCode.UNSAFE_PATH)
        LocalSpool(source, syntheticSpool).validate()
        val receipt = readReceipt(source.spool, packageId)
        verifyCipher(source.spool, receipt)
        var state = DeliveryState.RECOVERY_REQUIRED
        for (attempt in 1..target.retry.attempts) {
            if (Thread.currentThread().isInterrupted) state = DeliveryState.INTERRUPTED
            else state = try { publish(config, receipt) } catch (error: Exception) { classify(error) }
            val log = "breed-delivery-status-1\npackageId=$packageId\ntargetId=${target.expectedId}\nstate=$state\nEND\n"
            publishBytes(source.spool, "${target.expectedId}.$packageId.${UUID.randomUUID()}.status", log.toByteArray(Charsets.US_ASCII))
            if (state !in setOf(DeliveryState.OFFLINE, DeliveryState.BUSY) || attempt == target.retry.attempts)
                return DeliveryResult(packageId, state, attempt)
            try { Thread.sleep(target.retry.backoffMillis) } catch (_: InterruptedException) {
                Thread.currentThread().interrupt(); return DeliveryResult(packageId, DeliveryState.INTERRUPTED, attempt)
            }
        }
        return DeliveryResult(packageId, state, target.retry.attempts)
    }

    /** Local observation only; an absent status is never evidence that destination publication did not happen. */
    fun localStatus(config: InventoryConfiguration, packageId: UUID): DeliveryState {
        val source = config.rescue ?: throw TransferFailure(TransferCode.INVALID_CONFIGURATION)
        val target = config.delivery ?: throw TransferFailure(TransferCode.INVALID_CONFIGURATION)
        LocalSpool(source, syntheticSpool).validate()
        val receipt = readReceipt(source.spool, packageId)
        val file = source.spool.resolve("${target.expectedId}.$packageId.delivered")
        return if (existsRegular(file)) {
            transferRequire(readRegular(file, 1024, 1024).prefix.contentEquals(receipt.encode()), TransferCode.CONFLICT)
            DeliveryState.DELIVERED
        } else DeliveryState.RECOVERY_REQUIRED
    }

    private fun publish(config: InventoryConfiguration, receipt: SpoolReceipt): DeliveryState {
        if (!publisher.tryLock()) throw TransferFailure(TransferCode.BUSY)
        try {
            val source = requireNotNull(config.rescue)
            val target = requireNotNull(config.delivery)
            checkpoint(DeliveryStep.CONNECT)
            checkDestination(target)
            if (completed(target.directory, receipt)) {
                markDelivered(source.spool, target.expectedId, receipt)
                return DeliveryState.ALREADY_DELIVERED
            }
            val intentName = "${target.expectedId}.${receipt.packageId}.intent"
            val intentPath = source.spool.resolve(intentName)
            if (!existsRegular(intentPath)) {
                val proposed = TransferIntent(target.expectedId, source.spoolId, receipt, UUID.randomUUID())
                // This durable local intent always precedes any destination reservation.
                try { publishBytes(source.spool, intentName, proposed.encode()) }
                catch (error: TransferFailure) { if (error.code != TransferCode.CONFLICT) throw error }
            }
            val intent = TransferIntent.parse(readRegular(intentPath, 4096, 4096).prefix,
                target.expectedId, source.spoolId, receipt)
            checkpoint(DeliveryStep.INTENT)
            val reservation = target.directory.resolve("${receipt.packageId}.reservation")
            if (existsRegular(reservation)) {
                transferRequire(readRegular(reservation, 4096, 4096).prefix.contentEquals(intent.encode()), TransferCode.FOREIGN_RESERVATION)
            } else {
                try { publishBytes(target.directory, reservation.fileName.toString(), intent.encode()) }
                catch (error: TransferFailure) {
                    if (error.code == TransferCode.CONFLICT) throw TransferFailure(TransferCode.FOREIGN_RESERVATION)
                    throw error
                }
            }
            checkpoint(DeliveryStep.RESERVATION)
            return privateLocalDirectory(target.directory) { directory ->
                val before = regularAttributes(directory, reservation.fileName)
                directory.newByteChannel(reservation.fileName,
                    setOf(StandardOpenOption.READ, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS)).use { channel ->
                    val file = channel as? FileChannel ?: throw TransferFailure(TransferCode.UNSAFE_PATH)
                    val lock = try { file.tryLock() } catch (_: OverlappingFileLockException) { null }
                    if (lock == null) throw TransferFailure(TransferCode.BUSY)
                    lock.use {
                        transferRequire(file.size() == intent.encode().size.toLong(), TransferCode.FOREIGN_RESERVATION)
                        val contents = ByteBuffer.allocate(intent.encode().size)
                        while (contents.hasRemaining()) if (file.read(contents) < 0) throw TransferFailure(TransferCode.INTEGRITY_FAILURE)
                        transferRequire(contents.array().contentEquals(intent.encode()), TransferCode.FOREIGN_RESERVATION)
                        if (!completed(target.directory, receipt)) {
                            val pending = target.directory.resolve("${receipt.packageId}.${intent.token}.payload-pending")
                            appendVerified(source.spool.resolve("${receipt.packageId}.zip.age"), directory, pending, receipt)
                            checkpoint(DeliveryStep.PAYLOAD)
                            val final = target.directory.resolve("${receipt.packageId}.zip.age")
                            try { Files.createLink(final, pending) } catch (_: FileAlreadyExistsException) { verifyCipher(target.directory, receipt) }
                            checkpoint(DeliveryStep.CIPHER)
                            checkDestination(target)
                            verifyCipher(target.directory, receipt)
                            publishBytes(target.directory, "${receipt.packageId}.ready", receipt.encode())
                            checkpoint(DeliveryStep.READY)
                        }
                        transferRequire(sameFile(before, regularAttributes(directory, reservation.fileName)), TransferCode.INTEGRITY_FAILURE)
                        markDelivered(source.spool, target.expectedId, receipt)
                        DeliveryState.DELIVERED
                    }
                }
            }
        } finally { publisher.unlock() }
    }

    private fun appendVerified(source: Path, dir: SecureDirectoryStream<Path>, pending: Path, receipt: SpoolReceipt) {
        val exists = existsRegular(pending)
        val opened = if (exists) dir.newByteChannel(pending.fileName,
            setOf(StandardOpenOption.READ, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS)) else createPrivateFile(dir, pending.fileName)
        opened.use { channel ->
            val target = channel as? FileChannel ?: throw TransferFailure(TransferCode.UNSAFE_PATH)
            val prefix = target.size()
            transferRequire(prefix <= receipt.bytes, TransferCode.INTEGRITY_FAILURE)
            readChannel(source, receipt.bytes) { input ->
                val digest = MessageDigest.getInstance("SHA-256")
                val buffer = ByteBuffer.allocate(8192)
                var count = 0L
                while (true) {
                    buffer.clear()
                    val n = input.read(buffer)
                    if (n < 0) break
                    transferRequire(count + n <= receipt.bytes, TransferCode.INTEGRITY_FAILURE)
                    digest.update(buffer.array(), 0, n)
                    val compare = minOf(n.toLong(), maxOf(0, prefix - count)).toInt()
                    if (compare > 0) {
                        val existing = ByteBuffer.allocate(compare)
                        while (existing.hasRemaining()) if (target.read(existing) < 0) throw TransferFailure(TransferCode.INTEGRITY_FAILURE)
                        transferRequire(existing.array().contentEquals(buffer.array().copyOfRange(0, compare)), TransferCode.INTEGRITY_FAILURE)
                    }
                    if (compare < n) {
                        val remainder = ByteBuffer.wrap(buffer.array(), compare, n - compare)
                        while (remainder.hasRemaining()) target.write(remainder)
                    }
                    count += n
                }
                transferRequire(count == receipt.bytes && digest.digest().hex() == receipt.sha256, TransferCode.INTEGRITY_FAILURE)
            }
            target.force(true)
        }
        val reread = readRegular(pending, receipt.bytes, 0).observation
        transferRequire(reread.bytes == receipt.bytes && reread.sha256 == receipt.sha256, TransferCode.INTEGRITY_FAILURE)
    }

    private fun checkDestination(target: DestinationConfiguration) {
        privateLocalDirectory(target.directory) { }
        val marker = readRegular(target.directory.resolve(".breed-archive-id"), 128, 128).prefix
        transferRequire(marker.toString(Charsets.UTF_8).trim() == target.expectedId.toString(), TransferCode.CONFLICT)
    }
    private fun completed(directory: Path, receipt: SpoolReceipt): Boolean {
        if (!existsRegular(directory.resolve("${receipt.packageId}.ready"))) return false
        transferRequire(readReceipt(directory, receipt.packageId) == receipt, TransferCode.CONFLICT)
        verifyCipher(directory, receipt)
        return true
    }
    private fun markDelivered(spool: Path, target: UUID, receipt: SpoolReceipt) =
        publishBytes(spool, "$target.${receipt.packageId}.delivered", receipt.encode())

    private fun classify(error: Exception): DeliveryState = when (error) {
        is TransferFailure -> DeliveryState.entries.firstOrNull { it.name == error.code.name } ?: DeliveryState.RECOVERY_REQUIRED
        is InventoryFailure -> if (error.code in setOf(GapCode.MISSING, GapCode.UNREADABLE)) DeliveryState.OFFLINE else DeliveryState.UNSAFE_PATH
        is InterruptedException -> { Thread.currentThread().interrupt(); DeliveryState.INTERRUPTED }
        else -> DeliveryState.RECOVERY_REQUIRED
    }
}
